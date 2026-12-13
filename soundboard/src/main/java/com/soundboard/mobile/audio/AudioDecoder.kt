package com.soundboard.mobile.audio

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.IOException
import java.nio.ByteOrder

/**
 * Decodes any audio file Android can read (MP3, AAC/M4A, OGG, Opus, FLAC, WAV, AMR, 3GP…, or
 * the audio track of a video) into mono 16-bit PCM.
 */
object AudioDecoder {
    /** Longer imports are cut off here, so one file can't fill the phone's memory. */
    const val MAX_SECONDS = 10 * 60

    class Result(val sample: Sample, val truncated: Boolean)

    fun decode(context: Context, uri: Uri, onProgress: (Float) -> Unit = {}): Result =
        decode(onProgress) { it.setDataSource(context, uri, null) }

    /** A sound packed (uncompressed) in the app's assets. */
    fun decode(asset: AssetFileDescriptor): Result =
        decode({}) { it.setDataSource(asset.fileDescriptor, asset.startOffset, asset.length) }

    /** Length of an asset sound, from its header (no decoding). */
    fun durationMs(asset: AssetFileDescriptor): Int {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(asset.fileDescriptor, asset.startOffset, asset.length)
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true && f.containsKey(MediaFormat.KEY_DURATION)) {
                    return (f.getLong(MediaFormat.KEY_DURATION) / 1000).toInt()
                }
            }
            return 0
        } finally {
            extractor.release()
        }
    }

    private fun decode(onProgress: (Float) -> Unit, source: (MediaExtractor) -> Unit): Result {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            source(extractor)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: throw IOException("No audio in this file")
            extractor.selectTrack(track)
            val inFormat = extractor.getTrackFormat(track)
            val mime = inFormat.getString(MediaFormat.KEY_MIME)!!
            val durationUs = if (inFormat.containsKey(MediaFormat.KEY_DURATION)) inFormat.getLong(MediaFormat.KEY_DURATION) else 0L

            var rate = inFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = inFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            var encoding = AudioFormat.ENCODING_PCM_16BIT

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(inFormat, null, null, 0)
            codec.start()

            val out = ShortBuilder(((durationUs / 1_000_000.0) * rate).toInt().coerceIn(1024, rate * MAX_SECONDS))
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var truncated = false
            var lastProgress = -1f
            while (true) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx)!!
                        val size = extractor.readSampleData(buf, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val f = codec.outputFormat
                    rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                    if (f.containsKey(MediaFormat.KEY_PCM_ENCODING)) encoding = f.getInteger(MediaFormat.KEY_PCM_ENCODING)
                } else if (outIdx >= 0) {
                    if (info.size > 0) {
                        val buf = codec.getOutputBuffer(outIdx)!!
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        val ordered = buf.slice().order(ByteOrder.nativeOrder())
                        if (encoding == AudioFormat.ENCODING_PCM_FLOAT) {
                            val fb = ordered.asFloatBuffer()
                            val frames = fb.remaining() / channels
                            for (i in 0 until frames) {
                                var acc = 0f
                                for (c in 0 until channels) acc += fb.get(i * channels + c)
                                out.add(Wav.toShort(acc / channels))
                            }
                        } else {
                            val sb = ordered.asShortBuffer()
                            val frames = sb.remaining() / channels
                            for (i in 0 until frames) {
                                var acc = 0
                                for (c in 0 until channels) acc += sb.get(i * channels + c)
                                out.add((acc / channels).toShort())
                            }
                        }
                        if (durationUs > 0) {
                            val p = (info.presentationTimeUs.toFloat() / durationUs).coerceIn(0f, 1f)
                            if (p - lastProgress >= 0.02f) {
                                lastProgress = p
                                onProgress(p)
                            }
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if (out.size >= rate * MAX_SECONDS) {
                        truncated = true
                        break
                    }
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
            val data = out.toArray().let { if (it.size > rate * MAX_SECONDS) it.copyOf(rate * MAX_SECONDS) else it }
            if (data.isEmpty()) throw IOException("The file has no audio samples")
            return Result(Sample(data, rate), truncated)
        } finally {
            try {
                codec?.stop()
            } catch (_: Exception) {
            }
            codec?.release()
            extractor.release()
        }
    }
}

/** A growable ShortArray. */
class ShortBuilder(initial: Int = 4096) {
    private var buf = ShortArray(initial.coerceAtLeast(16))
    var size = 0
        private set

    fun add(v: Short) {
        if (size == buf.size) buf = buf.copyOf(buf.size * 2)
        buf[size++] = v
    }

    fun addAll(src: ShortArray, count: Int) {
        while (size + count > buf.size) buf = buf.copyOf(buf.size * 2)
        System.arraycopy(src, 0, buf, size, count)
        size += count
    }

    fun toArray(): ShortArray = buf.copyOf(size)
}
