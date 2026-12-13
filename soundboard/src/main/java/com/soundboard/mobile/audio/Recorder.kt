package com.soundboard.mobile.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.max

/**
 * Records the microphone to mono 16-bit PCM in memory. While recording it publishes the
 * elapsed time and a rolling list of loudness peaks for a live waveform.
 */
class Recorder {
    data class Live(
        val recording: Boolean = false,
        val elapsedMs: Long = 0,
        /** One peak (0..1) per [PEAK_MS] of audio, newest last. */
        val peaks: List<Float> = emptyList(),
        val level: Float = 0f,
    )

    private val _live = MutableStateFlow(Live())
    val live: StateFlow<Live> = _live.asStateFlow()

    @Volatile
    private var running = false
    private var thread: Thread? = null
    private var result: Sample? = null
    private var error: Exception? = null

    val rate = 44100

    /** Needs the RECORD_AUDIO permission; the caller checks it. */
    @SuppressLint("MissingPermission")
    fun start() {
        if (running) return
        val minBytes = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val record = AudioRecord(
            MediaRecorder.AudioSource.MIC, rate,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
            max(minBytes, rate / 5 * 2)
        )
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            throw IllegalStateException("The microphone is not available")
        }
        startWith(record)
    }

    /**
     * Records from an already-built [record] (mono 16-bit at [rate]), e.g. one capturing other
     * apps' audio. [onFinished] runs on the recording thread once it has stopped and released it.
     */
    fun startWith(record: AudioRecord, onFinished: () -> Unit = {}) {
        if (running) {
            record.release()
            onFinished()
            return
        }
        result = null
        error = null
        running = true
        _live.value = Live(recording = true)
        thread = Thread({
            try {
                loop(record)
            } finally {
                onFinished()
            }
        }, "soundboard-recorder").also { it.start() }
    }

    /** Asks the recording to end without waiting; the UI sees `recording` turn false and collects it. */
    fun requestStop() {
        running = false
    }

    private fun loop(record: AudioRecord) {
        val out = ShortBuilder(rate * 10)
        val chunk = ShortArray(rate / 50) // 20 ms
        val peaks = ArrayList<Float>()
        val peakFrames = rate * PEAK_MS / 1000
        var peakAcc = 0
        var peakCount = 0
        val maxFrames = rate * MAX_SECONDS
        try {
            record.startRecording()
            while (running && out.size < maxFrames) {
                val n = record.read(chunk, 0, chunk.size)
                if (n < 0) throw IllegalStateException("Recording failed ($n)")
                if (n == 0) continue
                out.addAll(chunk, n)
                var level = 0
                for (i in 0 until n) {
                    val a = abs(chunk[i].toInt())
                    if (a > level) level = a
                    if (a > peakAcc) peakAcc = a
                    if (++peakCount >= peakFrames) {
                        peaks.add(peakAcc / 32768f)
                        peakAcc = 0
                        peakCount = 0
                    }
                }
                _live.value = Live(
                    recording = true,
                    elapsedMs = out.size * 1000L / rate,
                    peaks = peaks.takeLast(MAX_LIVE_PEAKS),
                    level = level / 32768f,
                )
            }
        } catch (e: Exception) {
            error = e
        } finally {
            try {
                record.stop()
            } catch (_: Exception) {
            }
            record.release()
            result = Sample(out.toArray(), rate)
            running = false
            _live.value = _live.value.copy(recording = false, level = 0f)
        }
    }

    /** Stops recording and returns what was captured (blocks briefly for the last chunk). */
    fun stop(): Sample {
        running = false
        thread?.join(2000)
        thread = null
        error?.let { throw it }
        return result ?: Sample(ShortArray(0), rate)
    }

    fun cancel() {
        running = false
        thread?.join(2000)
        thread = null
        result = null
        _live.value = Live()
    }

    companion object {
        const val PEAK_MS = 40
        const val MAX_SECONDS = 10 * 60
        const val MAX_LIVE_PEAKS = 400
    }
}
