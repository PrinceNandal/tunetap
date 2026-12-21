package org.tunetap.audio

import org.junit.Assert.assertEquals
import org.junit.Test

class TimedAssemblerTest {
    @Test fun blocksLandWhereTheyWereHeard() {
        val a = TimedAssembler(blockSize = 100, totalSamples = 1_000)
        val loud = ByteArray(100) { 255.toByte() } // +127 → near full scale
        a.place(loud, endAt = 300)
        a.place(loud, endAt = 500)
        assertEquals(2, a.blocks)
        assertEquals(0.2f, a.coverage(1_000), 0.001f)
        val clip = a.clip(1_000, 16_000).samples
        assertEquals(0, clip[100].toInt())          // before the first block: silent
        assertEquals(127 shl 8, clip[250].toInt())  // middle of a block: full value
        assertEquals(0, clip[350].toInt())          // the gap between blocks
        assert(clip[200] in 0 until (127 shl 8))    // block edges are tapered
    }

    @Test fun blocksPastTheEndAreClipped() {
        val a = TimedAssembler(blockSize = 100, totalSamples = 150)
        a.place(ByteArray(100) { 200.toByte() }, endAt = 220)
        assertEquals(30f / 150f, a.coverage(150), 0.001f)
    }
}
