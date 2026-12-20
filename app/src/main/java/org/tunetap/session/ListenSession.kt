package org.tunetap.session

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.tunetap.audio.AudioClip
import org.tunetap.audio.MicSource
import org.tunetap.audio.MicUnavailableException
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
    data class Listening(val mode: ListenMode, val elapsedMs: Long, val totalMs: Long) : ListenState
    data class Identifying(val mode: ListenMode) : ListenState
    data class Found(val song: Song, val mode: ListenMode) : ListenState
    data class Failed(val error: RecognitionError, val mode: ListenMode) : ListenState
}

/**
 * The one place a listen happens. The screen, and later the tile and the
 * foreground service, all start it and watch it here, so there is never more
 * than one recording at a time.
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

    val isBusy: Boolean
        get() = _state.value.let { it is ListenState.Listening || it is ListenState.Identifying }

    fun start(mode: ListenMode) {
        if (isBusy) return
        recognition.sweepTempFiles()
        _levels.value = List(METER_BARS) { 0f }
        job = scope.launch {
            val total = durationFor(mode)
            _state.value = ListenState.Listening(mode, 0, total)
            val clip: AudioClip = try {
                var elapsed = 0L
                mic.record(total) { level ->
                    elapsed += 50
                    _levels.update { it.drop(1) + level }
                    _state.value = ListenState.Listening(mode, elapsed.coerceAtMost(total), total)
                }
            } catch (e: MicUnavailableException) {
                _state.value = ListenState.Failed(RecognitionError.MicUnavailable, mode)
                return@launch
            } catch (e: SecurityException) {
                _state.value = ListenState.Failed(RecognitionError.MicPermissionDenied, mode)
                return@launch
            }
            if (clip.loudnessDb() < Signal.SILENCE_DB) {
                _state.value = ListenState.Failed(RecognitionError.TooQuiet, mode)
                return@launch
            }
            _state.value = ListenState.Identifying(mode)
            _state.value = when (val r = recognition.recognize(clip, mode)) {
                is RecognitionResult.Match -> ListenState.Found(r.song, mode)
                is RecognitionResult.Failure -> ListenState.Failed(r.error, mode)
            }
        }
    }

    /** Stops a recording or request in flight; nothing is sent once cancelled. */
    fun cancel() {
        job?.cancel()
        job = null
        _state.value = ListenState.Idle
    }

    fun reportPermissionDenied(mode: ListenMode) {
        _state.value = ListenState.Failed(RecognitionError.MicPermissionDenied, mode)
    }

    fun reset() {
        if (!isBusy) _state.value = ListenState.Idle
    }

    companion object {
        const val METER_BARS = 40

        fun durationFor(mode: ListenMode): Long = when (mode) {
            ListenMode.HUM -> 12_000   // a melody needs a phrase or two
            else -> 10_000
        }
    }
}
