package org.tunetap.audio

import android.media.audiofx.Visualizer
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import dagger.hilt.android.qualifiers.ApplicationContext

class OutputMixUnavailableException(cause: Throwable? = null) : Exception("Can't read the output mix", cause)

/**
 * Experimental: hears what the phone is playing without MediaProjection, so
 * without Android's screen-share prompt.
 *
 * Android's Visualizer on session 0 exposes the output mix to anyone with the
 * mic permission. It isn't meant for recording, and measured on a Pixel it
 * shows a fresh, unrelated ~21 ms block (1024 8-bit samples at 48 kHz) about
 * every 40 ms: roughly half the audio, in pieces that don't join. So each new
 * block is placed at the moment it appeared, with soft edges, and the holes
 * are left quiet ([TimedAssembler]). Fingerprints only need peaks at the right
 * times, so a half-covered clip can still match.
 *
 * Limits: audio sent straight to hardware (offloaded music playback) never
 * passes the mixer and is missed.
 */
class OutputMixSource @Inject constructor(@ApplicationContext private val context: Context) {

    /**
     * The audio session of whatever media is playing, or 0 for the whole output
     * mix. Attaching to the player's own session reaches music that bypasses
     * the main mix, such as audio routed through the spatializer on the
     * speaker. Android has no public getter for it, but every playback
     * configuration's description names it.
     */
    private fun playingSession(): Int {
        val am = context.getSystemService(AudioManager::class.java) ?: return 0
        return am.activePlaybackConfigurations
            .filter { it.audioAttributes.usage == AudioAttributes.USAGE_MEDIA || it.audioAttributes.usage == AudioAttributes.USAGE_GAME }
            .map { it.toString() }
            .filter { "state:started" in it }
            .firstNotNullOfOrNull { SESSION.find(it)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { id -> id > 0 } }
            ?: 0
    }

    suspend fun record(durationMs: Long, live: LiveRecording, onLevel: (Float) -> Unit): AudioClip = withContext(Dispatchers.IO) {
        val session = playingSession()
        Log.i("TuneTap", "output mix: listening on session $session")
        val visualizer = try {
            Visualizer(session).apply {
                enabled = false
                captureSize = Visualizer.getCaptureSizeRange()[1]
                // Full scale whatever the volume: 8-bit samples at a low volume
                // leave almost no signal to fingerprint.
                scalingMode = Visualizer.SCALING_MODE_NORMALIZED
                enabled = true
            }
        } catch (e: Exception) {
            throw OutputMixUnavailableException(e)
        }
        // The Visualizer reports its rate in milliHertz.
        val rate = (visualizer.samplingRate / 1000).takeIf { it > 0 } ?: 48_000
        val window = ByteArray(visualizer.captureSize)
        val previous = ByteArray(window.size)
        val assembler = TimedAssembler(window.size, totalSamples = (rate * durationMs / 1000).toInt())
        val written = AtomicInteger(0)
        live.snapshotter = { assembler.clip(written.get(), rate) }
        val start = SystemClock.elapsedRealtime()
        try {
            var lastLevelAt = 0L
            while (!live.stopRequested) {
                ensureActive()
                val elapsed = SystemClock.elapsedRealtime() - start
                if (elapsed >= durationMs) break
                if (visualizer.getWaveForm(window) != Visualizer.SUCCESS) throw OutputMixUnavailableException()
                if (!window.contentEquals(previous)) {
                    // The block is the audio that just played: it ends now.
                    assembler.place(window, endAt = (elapsed * rate / 1000).toInt())
                    window.copyInto(previous)
                }
                written.set(minOf((elapsed * rate / 1000).toInt(), assembler.capacity))
                if (elapsed - lastLevelAt >= 50) {
                    onLevel(Signal.meterLevel(assembler.recentDb(written.get())))
                    lastLevelAt = elapsed
                }
                Thread.sleep(5)
            }
        } finally {
            Log.i("TuneTap", "output mix: ${assembler.blocks} blocks, ${"%.0f".format(assembler.coverage(written.get()) * 100)}% covered, $rate Hz")
            live.snapshotter = null
            runCatching { visualizer.enabled = false }
            visualizer.release()
        }
        assembler.clip(written.get(), rate)
    }
}

private val SESSION = Regex("""sessionId:(\d+)""")

/**
 * Lays blocks of 8-bit audio onto a timeline at the positions they were heard,
 * tapering each block's edges so the cuts don't add clicks (which would read
 * as extra peaks). Unfilled stretches stay silent.
 */
internal class TimedAssembler(private val blockSize: Int, totalSamples: Int) {
    private val out = ShortArray(totalSamples)
    private val filled = BooleanArray(totalSamples)
    val capacity = totalSamples

    var blocks = 0
        private set

    fun place(block: ByteArray, endAt: Int) {
        val start = endAt - blockSize
        for (i in block.indices) {
            val at = start + i
            if (at < 0 || at >= out.size) continue
            out[at] = (toPcm(block[i]) * taper(i)).toInt().toShort()
            filled[at] = true
        }
        blocks++
    }

    /** Raised-cosine ramps over the first and last [EDGE] samples. */
    private fun taper(i: Int): Float {
        val d = minOf(i, blockSize - 1 - i)
        return if (d >= EDGE) 1f else (0.5f - 0.5f * kotlin.math.cos(Math.PI.toFloat() * d / EDGE))
    }

    fun coverage(upTo: Int): Float {
        val n = minOf(upTo, out.size)
        if (n == 0) return 0f
        var c = 0
        for (i in 0 until n) if (filled[i]) c++
        return c.toFloat() / n
    }

    /** dBFS of the last ~50 ms that has sound, for the meter. */
    fun recentDb(upTo: Int): Float {
        val end = minOf(upTo, out.size)
        val from = maxOf(0, end - 2_400)
        return Signal.dbfs(out, from, end)
    }

    fun clip(count: Int, rate: Int): AudioClip {
        val n = minOf(count, out.size)
        return AudioClip(Signal.toMono(out, n, 1, rate, MicSource.RATE), MicSource.RATE)
    }

    private fun toPcm(b: Byte): Float = (((b.toInt() and 0xFF) - 128) shl 8).toFloat()

    private companion object {
        const val EDGE = 48
    }
}
