package org.tunetap.audio

import android.media.audiofx.Visualizer
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject

class OutputMixUnavailableException(cause: Throwable? = null) : Exception("Can't read the output mix", cause)

/**
 * Experimental: hears what the phone is playing without MediaProjection, so
 * without Android's screen-share prompt.
 *
 * Android's Visualizer on session 0 exposes the output mix to anyone with the
 * mic permission. It isn't meant for recording: each read returns only the
 * latest [captureSize] 8-bit mono samples. Reading faster than that window
 * fills means consecutive reads overlap, and [Stitcher] lines them up into
 * one continuous stream. 8-bit is coarse, but fingerprints only need peaks.
 *
 * Limits: apps that forbid capture may still show up here (Android doesn't
 * apply the playback-capture opt-out to it), and audio sent straight to
 * hardware (offloaded music playback) never passes the mixer and is missed.
 */
class OutputMixSource @Inject constructor() {

    suspend fun record(durationMs: Long, live: LiveRecording, onLevel: (Float) -> Unit): AudioClip = withContext(Dispatchers.IO) {
        val visualizer = try {
            Visualizer(0).apply {
                enabled = false
                captureSize = Visualizer.getCaptureSizeRange()[1]
                scalingMode = Visualizer.SCALING_MODE_AS_PLAYED
                enabled = true
            }
        } catch (e: Exception) {
            throw OutputMixUnavailableException(e)
        }
        // The Visualizer reports its rate in milliHertz.
        val rate = (visualizer.samplingRate / 1000).takeIf { it > 0 } ?: 48_000
        val window = ByteArray(visualizer.captureSize)
        val stitcher = Stitcher(window.size, totalSamples = (rate * durationMs / 1000).toInt())
        val written = AtomicInteger(0)
        live.snapshotter = { stitcher.clip(written.get(), rate) }
        try {
            val start = SystemClock.elapsedRealtime()
            var lastLevelAt = 0L
            while (!stitcher.full && !live.stopRequested && SystemClock.elapsedRealtime() - start < durationMs + 2_000) {
                ensureActive()
                val now = SystemClock.elapsedRealtime()
                if (visualizer.getWaveForm(window) != Visualizer.SUCCESS) throw OutputMixUnavailableException()
                stitcher.add(window, expectedNew = ((now - stitcher.lastAt) * rate / 1000).toInt(), at = now)
                written.set(stitcher.size)
                if (now - lastLevelAt >= 50) {
                    onLevel(Signal.meterLevel(stitcher.recentDb()))
                    lastLevelAt = now
                }
                // A window lasts ~21 ms at 48 kHz; reading every 8 ms keeps reads overlapping.
                Thread.sleep(8)
            }
        } finally {
            Log.i("TuneTap", "output mix: ${stitcher.size} samples at $rate Hz, ${stitcher.gaps} gaps")
            live.snapshotter = null
            runCatching { visualizer.enabled = false }
            visualizer.release()
        }
        stitcher.clip(stitcher.size, rate)
    }
}

/**
 * Joins overlapping snapshots of a moving window into one stream. Each new
 * window should equal the previous one shifted left by however many samples
 * arrived in between; that shift is found by comparison, nearest the shift
 * the elapsed time predicts (which also settles flat stretches like silence,
 * where every shift matches).
 */
internal class Stitcher(private val windowSize: Int, private val totalSamples: Int) {
    private val out = ByteArray(totalSamples)
    private val previous = ByteArray(windowSize)
    private var hasPrevious = false

    var size = 0
        private set
    var lastAt = 0L
        private set
    val full get() = size >= totalSamples

    /** Windows that didn't overlap the one before: audio was lost there. */
    var gaps = 0
        private set

    fun add(window: ByteArray, expectedNew: Int, at: Long) {
        if (!hasPrevious) {
            append(window, 0)
        } else {
            val shift = findShift(window, expectedNew.coerceIn(0, windowSize))
            when {
                shift == 0 -> return // nothing new yet
                shift < 0 -> { gaps++; append(window, 0) } // fell behind: keep what we have
                else -> append(window, windowSize - shift)
            }
        }
        window.copyInto(previous)
        hasPrevious = true
        lastAt = at
    }

    /**
     * New samples in [window] relative to the previous one, or -1 if they don't
     * overlap. Tries shifts outward from [expected], so the first match is the nearest.
     */
    internal fun findShift(window: ByteArray, expected: Int): Int {
        val max = windowSize - MIN_OVERLAP
        for (d in 0..max) {
            val above = expected + d
            if (above <= max && overlaps(window, above)) return above
            val below = expected - d
            if (d > 0 && below >= 0 && overlaps(window, below)) return below
            if (above > max && below < 0) break
        }
        return -1
    }

    private fun overlaps(window: ByteArray, shift: Int): Boolean {
        val n = windowSize - shift
        var mismatches = 0
        val allowed = n / 50 // 2%: tolerate the odd rounding difference
        for (i in 0 until n) {
            if (window[i] != previous[i + shift]) {
                if (++mismatches > allowed) return false
            }
        }
        return true
    }

    private fun append(window: ByteArray, from: Int) {
        val n = minOf(windowSize - from, totalSamples - size)
        if (n > 0) window.copyInto(out, size, from, from + n)
        size += maxOf(n, 0)
    }

    /** dBFS of the last ~50 ms, for the meter. */
    fun recentDb(): Float {
        val n = minOf(size, 2_400)
        if (n == 0) return -90f
        val pcm = ShortArray(n) { i -> toPcm(out[size - n + i]) }
        return Signal.dbfs(pcm, 0, n)
    }

    /** The first [count] samples as a 16 kHz mono clip. */
    fun clip(count: Int, rate: Int): AudioClip {
        val pcm = ShortArray(count) { toPcm(out[it]) }
        return AudioClip(Signal.toMono(pcm, count, 1, rate, MicSource.RATE), MicSource.RATE)
    }

    internal fun clipBytes(): ByteArray = out.copyOf(size)

    private fun toPcm(b: Byte): Short = (((b.toInt() and 0xFF) - 128) shl 8).toShort()

    private companion object {
        /** Below this many shared samples, a "match" could be chance. */
        const val MIN_OVERLAP = 64
    }
}
