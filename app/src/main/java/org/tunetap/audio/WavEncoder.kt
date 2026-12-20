package org.tunetap.audio

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Canonical 44-byte-header RIFF/WAVE, mono, 16-bit PCM — what both providers accept. */
object WavEncoder {

    fun encode(clip: AudioClip): ByteArray {
        val data = clip.samples.size * 2
        val buf = ByteBuffer.allocate(44 + data).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray()).putInt(36 + data).put("WAVE".toByteArray())
        buf.put("fmt ".toByteArray()).putInt(16)
            .putShort(1)                       // PCM
            .putShort(1)                       // mono
            .putInt(clip.sampleRate)
            .putInt(clip.sampleRate * 2)       // byte rate
            .putShort(2)                       // block align
            .putShort(16)                      // bits per sample
        buf.put("data".toByteArray()).putInt(data)
        for (s in clip.samples) buf.putShort(s)
        return buf.array()
    }

    fun write(clip: AudioClip, file: File): File = file.apply { writeBytes(encode(clip)) }
}
