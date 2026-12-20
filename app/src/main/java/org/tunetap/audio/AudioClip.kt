package org.tunetap.audio

import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/** Mono 16-bit PCM held in memory only for as long as recognition needs it. */
class AudioClip(val samples: ShortArray, val sampleRate: Int) {
    val durationMs: Long get() = samples.size * 1000L / sampleRate

    /** Loudness of the whole clip in dBFS (0 = full scale, -90 = digital silence). */
    fun loudnessDb(): Float = Signal.dbfs(samples, 0, samples.size)
}

/**
 * Shared with a recording in progress: lets the listen peek at what has been
 * recorded so far (to try recognising early) and end it once a song is found.
 */
class LiveRecording {
    @Volatile var stopRequested = false
        private set

    @Volatile internal var snapshotter: (() -> AudioClip)? = null

    /** What's been recorded so far, as 16 kHz mono; null before recording starts. */
    fun snapshot(): AudioClip? = snapshotter?.invoke()

    fun stop() { stopRequested = true }
}

object Signal {
    /** Below this is digital silence: capture blocked, or nothing playing at all. */
    const val DIGITAL_SILENCE_DB = -80f

    /** Below this the clip carries nothing a recogniser can use. */
    const val SILENCE_DB = -55f

    fun dbfs(buf: ShortArray, from: Int, to: Int): Float {
        if (to <= from) return -90f
        var sum = 0.0
        for (i in from until to) {
            val s = buf[i] / 32768.0
            sum += s * s
        }
        val rms = sqrt(sum / (to - from))
        return max(-90.0, 20 * log10(max(rms, 1e-9))).toFloat()
    }

    /** dBFS → 0..1 for drawing; -60 dB and below reads as empty. */
    fun meterLevel(db: Float): Float = ((db + 60f) / 60f).coerceIn(0f, 1f)

    /**
     * Downmixes interleaved PCM to mono and resamples it with a linear interpolator.
     * Good enough for fingerprinting, which looks at energy peaks well under 4 kHz;
     * averaging over the source span when decimating keeps aliasing down.
     */
    fun toMono(
        interleaved: ShortArray,
        length: Int,
        channels: Int,
        inRate: Int,
        outRate: Int,
    ): ShortArray {
        val frames = length / channels
        val mono = FloatArray(frames)
        for (f in 0 until frames) {
            var acc = 0f
            for (c in 0 until channels) acc += interleaved[f * channels + c]
            mono[f] = acc / channels
        }
        if (inRate == outRate) return ShortArray(frames) { mono[it].toInt().toShort() }

        val outFrames = (frames.toLong() * outRate / inRate).toInt()
        val step = inRate.toDouble() / outRate
        return ShortArray(outFrames) { i ->
            val start = i * step
            val end = minOf(start + step, frames.toDouble())
            var a = start.toInt()
            val b = maxOf(a + 1, end.toInt())
            var acc = 0f
            var n = 0
            while (a < b && a < frames) { acc += mono[a]; n++; a++ }
            (if (n == 0) 0f else acc / n).toInt().coerceIn(-32768, 32767).toShort()
        }
    }
}
