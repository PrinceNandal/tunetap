package org.tunetap.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

class StitcherTest {
    private val window = 1024

    /** A fake output mix: a long random signal read through a moving 1024-sample window. */
    private val source = ByteArray(48_000) { Random(7).nextInt(256).toByte() }.also { r ->
        val rnd = Random(7); for (i in r.indices) r[i] = rnd.nextInt(256).toByte()
    }

    private fun windowEndingAt(end: Int) = source.copyOfRange(end - window, end)

    @Test fun overlappingReadsRebuildTheStream() {
        val total = 20_000
        val s = Stitcher(window, total)
        var end = window
        val rnd = Random(1)
        while (!s.full) {
            // Irregular read timing: 100–900 new samples per read, with a guess that's off by up to 60.
            s.add(windowEndingAt(end), expectedNew = 0, at = 0)
            val step = 100 + rnd.nextInt(800)
            end += step
            s.add(windowEndingAt(end), expectedNew = step + rnd.nextInt(121) - 60, at = 0)
        }
        assertEquals(0, s.gaps)
        assertArrayEquals(source.copyOfRange(0, total), s.clipBytes())
    }

    @Test fun readsThatDontOverlapCountAsGaps() {
        val s = Stitcher(window, 10_000)
        s.add(windowEndingAt(window), expectedNew = 0, at = 0)
        s.add(windowEndingAt(window * 3), expectedNew = window * 2, at = 0)
        assertEquals(1, s.gaps)
    }

    @Test fun silenceFollowsTheClock() {
        val flat = ByteArray(window) { 128.toByte() }
        val s = Stitcher(window, 10_000)
        s.add(flat, 0, 0)
        s.add(flat, expectedNew = 300, at = 0)
        assertEquals(window + 300, s.size)
    }
}
