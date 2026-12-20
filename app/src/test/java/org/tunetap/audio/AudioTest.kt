package org.tunetap.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AudioTest {

    @Test fun wavHeaderIsCanonicalMono16Bit() {
        val clip = AudioClip(ShortArray(16_000) { (it % 100).toShort() }, 16_000)
        val bytes = WavEncoder.encode(clip)
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals("RIFF", String(bytes, 0, 4))
        assertEquals(36 + 32_000, b.getInt(4))
        assertEquals("WAVE", String(bytes, 8, 4))
        assertEquals(1.toShort(), b.getShort(20))      // PCM
        assertEquals(1.toShort(), b.getShort(22))      // mono
        assertEquals(16_000, b.getInt(24))
        assertEquals(32_000, b.getInt(28))
        assertEquals(16.toShort(), b.getShort(34))
        assertEquals("data", String(bytes, 36, 4))
        assertEquals(32_000, b.getInt(40))
        assertEquals(44 + 32_000, bytes.size)
    }

    @Test fun stereo48kDownmixesTo16kMono() {
        // One second of stereo: left = 1000, right = 3000 → mono 2000.
        val frames = 48_000
        val pcm = ShortArray(frames * 2) { if (it % 2 == 0) 1000 else 3000 }
        val mono = Signal.toMono(pcm, pcm.size, 2, 48_000, 16_000)
        assertEquals(16_000, mono.size)
        assertTrue(mono.all { it.toInt() == 2000 })
    }

    @Test fun silenceIsBelowThreshold() {
        assertTrue(AudioClip(ShortArray(1600), 16_000).loudnessDb() < Signal.SILENCE_DB)
        val loud = AudioClip(ShortArray(1600) { if (it % 2 == 0) 8000 else -8000 }, 16_000)
        assertTrue(loud.loudnessDb() > Signal.SILENCE_DB)
    }
}
