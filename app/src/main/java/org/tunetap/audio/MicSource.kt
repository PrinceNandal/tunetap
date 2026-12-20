package org.tunetap.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import javax.inject.Inject

class MicUnavailableException : Exception("The microphone could not be opened")

/** Records from the phone's microphone. Callers must hold RECORD_AUDIO. */
class MicSource @Inject constructor() {

    /**
     * Records [durationMs] of mono audio at [RATE] and reports a meter level (0..1)
     * roughly every 50 ms. Cancelling the coroutine stops the recording.
     */
    @SuppressLint("MissingPermission")
    suspend fun record(durationMs: Long, onLevel: (Float) -> Unit): AudioClip = withContext(Dispatchers.IO) {
        val chunk = RATE / 20
        val minBuf = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val record = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuf, chunk * 2 * 4),
        )
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            throw MicUnavailableException()
        }
        val total = (RATE * durationMs / 1000).toInt()
        val out = ShortArray(total)
        var filled = 0
        try {
            record.startRecording()
            while (filled < total) {
                ensureActive()
                val n = record.read(out, filled, minOf(chunk, total - filled))
                if (n < 0) throw MicUnavailableException()
                onLevel(Signal.meterLevel(Signal.dbfs(out, filled, filled + n)))
                filled += n
            }
        } finally {
            runCatching { record.stop() }
            record.release()
        }
        AudioClip(out, RATE)
    }

    companion object {
        const val RATE = 16_000
    }
}
