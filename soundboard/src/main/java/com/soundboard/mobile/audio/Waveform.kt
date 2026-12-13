package com.soundboard.mobile.audio

import kotlin.math.abs
import kotlin.math.max

object Waveform {
    /** Peak level (0..1) of each of [buckets] equal slices of the sample. */
    fun peaks(sample: Sample, buckets: Int): FloatArray {
        val out = FloatArray(buckets)
        val n = sample.data.size
        if (n == 0 || buckets <= 0) return out
        for (b in 0 until buckets) {
            val from = (b.toLong() * n / buckets).toInt()
            val to = max(from + 1, ((b + 1).toLong() * n / buckets).toInt()).coerceAtMost(n)
            var peak = 0
            // Long buckets: look at every 4th sample; still exact enough for drawing.
            val stride = if (to - from > 4000) 4 else 1
            var i = from
            while (i < to) {
                val a = abs(sample.data[i].toInt())
                if (a > peak) peak = a
                i += stride
            }
            out[b] = peak / 32768f
        }
        val loudest = out.maxOrNull() ?: 0f
        // Scale quiet recordings up so their shape is visible.
        if (loudest in 0.0001f..0.5f) for (i in out.indices) out[i] = out[i] / loudest * 0.5f
        return out
    }

    /**
     * Where the sound really starts and ends: trims leading and trailing quiet parts
     * (below ~-40 dB of the loudest point), keeping a little padding. Returns ms.
     */
    fun detectSilence(sample: Sample): Pair<Int, Int> {
        val d = sample.data
        if (d.isEmpty()) return 0 to 0
        var loudest = 0
        for (s in d) loudest = max(loudest, abs(s.toInt()))
        val threshold = max(loudest / 100, 40)
        val window = sample.sampleRate / 100 // 10 ms
        fun loudAt(i: Int): Boolean {
            val end = minOf(d.size, i + window)
            for (j in i until end) if (abs(d[j].toInt()) >= threshold) return true
            return false
        }
        var first = 0
        while (first < d.size && !loudAt(first)) first += window
        var last = d.size - window
        while (last > first && !loudAt(last.coerceAtLeast(0))) last -= window
        val pad = sample.sampleRate / 20 // 50 ms
        val startFrame = (first - pad).coerceAtLeast(0)
        val endFrame = (last + window + pad).coerceAtMost(d.size)
        if (endFrame <= startFrame) return 0 to sample.durationMs
        return (startFrame * 1000L / sample.sampleRate).toInt() to (endFrame * 1000L / sample.sampleRate).toInt()
    }
}
