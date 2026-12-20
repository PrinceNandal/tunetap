package org.tunetap.recognition.shazam

import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tunetap.recognition.RecognitionError
import org.tunetap.recognition.RecognitionResult
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import java.util.zip.CRC32
import kotlin.math.PI
import kotlin.math.sin

class ShazamTest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val shazam = ShazamRecognizer(OkHttpClient(), json, "http://unused")

    /**
     * Short notes (0.1 s) stepping through [from]..[to] Hz, so each pitch comes back
     * only every few seconds. Peaks must stand out in time as well as frequency;
     * a steady tone would rightly give none.
     */
    private fun notes(seconds: Int, from: Double, to: Double, steps: Int = 30): ShortArray {
        val pitches = DoubleArray(steps) { from + (to - from) * it / (steps - 1) }
        return ShortArray(seconds * 16_000) { i ->
            val note = i / 1_600
            val f = pitches[(note * 7) % steps] // jump around rather than glide
            (sin(2 * PI * f * i / 16_000) * 12_000).toInt().toShort()
        }
    }

    @Test fun silenceHasNoPeaks() {
        assertEquals(0, ShazamSignature.from(ShortArray(10 * 16_000)).peakCount)
    }

    @Test fun peaksLandInTheRightBand() {
        val sig = ShazamSignature.from(notes(10, 1600.0, 3200.0))
        assertTrue(sig.bands[2].size > 20)
        assertTrue(sig.bands[0].isEmpty() && sig.bands[3].isEmpty())
        // Corrected bins are 1/64 of an FFT bin: hz = bin * 16000 / 2048 / 64.
        val pitches = DoubleArray(30) { 1600.0 + 1600.0 * it / 29 }
        for (p in sig.bands[2]) {
            val hz = p.bin * 0.1220703125
            assertTrue("peak at $hz Hz", pitches.any { kotlin.math.abs(it - hz) < 10 })
        }
    }

    @Test fun shortClipsArePaddedToTwelveSeconds() {
        val sig = ShazamSignature.from(notes(10, 1000.0, 1400.0))
        assertEquals(12 * 16_000, sig.sampleCount)
        assertEquals(12_000, sig.durationMs)
    }

    @Test fun binaryLayoutMatchesSongRec() {
        val clip = ShortArray(10 * 16_000)
        for (part in listOf(notes(10, 300.0, 500.0), notes(10, 600.0, 1400.0), notes(10, 1600.0, 3200.0), notes(10, 3600.0, 5200.0))) {
            for (i in clip.indices) clip[i] = (clip[i] + part[i] / 4).toShort()
        }
        val sig = ShazamSignature.from(clip)
        val uri = sig.toDataUri()
        assertTrue(uri.startsWith(ShazamSignature.DATA_URI_PREFIX))
        val bytes = Base64.getDecoder().decode(uri.removePrefix(ShazamSignature.DATA_URI_PREFIX))
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0xcafe2580.toInt(), b.getInt(0))
        assertEquals(CRC32().apply { update(bytes, 8, bytes.size - 8) }.value.toInt(), b.getInt(4))
        assertEquals(bytes.size - 48, b.getInt(8))
        assertEquals(0x94119c00.toInt(), b.getInt(12))
        assertEquals(3 shl 27, b.getInt(28))
        assertEquals(12 * 16_000 + 3840, b.getInt(40))
        assertEquals(0x40000000, b.getInt(48))
        assertEquals(bytes.size - 48, b.getInt(52))
        assertEquals(0, bytes.size % 4)

        // Walk the band chunks back and count the peaks.
        var pos = 56
        var peaks = 0
        val bands = mutableListOf<Int>()
        while (pos < bytes.size) {
            bands += b.getInt(pos) - 0x60030040
            val len = b.getInt(pos + 4)
            var q = pos + 8
            while (q < pos + 8 + len) {
                if (bytes[q] == 0xff.toByte()) q += 5 else { q += 5; peaks++ }
            }
            pos += 8 + len + (4 - len % 4) % 4
        }
        assertEquals(bytes.size, pos)
        assertEquals(sig.peakCount, peaks)
        assertEquals(listOf(0, 1, 2, 3), bands)
    }

    @Test fun parsesAMatch() {
        val r = shazam.parse(
            """{"matches":[{"id":"1"}],"track":{"key":"5933917","title":"Blinding Lights","subtitle":"The Weeknd",
            "isrc":"USUG11904206","images":{"coverart":"https://x/400.jpg","coverarthq":"https://x/800.jpg"},
            "sections":[{"type":"SONG","metadata":[{"title":"Album","text":"After Hours"},
            {"title":"Label","text":"Republic"},{"title":"Released","text":"2019"}]},{"type":"LYRICS"}]}}""",
        ) as RecognitionResult.Match
        with(r.song) {
            assertEquals("Blinding Lights", title)
            assertEquals("The Weeknd", artist)
            assertEquals("After Hours", album)
            assertEquals("2019", releaseYear)
            assertEquals("https://x/800.jpg", artworkUrl)
            assertEquals("USUG11904206", isrc)
        }
    }

    @Test fun noTrackIsNothingFound() {
        val r = shazam.parse("""{"matches":[],"timestamp":1,"tagid":"X"}""")
        assertEquals(RecognitionResult.Failure(RecognitionError.NothingFound), r)
    }
}
