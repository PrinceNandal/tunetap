package org.tunetap.session

import android.media.projection.MediaProjection
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.tunetap.audio.AudioClip
import org.tunetap.audio.CaptureUnavailableException
import org.tunetap.audio.MicSource
import org.tunetap.audio.MicUnavailableException
import org.tunetap.audio.PlaybackCaptureSource
import org.tunetap.audio.Signal
import org.tunetap.di.ApplicationScope
import org.tunetap.recognition.ListenMode
import org.tunetap.recognition.RecognitionError
import org.tunetap.recognition.RecognitionRepository
import org.tunetap.recognition.RecognitionResult
import org.tunetap.recognition.Song
import javax.inject.Inject
import javax.inject.Singleton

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
    @ApplicationScope private val scope: CoroutineScope,
    private val mic: MicSource,
    private val recognition: RecognitionRepository,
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

        var clip = if (source == ListenMode.PHONE_AUDIO) {
            if (projection == null) return fail(RecognitionError.ProjectionDenied, mode)
            try {
                record(mode, source, fellBack) { total, onLevel -> PlaybackCaptureSource(projection).record(total, onLevel) }
            } catch (e: CaptureUnavailableException) {
                null
            }
        } else {
            null
        }

        if (source == ListenMode.PHONE_AUDIO) Log.i(TAG, "phone audio: ${clip?.loudnessDb() ?: "capture failed"} dBFS")
        val phoneSilent = source == ListenMode.PHONE_AUDIO && (clip == null || clip.loudnessDb() < Signal.SILENCE_DB)
        if (phoneSilent) {
            if (mode != ListenMode.AUTO) return fail(RecognitionError.CaptureBlocked, mode)
            source = ListenMode.AROUND_ME
            fellBack = true
            resetMeter()
            clip = null
        }

        if (clip == null) {
            clip = try {
                record(mode, source, fellBack) { total, onLevel -> mic.record(total, onLevel) }
            } catch (e: MicUnavailableException) {
                return fail(RecognitionError.MicUnavailable, mode)
            } catch (e: SecurityException) {
                return fail(RecognitionError.MicPermissionDenied, mode)
            }
            Log.i(TAG, "mic${if (fellBack) " (fallback)" else ""}: ${clip.loudnessDb()} dBFS")
            if (clip.loudnessDb() < Signal.SILENCE_DB) return fail(RecognitionError.TooQuiet, mode)
        }

        _state.value = ListenState.Identifying(mode, source, fellBack)
        _state.value = when (val r = recognition.recognize(clip, source)) {
            is RecognitionResult.Match -> ListenState.Found(r.song, mode, source, fellBack)
            is RecognitionResult.Failure -> ListenState.Failed(r.error, mode)
        }
    }

    private suspend fun record(
        mode: ListenMode,
        source: ListenMode,
        fellBack: Boolean,
        recorder: suspend (Long, (Float) -> Unit) -> AudioClip,
    ): AudioClip {
        val total = durationFor(source)
        var elapsed = 0L
        _state.value = ListenState.Listening(mode, source, 0, total, fellBack)
        return recorder(total) { level ->
            elapsed += 50
            _levels.update { it.drop(1) + level }
            _state.value = ListenState.Listening(mode, source, elapsed.coerceAtMost(total), total, fellBack)
        }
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
        private const val TAG = "TuneTap"

        fun durationFor(source: ListenMode): Long = when (source) {
            ListenMode.HUM -> 12_000 // a melody needs a phrase or two
            else -> 10_000
        }
    }
}
