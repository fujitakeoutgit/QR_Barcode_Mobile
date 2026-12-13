package com.soundboard.mobile.audio

import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Mono 16-bit PCM audio, the one format the engine plays. */
class Sample(val data: ShortArray, val sampleRate: Int) {
    val frames: Int get() = data.size
    val durationMs: Int get() = if (sampleRate == 0) 0 else (data.size * 1000L / sampleRate).toInt()

    fun frameAt(ms: Int): Int = (ms.toLong() * sampleRate / 1000).toInt().coerceIn(0, data.size)

    /** A copy of [startMs]..[endMs] (endMs <= 0 means "to the end"). */
    fun slice(startMs: Int, endMs: Int): Sample {
        val a = frameAt(startMs)
        val b = if (endMs <= 0) data.size else frameAt(endMs)
        return Sample(data.copyOfRange(a, maxOf(a, b)), sampleRate)
    }
}

/** Reads and writes RIFF/WAVE files. Any channel count is mixed down to mono. */
object Wav {
    private const val FORMAT_PCM = 1
    private const val FORMAT_FLOAT = 3
    private const val FORMAT_EXTENSIBLE = 0xFFFE

    fun read(file: File): Sample = file.inputStream().buffered().use { read(it) }

    fun read(input: InputStream): Sample {
        val din = DataInputStream(input)
        if (din.readTag() != "RIFF") throw IOException("Not a WAV file")
        din.readIntLE() // RIFF size
        if (din.readTag() != "WAVE") throw IOException("Not a WAV file")

        var format = -1
        var channels = 1
        var rate = 44100
        var bits = 16
        while (true) {
            val tag = try {
                din.readTag()
            } catch (e: EOFException) {
                throw IOException("WAV file has no audio data")
            }
            val size = din.readIntLE().toLong() and 0xFFFFFFFFL
            when (tag) {
                "fmt " -> {
                    val fmt = ByteArray(size.toInt())
                    din.readFully(fmt)
                    val bb = ByteBuffer.wrap(fmt).order(ByteOrder.LITTLE_ENDIAN)
                    format = bb.getShort(0).toInt() and 0xFFFF
                    channels = (bb.getShort(2).toInt() and 0xFFFF).coerceAtLeast(1)
                    rate = bb.getInt(4)
                    bits = bb.getShort(14).toInt() and 0xFFFF
                    if (format == FORMAT_EXTENSIBLE && fmt.size >= 26) {
                        format = bb.getShort(24).toInt() and 0xFFFF
                    }
                    if (size % 2 == 1L) din.skipFully(1)
                }
                "data" -> {
                    if (format == -1) throw IOException("WAV data before format")
                    // Some writers leave the size as 0 or 0xFFFFFFFF while streaming: read to the end then.
                    val bytes = if (size == 0L || size == 0xFFFFFFFFL) din.readBytes() else ByteArray(size.toInt()).also {
                        val n = din.readUpTo(it)
                        if (n < it.size) return decode(it.copyOf(n), format, channels, rate, bits)
                    }
                    return decode(bytes, format, channels, rate, bits)
                }
                else -> din.skipFully(size + (size and 1))
            }
        }
    }

    private fun decode(bytes: ByteArray, format: Int, channels: Int, rate: Int, bits: Int): Sample {
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val bytesPerSample = bits / 8
        if (bytesPerSample !in 1..4) throw IOException("Unsupported WAV bit depth: $bits")
        val frames = bytes.size / (bytesPerSample * channels)
        val out = ShortArray(frames)
        for (f in 0 until frames) {
            var acc = 0f
            for (c in 0 until channels) {
                val p = (f * channels + c) * bytesPerSample
                acc += when {
                    format == FORMAT_FLOAT && bits == 32 -> bb.getFloat(p)
                    format == FORMAT_FLOAT && bits == 64 -> throw IOException("64-bit WAV not supported")
                    bits == 8 -> ((bytes[p].toInt() and 0xFF) - 128) / 128f
                    bits == 16 -> bb.getShort(p) / 32768f
                    bits == 24 -> ((bytes[p].toInt() and 0xFF) or ((bytes[p + 1].toInt() and 0xFF) shl 8) or
                        (bytes[p + 2].toInt() shl 16)) / 8388608f
                    else -> bb.getInt(p) / 2147483648f
                }
            }
            out[f] = toShort(acc / channels)
        }
        return Sample(out, rate)
    }

    fun write(file: File, sample: Sample) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        FileOutputStream(tmp).use { fos ->
            BufferedOutputStream(fos).let { write(it, sample); it.flush() }
            fos.fd.sync()
        }
        if (!tmp.renameTo(file)) {
            tmp.delete()
            throw IOException("Couldn't save ${file.name}")
        }
    }

    fun write(out: OutputStream, sample: Sample) {
        val dataBytes = sample.data.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + dataBytes); put("WAVE".toByteArray())
            put("fmt ".toByteArray()); putInt(16); putShort(FORMAT_PCM.toShort()); putShort(1)
            putInt(sample.sampleRate); putInt(sample.sampleRate * 2); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(dataBytes)
        }
        out.write(header.array())
        val chunk = ByteBuffer.allocate(8192).order(ByteOrder.LITTLE_ENDIAN)
        for (s in sample.data) {
            if (!chunk.hasRemaining()) {
                out.write(chunk.array(), 0, chunk.position()); chunk.clear()
            }
            chunk.putShort(s)
        }
        out.write(chunk.array(), 0, chunk.position())
    }

    fun toShort(v: Float): Short = (v.coerceIn(-1f, 1f) * 32767f).toInt().toShort()

    private fun DataInputStream.readTag(): String {
        val b = ByteArray(4)
        readFully(b)
        return String(b, Charsets.US_ASCII)
    }

    private fun DataInputStream.readIntLE(): Int {
        val b = ByteArray(4)
        readFully(b)
        return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).int
    }

    private fun InputStream.skipFully(n: Long) {
        var left = n
        while (left > 0) {
            val skipped = skip(left)
            if (skipped <= 0) {
                if (read() < 0) return
                left--
            } else left -= skipped
        }
    }

    private fun InputStream.readUpTo(buf: ByteArray): Int {
        var off = 0
        while (off < buf.size) {
            val n = read(buf, off, buf.size - off)
            if (n < 0) break
            off += n
        }
        return off
    }
}
