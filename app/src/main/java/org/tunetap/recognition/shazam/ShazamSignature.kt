package org.tunetap.recognition.shazam

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import java.util.zip.CRC32
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin

/**
 * Shazam's audio fingerprint, ported from SongRec (GPL-3.0,
 * github.com/marin-m/SongRec, src/core/fingerprinting). Only these peaks
 * leave the phone, never the audio itself.
 */
class ShazamSignature internal constructor(
    val sampleRate: Int,
    val sampleCount: Int,
    /** Four frequency bands: 250–520 Hz, 520–1450 Hz, 1450–3500 Hz, 3500–5500 Hz. */
    internal val bands: Array<MutableList<Peak>>,
) {
    internal class Peak(val fftPass: Int, val magnitude: Int, val bin: Int)

    val durationMs: Int get() = (sampleCount.toLong() * 1000 / sampleRate).toInt()
    val peakCount: Int get() = bands.sumOf { it.size }

    fun toDataUri(): String = DATA_URI_PREFIX + Base64.getEncoder().encodeToString(encode())

    internal fun encode(): ByteArray {
        val body = ByteBuffer.allocate(64 + peakCount * 10 + 4 * 16).order(ByteOrder.LITTLE_ENDIAN)
        body.putInt(0xcafe2580.toInt())
        body.putInt(0) // crc32, filled in below
        body.putInt(0) // size minus header, filled in below
        body.putInt(0x94119c00.toInt())
        repeat(3) { body.putInt(0) }
        body.putInt(sampleRateId(sampleRate) shl 27)
        repeat(2) { body.putInt(0) }
        body.putInt(sampleCount + (sampleRate * 0.24f).toInt())
        body.putInt((15 shl 19) + 0x40000)
        body.putInt(0x40000000)
        body.putInt(0) // size minus header, again

        bands.forEachIndexed { band, peaks ->
            if (peaks.isEmpty()) return@forEachIndexed
            val chunk = ByteBuffer.allocate(peaks.size * 10).order(ByteOrder.LITTLE_ENDIAN)
            var pass = 0
            for (p in peaks) {
                if (p.fftPass - pass >= 255) {
                    chunk.put(0xff.toByte())
                    chunk.putInt(p.fftPass)
                    pass = p.fftPass
                }
                chunk.put((p.fftPass - pass).toByte())
                chunk.putShort(p.magnitude.toShort())
                chunk.putShort(p.bin.toShort())
                pass = p.fftPass
            }
            val len = chunk.position()
            body.putInt(0x60030040 + band)
            body.putInt(len)
            body.put(chunk.array(), 0, len)
            repeat((4 - len % 4) % 4) { body.put(0) }
        }

        val size = body.position()
        body.putInt(8, size - 48)
        body.putInt(52, size - 48)
        val bytes = body.array().copyOf(size)
        val crc = CRC32().apply { update(bytes, 8, size - 8) }.value.toInt()
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).putInt(4, crc)
        return bytes
    }

    companion object {
        const val DATA_URI_PREFIX = "data:audio/vnd.shazam.sig;base64,"
        const val SAMPLE_RATE = 16_000

        /** Shazam expects 12 s; shorter clips are padded with silence, longer ones use the middle. */
        private const val WINDOW_SAMPLES = 12 * SAMPLE_RATE

        private fun sampleRateId(rate: Int) = when (rate) {
            8000 -> 1; 11025 -> 2; 16000 -> 3; 32000 -> 4; 44100 -> 5; 48000 -> 6
            else -> error("Unsupported sample rate $rate")
        }

        /** [samples] must be mono 16-bit PCM at 16 kHz. */
        fun from(samples: ShortArray): ShazamSignature {
            val window = when {
                samples.size < WINDOW_SAMPLES -> samples.copyOf(WINDOW_SAMPLES)
                samples.size > WINDOW_SAMPLES -> {
                    val mid = samples.size / 2
                    samples.copyOfRange(mid - WINDOW_SAMPLES / 2, mid + WINDOW_SAMPLES / 2)
                }
                else -> samples
            }
            return Generator(window.size).run(window)
        }
    }
}

/** A straight port of SongRec's SignatureGenerator; ring indices wrap at 256 like its u8 counters. */
private class Generator(sampleCount: Int) {
    private val ring = ShortArray(2048)
    private var ringIndex = 0
    private val re = DoubleArray(2048)
    private val im = DoubleArray(2048)
    private val fftOutputs = Array(256) { FloatArray(1025) }
    private var fftIndex = 0
    private val spreadOutputs = Array(256) { FloatArray(1025) }
    private var spreadIndex = 0
    private var spreadDone = 0
    private val signature = ShazamSignature(
        ShazamSignature.SAMPLE_RATE, sampleCount, Array(4) { mutableListOf() },
    )

    fun run(samples: ShortArray): ShazamSignature {
        var i = 0
        while (i + 128 <= samples.size) {
            doFft(samples, i)
            doPeakSpreading()
            spreadDone++
            if (spreadDone >= 46) doPeakRecognition()
            i += 128
        }
        return signature
    }

    private fun doFft(samples: ShortArray, from: Int) {
        System.arraycopy(samples, from, ring, ringIndex, 128)
        ringIndex = (ringIndex + 128) and 2047
        for (k in 0 until 2048) {
            re[k] = (ring[(k + ringIndex) and 2047] * HANNING[k]).toDouble()
            im[k] = 0.0
        }
        Fft.transform(re, im)
        val out = fftOutputs[fftIndex]
        for (k in 0..1024) {
            out[k] = max(((re[k] * re[k] + im[k] * im[k]) / (1 shl 17)).toFloat(), 1e-10f)
        }
        fftIndex = (fftIndex + 1) and 255
    }

    private fun doPeakSpreading() {
        val source = fftOutputs[(fftIndex - 1) and 255]
        val spread = spreadOutputs[spreadIndex]
        source.copyInto(spread)
        for (p in 0..1022) spread[p] = max(max(spread[p], spread[p + 1]), spread[p + 2])
        for (former in intArrayOf(1, 3, 6)) {
            val f = spreadOutputs[(spreadIndex - former) and 255]
            for (p in 0..1024) f[p] = max(f[p], spread[p])
        }
        spreadIndex = (spreadIndex + 1) and 255
    }

    private fun doPeakRecognition() {
        val fft46 = fftOutputs[(fftIndex - 46) and 255]
        val fft49 = spreadOutputs[(spreadIndex - 49) and 255]
        for (bin in 10..1014) {
            val v = fft46[bin]
            if (v < 1f / 64f || v < fft49[bin - 1]) continue

            var maxNeighbor = 0f
            for (o in FREQ_NEIGHBORS) maxNeighbor = max(maxNeighbor, fft49[bin + o])
            if (v <= maxNeighbor) continue

            var maxOther = maxNeighbor
            for (o in TIME_NEIGHBORS) maxOther = max(maxOther, spreadOutputs[(spreadIndex + o) and 255][bin - 1])
            if (v <= maxOther) continue

            val magnitude = mag(v)
            val before = mag(fft46[bin - 1])
            val after = mag(fft46[bin + 1])
            val variation1 = magnitude * 2f - before - after
            val variation2 = (after - before) * 32f / variation1
            val corrected = (bin * 64 + variation2.toInt()) and 0xFFFF
            val hz = corrected * (16000f / 2f / 1024f / 64f)
            val band = when (hz.toInt()) {
                in 250..519 -> 0
                in 520..1449 -> 1
                in 1450..3499 -> 2
                in 3500..5500 -> 3
                else -> continue
            }
            signature.bands[band] += ShazamSignature.Peak(
                fftPass = spreadDone - 46,
                magnitude = magnitude.toInt().coerceIn(0, 0xFFFF),
                bin = corrected,
            )
        }
    }

    private fun mag(v: Float): Float = max(ln(v), 1f / 64f) * 1477.3f + 6144f

    private companion object {
        val FREQ_NEIGHBORS = intArrayOf(-10, -7, -4, -3, 1, 2, 5, 8)
        val TIME_NEIGHBORS = intArrayOf(-53, -45, 165, 172, 179, 186, 193, 200, 214, 221, 228, 235, 242, 249)

        /** SongRec's table: a Hann window over 2049 points with the leading zero dropped. */
        val HANNING = FloatArray(2048) { i -> (0.5 * (1 - cos(2 * PI * (i + 1) / 2049))).toFloat() }
    }
}

/** In-place iterative radix-2 FFT for 2048 points. */
private object Fft {
    private const val N = 2048
    private val cosTable = DoubleArray(N / 2) { cos(2 * PI * it / N) }
    private val sinTable = DoubleArray(N / 2) { sin(2 * PI * it / N) }

    fun transform(re: DoubleArray, im: DoubleArray) {
        var j = 0
        for (i in 1 until N) {
            var bit = N shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) {
                var t = re[i]; re[i] = re[j]; re[j] = t
                t = im[i]; im[i] = im[j]; im[j] = t
            }
        }
        var size = 2
        while (size <= N) {
            val half = size / 2
            val step = N / size
            var start = 0
            while (start < N) {
                var k = 0
                for (m in start until start + half) {
                    val wr = cosTable[k]
                    val wi = -sinTable[k]
                    val n = m + half
                    val tr = re[n] * wr - im[n] * wi
                    val ti = re[n] * wi + im[n] * wr
                    re[n] = re[m] - tr; im[n] = im[m] - ti
                    re[m] += tr; im[m] += ti
                    k += step
                }
                start += size
            }
            size *= 2
        }
    }
}
