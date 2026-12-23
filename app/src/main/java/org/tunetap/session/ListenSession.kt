package org.tunetap.session

import android.content.Context
import android.media.AudioManager
import android.media.projection.MediaProjection
import android.os.SystemClock
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.tunetap.audio.AudioClip
import org.tunetap.audio.CaptureUnavailableException
import org.tunetap.audio.LiveRecording
import org.tunetap.audio.MicSource
import org.tunetap.audio.MicUnavailableException
import org.tunetap.audio.OutputMixSource
import org.tunetap.audio.OutputMixUnavailableException
import org.tunetap.audio.PlaybackCaptureSource
import org.tunetap.audio.Signal
import org.tunetap.data.SettingsRepository
import org.tunetap.di.ApplicationScope
import org.tunetap.recognition.ListenMode
import org.tunetap.recognition.OfflineQueue
import org.tunetap.recognition.RecognitionError
import org.tunetap.recognition.RecognitionRepository
import org.tunetap.recognition.RecognitionResult
import org.tunetap.recognition.Song

sealed interface ListenState {
    data object Idle : ListenState

    /**
     * @param mode what was asked for.
     * @param source what is being recorded right now: phone audio, or the mic.
     * @param fellBack true when Auto found phone audio silent and switched to the mic.
     */
    data class Listening(
        val mode: ListenMode,
        val source: ListenMode,
        val elapsedMs: Long,
        val totalMs: Long,
        val fellBack: Boolean = false,
    ) : ListenState

    data class Identifying(val mode: ListenMode, val source: ListenMode, val fellBack: Boolean) : ListenState
    data class Found(val song: Song, val mode: ListenMode, val heardVia: ListenMode, val fellBack: Boolean) : ListenState
    data class Failed(val error: RecognitionError, val mode: ListenMode) : ListenState
}

val ListenState.isBusy: Boolean get() = this is ListenState.Listening || this is ListenState.Identifying

/**
 * The one place a listen happens. The screen, the tile and the foreground
 * service all start it and watch it here, so there is never more than one
 * recording at a time.
 */
@Singleton
class ListenSession @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope,
    private val mic: MicSource,
    private val recognition: RecognitionRepository,
    private val outputMix: OutputMixSource,
    private val settings: SettingsRepository,
    private val offline: OfflineQueue,
) {
    private val _state = MutableStateFlow<ListenState>(ListenState.Idle)
    val state: StateFlow<ListenState> = _state.asStateFlow()

    /** Recent meter levels, oldest first, for the live meter. */
    private val _levels = MutableStateFlow(List(METER_BARS) { 0f })
    val levels: StateFlow<List<Float>> = _levels.asStateFlow()

    private var job: Job? = null

    val isBusy: Boolean get() = _state.value.isBusy

    /**
     * Starts a listen. [projection] is required for [ListenMode.AUTO] and
     * [ListenMode.PHONE_AUDIO] and is stopped by the time capture ends.
     * Returns false (and releases [projection]) if a listen is already running.
     */
    fun start(mode: ListenMode, projection: MediaProjection? = null): Boolean {
        if (isBusy) {
            projection?.stop()
            return false
        }
        recognition.sweepTempFiles()
        resetMeter()
        val first = if (mode.needsProjection) ListenMode.PHONE_AUDIO else mode
        // Set synchronously so anyone watching (the service) sees busy immediately.
        _state.value = ListenState.Listening(mode, first, 0, durationFor(first))
        job = scope.launch { run(mode, projection) }
        return true
    }

    private suspend fun run(mode: ListenMode, projection: MediaProjection?) {
        var source = if (mode.needsProjection) ListenMode.PHONE_AUDIO else mode
        var fellBack = false
        var viaOutputMix = false

        var take = if (source == ListenMode.PHONE_AUDIO) {
            try {
                when {
                    projection != null -> record(mode, source, fellBack) { total, live, onLevel ->
                        PlaybackCaptureSource(projection).record(total, live, onLevel)
                    }
                    // No consent token: the experimental output-mix route, if it's switched on.
                    settings.current().outputMix -> {
                        viaOutputMix = true
                        Log.i(TAG, "phone audio via output mix")
                        record(mode, source, fellBack, firstTryMs = OUTPUT_MIX_FIRST_TRY_MS) { total, live, onLevel ->
                            outputMix.record(total, live, onLevel)
                        }
                    }
                    else -> return fail(RecognitionError.ProjectionDenied, mode)
                }
            } catch (e: CaptureUnavailableException) {
                null
            } catch (e: OutputMixUnavailableException) {
                Log.w(TAG, "output mix unavailable", e)
                null
            }
        } else {
            null
        }
        take?.early?.let { return found(it, mode, source, fellBack) }
        var clip = take?.clip

        if (source == ListenMode.PHONE_AUDIO) Log.i(TAG, "phone audio: ${clip?.loudnessDb() ?: "capture failed"} dBFS")
        val phoneSilent = source == ListenMode.PHONE_AUDIO && (clip == null || clip.loudnessDb() < Signal.SILENCE_DB)
        if (phoneSilent) {
            // Silence while music is playing: the sound is there, this route just can't reach it.
            val unheard = viaOutputMix && context.getSystemService(AudioManager::class.java)?.isMusicActive == true
            if (unheard) Log.i(TAG, "output mix silent while music is active (speaker / spatializer?)")
            if (mode != ListenMode.AUTO) {
                return fail(if (unheard) RecognitionError.SpeakerUnheard else RecognitionError.CaptureBlocked, mode)
            }
            source = ListenMode.AROUND_ME
            fellBack = true
            clip = null
        }

        if (clip == null) {
            // Auto keeps one countdown: the mic gets what's left of it (with
            // enough to match), so the switch doesn't restart the clock.
            val used = if (fellBack) take?.usedMs ?: 0L else 0L
            val micMs = if (fellBack) maxOf(durationFor(source) - used, MIN_FALLBACK_MS) else durationFor(source)
            take = try {
                record(mode, source, fellBack, recordMs = micMs, offsetMs = used) { total, live, onLevel -> mic.record(total, live, onLevel) }
            } catch (e: MicUnavailableException) {
                return fail(RecognitionError.MicUnavailable, mode)
            } catch (e: SecurityException) {
                return fail(RecognitionError.MicPermissionDenied, mode)
            }
            take.early?.let { return found(it, mode, source, fellBack) }
            clip = take.clip
            Log.i(TAG, "mic${if (fellBack) " (fallback)" else ""}: ${clip.loudnessDb()} dBFS")
            if (clip.loudnessDb() < Signal.SILENCE_DB) return fail(RecognitionError.TooQuiet, mode)
        }

        _state.value = ListenState.Identifying(mode, source, fellBack)
        _state.value = when (val r = recognition.recognize(clip, source)) {
            is RecognitionResult.Match -> ListenState.Found(r.song, mode, source, fellBack)
            // No internet: keep the fingerprint (never the audio) and identify it later.
            is RecognitionResult.Failure ->
                if (r.error == RecognitionError.NoInternet && mode != ListenMode.HUM && offline.save(clip, source)) {
                    ListenState.Failed(RecognitionError.SavedOffline, mode)
                } else {
                    ListenState.Failed(r.error, mode)
                }
        }
    }

    /** A finished recording, plus the song if an early try already found it. */
    private class Take(val clip: AudioClip, val early: Song?, val usedMs: Long)

    private suspend fun record(
        mode: ListenMode,
        source: ListenMode,
        fellBack: Boolean,
        firstTryMs: Long = FIRST_TRY_MS,
        recordMs: Long = durationFor(source),
        /** Time already counted down before this recording (Auto's phone part). */
        offsetMs: Long = 0,
        recorder: suspend (Long, LiveRecording, (Float) -> Unit) -> AudioClip,
    ): Take = coroutineScope {
        val total = recordMs
        val shownTotal = offsetMs + total
        val live = LiveRecording()
        var elapsed = 0L
        var early: Song? = null
        _state.value = ListenState.Listening(mode, source, offsetMs, shownTotal, fellBack)
        val tries = launch {
            early = tryEarly(live, source, firstTryMs)
            if (early != null) live.stop()
        }
        val clip = recorder(total, live) { level ->
            elapsed += 50
            _levels.update { it.drop(1) + level }
            _state.value = ListenState.Listening(mode, source, offsetMs + elapsed.coerceAtMost(total), shownTotal, fellBack)
        }
        // Recording ran to the end without a hit: the full clip gets the final, fallback-enabled try.
        if (early == null) tries.cancelAndJoin()
        Take(clip, early, elapsed)
    }

    /**
     * While recording, sends what's there so far every couple of seconds and
     * returns the first match. Also ends phone capture early when it's digital
     * silence, so Auto can switch to the mic without waiting out the clock.
     */
    private suspend fun tryEarly(live: LiveRecording, source: ListenMode, firstTryMs: Long): Song? {
        val shazamFirst = recognition.canTryEarly(source)
        val start = SystemClock.elapsedRealtime()
        // Phone audio that's digitally silent means nothing is playing: say so
        // early, so Auto moves to the mic without waiting for the first try.
        if (source == ListenMode.PHONE_AUDIO && firstTryMs > SILENCE_CHECK_MS) {
            delay(SILENCE_CHECK_MS)
            val clip = live.snapshot()
            if (clip != null && clip.loudnessDb() < Signal.DIGITAL_SILENCE_DB) {
                Log.i(TAG, "phone audio silent at ${clip.durationMs} ms; ending capture early")
                live.stop()
                return null
            }
        }
        var nextAt = firstTryMs
        while (true) {
            // Tries start on a fixed beat from the start of listening, so a slow
            // request (Shazam often takes 2 s) doesn't push the next one back.
            delay((nextAt - (SystemClock.elapsedRealtime() - start)).coerceAtLeast(MIN_GAP_MS))
            nextAt += TRY_EVERY_MS
            val clip = live.snapshot() ?: return null
            val db = clip.loudnessDb()
            if (source == ListenMode.PHONE_AUDIO && db < Signal.DIGITAL_SILENCE_DB) {
                Log.i(TAG, "phone audio silent at ${clip.durationMs} ms; ending capture early")
                live.stop()
                return null
            }
            if (!shazamFirst) return null
            if (db >= Signal.SILENCE_DB) {
                val r = recognition.recognizeEarly(clip, source)
                Log.i(TAG, "early try at ${clip.durationMs} ms: ${r::class.simpleName}")
                when (r) {
                    is RecognitionResult.Match -> {
                        Log.i(TAG, "matched early, at ${clip.durationMs} ms")
                        return r.song
                    }
                    // Offline or rate-limited: leave it to the final try and its fallbacks.
                    is RecognitionResult.Failure -> if (r.error != RecognitionError.NothingFound) return null
                }
            }
        }
    }

    private fun found(song: Song, mode: ListenMode, source: ListenMode, fellBack: Boolean) {
        _state.value = ListenState.Found(song, mode, source, fellBack)
    }

    private fun fail(error: RecognitionError, mode: ListenMode) {
        _state.value = ListenState.Failed(error, mode)
    }

    private fun resetMeter() {
        _levels.value = List(METER_BARS) { 0f }
    }

    /** Stops a recording or request in flight; nothing is sent once cancelled. */
    fun cancel() {
        job?.cancel()
        job = null
        _state.value = ListenState.Idle
    }

    /** For failures that happen before a listen can start (permission, consent). */
    fun report(error: RecognitionError, mode: ListenMode) {
        if (!isBusy) _state.value = ListenState.Failed(error, mode)
    }

    fun reset() {
        if (!isBusy) _state.value = ListenState.Idle
    }

    companion object {
        const val METER_BARS = 40

        /** First early try once there's this much audio; Shazam often needs no more. */
        private const val FIRST_TRY_MS = 3_000L
        /** The output mix hears about half the sound, so it needs a longer first clip. */
        private const val OUTPUT_MIX_FIRST_TRY_MS = 4_500L
        /** The least the mic gets after Auto switches to it, even if that stretches the countdown. */
        private const val MIN_FALLBACK_MS = 6_000L
        /** When to check whether phone audio is plain silence. */
        private const val SILENCE_CHECK_MS = 1_500L
        /** Early tries start this far apart, start to start; a slow request (~1 s) spaces them out further. */
        private const val TRY_EVERY_MS = 1_000L
        /** Never send two tries closer than this, to stay under Shazam's rate limit. */
        private const val MIN_GAP_MS = 500L
        private const val TAG = "TuneTap"

        fun durationFor(source: ListenMode): Long = when (source) {
            ListenMode.HUM -> 12_000 // a melody needs a phrase or two
            else -> 10_000
        }
    }
}
