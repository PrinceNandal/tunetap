package org.tunetap.audio

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger

class CaptureUnavailableException(cause: Throwable? = null) :
    Exception("Playback capture could not start", cause)

/**
 * Records what other apps are playing, through Android's playback-capture API.
 *
 * It taps the mix before it reaches the output, so it hears the same audio
 * whether it is going to the speaker, wired earphones or Bluetooth. Apps that
 * opt out of capture (or play with other usages, like calls) come through as
 * silence — the caller decides what to do about that.
 *
 * Owns [projection] for the length of one capture and stops it at the end, so
 * the system's "sharing" indicator disappears as soon as recording is done.
 */
class PlaybackCaptureSource(private val projection: MediaProjection) {

    @Volatile private var stoppedBySystem = false

    @SuppressLint("MissingPermission") // RECORD_AUDIO is checked before a listen starts.
    suspend fun record(durationMs: Long, live: LiveRecording, onLevel: (Float) -> Unit): AudioClip = withContext(Dispatchers.IO) {
        // Must be registered before capturing on Android 14+. Fires if the user
        // ends sharing from the status-bar chip; we then return what we have.
        val callback = object : MediaProjection.Callback() {
            override fun onStop() { stoppedBySystem = true }
        }
        projection.registerCallback(callback, Handler(Looper.getMainLooper()))

        val record = try {
            build(SOURCE_RATE)
        } catch (e: Exception) {
            projection.unregisterCallback(callback)
            projection.stop()
            throw CaptureUnavailableException(e)
        }

        val chunkFrames = SOURCE_RATE / 20
        val totalFrames = (SOURCE_RATE * durationMs / 1000).toInt()
        val raw = ShortArray(totalFrames * CHANNELS)
        val written = AtomicInteger(0)
        var filled = 0
        live.snapshotter = { AudioClip(Signal.toMono(raw, written.get(), CHANNELS, SOURCE_RATE, MicSource.RATE), MicSource.RATE) }
        try {
            record.startRecording()
            while (filled < raw.size && !stoppedBySystem && !live.stopRequested) {
                ensureActive()
                val n = record.read(raw, filled, minOf(chunkFrames * CHANNELS, raw.size - filled))
                if (n < 0) throw CaptureUnavailableException()
                onLevel(Signal.meterLevel(Signal.dbfs(raw, filled, filled + n)))
                filled += n
                written.set(filled)
            }
        } finally {
            live.snapshotter = null
            runCatching { record.stop() }
            record.release()
            projection.unregisterCallback(callback)
            projection.stop()
        }
        AudioClip(Signal.toMono(raw, filled, CHANNELS, SOURCE_RATE, MicSource.RATE), MicSource.RATE)
    }

    @SuppressLint("MissingPermission")
    private fun build(rate: Int): AudioRecord {
        val config = AudioPlaybackCaptureConfiguration.Builder(projection)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .build()
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(rate)
            .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
            .build()
        val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        return AudioRecord.Builder()
            .setAudioFormat(format)
            .setBufferSizeInBytes(maxOf(minBuf, rate / 20 * CHANNELS * 2 * 4))
            .setAudioPlaybackCaptureConfig(config)
            .build()
            .also { check(it.state == AudioRecord.STATE_INITIALIZED) { "AudioRecord not initialised" } }
    }

    private companion object {
        /** The system mixer's native rate on Pixels; downmixed and resampled to 16 kHz afterwards. */
        const val SOURCE_RATE = 48_000
        const val CHANNELS = 2
    }
}
