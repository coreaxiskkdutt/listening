package com.kitsumed.shizucallrecorder.core

import java.io.ByteArrayOutputStream

/** Minimal RIFF/WAVE header shared by the shell and microphone recorders. */
object WavWriter {

    fun header(dataBytes: Int, sampleRate: Int, channels: Int, bitsPerSample: Int): ByteArray {
        val out = ByteArrayOutputStream(44)
        out.write("RIFF".toByteArray())
        out.write(le32(36 + dataBytes))
        out.write("WAVE".toByteArray())
        out.write("fmt ".toByteArray())
        out.write(le32(16))          // PCM chunk size
        out.write(le16(1))           // PCM format
        out.write(le16(channels))
        out.write(le32(sampleRate))
        out.write(le32(sampleRate * channels * bitsPerSample / 8))
        out.write(le16(channels * bitsPerSample / 8))
        out.write(le16(bitsPerSample))
        out.write("data".toByteArray())
        out.write(le32(dataBytes))
        return out.toByteArray()
    }

    private fun le16(value: Int) = byteArrayOf(value.toByte(), (value shr 8).toByte())

    private fun le32(value: Int) = byteArrayOf(
        value.toByte(),
        (value shr 8).toByte(),
        (value shr 16).toByte(),
        (value shr 24).toByte()
    )
}
