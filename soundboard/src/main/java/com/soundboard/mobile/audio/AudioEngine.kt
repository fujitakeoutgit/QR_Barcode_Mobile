package com.soundboard.mobile.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** How a pad reacts when it's tapped while it's still playing. */
enum class PlayMode { OVERLAP, RESTART, TOGGLE }

/** What one tap asks the engine to play. */
data class PlayRequest(
    val key: String,
    val sample: Sample,
    val startMs: Int = 0,
    val endMs: Int = 0,
    val volume: Float = 1f,
    val speed: Float = 1f,
    val loop: Boolean = false,
    val mode: PlayMode = PlayMode.OVERLAP,
    /** Fade out every other sound first. */
    val solo: Boolean = false,
)

/**
 * A small software mixer: any number of sounds play at once through one low-latency
 * [AudioTrack]. Every voice can be trimmed, looped, sped up / slowed down (which also
 * shifts its pitch, like a tape) and faded out without clicks.
 *
 * The mixer runs on its own thread. The UI sends it commands through a lock-free queue, and
 * it publishes which sounds are playing (and how far along they are) in [playing].
 */
class AudioEngine(context: Context) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())

    val outputRate: Int = audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull() ?: 48000
    private val burst: Int = audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)?.toIntOrNull()
        ?.takeIf { it in 64..2048 } ?: 256

    private val _playing = MutableStateFlow<Map<String, Float>>(emptyMap())

    /** Key of every sound that is playing → progress through its trimmed region (0..1). */
    val playing: StateFlow<Map<String, Float>> = _playing.asStateFlow()

    @Volatile
    var masterVolume: Float = 1f

    /** Ask other apps (music, podcasts) to lower their volume while a sound plays. */
    @Volatile
    var duckOthers: Boolean = true

    private sealed interface Command {
        class Play(val req: PlayRequest) : Command
        class Stop(val key: String) : Command
        object StopAll : Command
    }

    private val commands = ConcurrentLinkedQueue<Command>()
    private val lock = Object()
    private var thread: Thread? = null

    // ----------------------------------------------------------------- public API

    fun play(req: PlayRequest) = send(Command.Play(req))

    fun stop(key: String) = send(Command.Stop(key))

    fun stopAll() = send(Command.StopAll)

    private fun send(cmd: Command) {
        commands.add(cmd)
        synchronized(lock) {
            if (thread == null) {
                thread = Thread(::mixerLoop, "soundboard-mixer").also { it.start() }
            }
            lock.notifyAll()
        }
    }

    // ----------------------------------------------------------------- voices

    private class Voice(val req: PlayRequest, outputRate: Int) {
        val data = req.sample.data
        val start = req.sample.frameAt(req.startMs).coerceAtMost(data.size)
        val end = (if (req.endMs <= 0) data.size else req.sample.frameAt(req.endMs)).coerceIn(start, data.size)
        val step = req.sample.sampleRate.toDouble() / outputRate * req.speed.coerceIn(0.25f, 4f)
        var pos = start.toDouble()
        var gain = req.volume
        val fadeInFrames = (outputRate * 0.003).toInt()
        var age = 0

        /** Frames left in the fade-out, or -1 when not fading. */
        var fadeLeft = -1
        var fadeTotal = 1
        var done = start >= end

        fun fadeOut(frames: Int) {
            if (fadeLeft < 0 || frames < fadeLeft) {
                fadeLeft = frames
                fadeTotal = max(1, frames)
            }
        }

        val progress: Float get() = if (end <= start) 1f else ((pos - start) / (end - start)).toFloat().coerceIn(0f, 1f)

        /** Adds this voice into [mix] (interleaved stereo). */
        fun render(mix: FloatArray, frames: Int) {
            var i = 0
            while (i < frames) {
                if (pos >= end) {
                    if (req.loop && end > start) {
                        pos = start + (pos - end) % (end - start)
                    } else {
                        done = true
                        return
                    }
                }
                val idx = pos.toInt()
                val frac = (pos - idx).toFloat()
                val s0 = data[idx].toFloat()
                val s1 = when {
                    idx + 1 < end -> data[idx + 1].toFloat()
                    req.loop -> data[start].toFloat()
                    else -> 0f
                }
                var v = (s0 + (s1 - s0) * frac) * (gain / 32768f)
                if (age < fadeInFrames) v *= age.toFloat() / fadeInFrames
                if (fadeLeft >= 0) {
                    if (fadeLeft == 0) {
                        done = true
                        return
                    }
                    v *= fadeLeft.toFloat() / fadeTotal
                    fadeLeft--
                }
                mix[2 * i] += v
                mix[2 * i + 1] += v
                pos += step
                age++
                i++
            }
        }
    }

    // ----------------------------------------------------------------- mixer thread

    private fun buildTrack(): AudioTrack {
        val minBytes = AudioTrack.getMinBufferSize(outputRate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        val bytes = max(minBytes, burst * 4 * 4)
        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(outputRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .setBufferSizeInBytes(bytes)
            .build()
    }

    private fun mixerLoop() {
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        } catch (e: SecurityException) {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
        }
        val frames = burst
        val mix = FloatArray(frames * 2)
        val out = ShortArray(frames * 2)
        val voices = ArrayList<Voice>()
        val fadeFrames = (outputRate * 0.03).toInt() // 30 ms: short enough to feel instant, long enough not to click
        val idleLimit = outputRate * 2 / frames // pause the track after ~2 s of silence
        var idle = 0
        var limiterGain = 1f
        var publishCounter = 0
        val publishEvery = max(1, outputRate / 30 / frames)
        var active = false
        var track = buildTrack()
        track.play()

        while (true) {
            // 1. Commands from the UI.
            while (true) {
                when (val cmd = commands.poll() ?: break) {
                    is Command.Play -> {
                        val req = cmd.req
                        val mine = voices.filter { it.req.key == req.key && it.fadeLeft < 0 }
                        if (req.solo) voices.filter { it.req.key != req.key }.forEach { it.fadeOut(fadeFrames) }
                        val stopOnly = mine.isNotEmpty() && (req.mode == PlayMode.TOGGLE || req.loop)
                        if (req.mode == PlayMode.RESTART || stopOnly) mine.forEach { it.fadeOut(fadeFrames / 3) }
                        if (!stopOnly) {
                            // Too many copies of one sound turn to mush; drop the oldest ones.
                            if (mine.size >= MAX_PER_KEY) mine.take(mine.size - MAX_PER_KEY + 1).forEach { it.fadeOut(fadeFrames) }
                            if (voices.size >= MAX_VOICES) voices.first().done = true
                            voices.add(Voice(req, outputRate))
                        }
                    }
                    is Command.Stop -> voices.filter { it.req.key == cmd.key }.forEach { it.fadeOut(fadeFrames) }
                    Command.StopAll -> voices.forEach { it.fadeOut(fadeFrames) }
                }
            }
            voices.removeAll { it.done }

            // 2. Go to sleep when nothing has played for a while.
            if (voices.isEmpty()) {
                if (active) {
                    active = false
                    _playing.value = emptyMap()
                    mainHandler.post { onActiveChanged(false) }
                }
                if (++idle > idleLimit) {
                    try {
                        track.pause()
                        track.flush()
                    } catch (e: IllegalStateException) {
                        Log.w(TAG, "pause failed", e)
                    }
                    synchronized(lock) {
                        while (commands.isEmpty()) lock.wait()
                    }
                    idle = 0
                    if (track.state != AudioTrack.STATE_INITIALIZED) {
                        track.release()
                        track = buildTrack()
                    }
                    track.play()
                    continue
                }
            } else {
                idle = 0
                if (!active) {
                    active = true
                    mainHandler.post { onActiveChanged(true) }
                }
            }

            // 3. Mix.
            mix.fill(0f)
            for (v in voices) v.render(mix, frames)

            // A gentle limiter so stacking many sounds doesn't clip harshly.
            val master = masterVolume
            var peak = 0f
            for (x in mix) peak = max(peak, abs(x))
            peak *= master
            val target = if (peak > LIMIT) LIMIT / peak else 1f
            val startGain = limiterGain
            val endGain = if (target < limiterGain) target else min(target, limiterGain + 0.02f)
            for (i in 0 until frames) {
                val g = master * (startGain + (endGain - startGain) * i / frames)
                out[2 * i] = Wav.toShort(mix[2 * i] * g)
                out[2 * i + 1] = Wav.toShort(mix[2 * i + 1] * g)
            }
            limiterGain = endGain

            val written = track.write(out, 0, out.size)
            if (written < 0) {
                Log.w(TAG, "AudioTrack write error $written; rebuilding")
                track.release()
                track = buildTrack()
                track.play()
            }

            // 4. Tell the UI what's playing, ~30 times a second.
            if (++publishCounter >= publishEvery) {
                publishCounter = 0
                val map = HashMap<String, Float>(voices.size)
                for (v in voices) if (!v.done && v.fadeLeft < 0) map[v.req.key] = v.progress
                if (map != _playing.value) _playing.value = map
            }
        }
    }

    // ----------------------------------------------------------------- audio focus & headphones

    private val focusRequest: AudioFocusRequest by lazy {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setOnAudioFocusChangeListener { change ->
                if (change == AudioManager.AUDIOFOCUS_LOSS) stopAll()
            }
            .build()
    }
    private var hasFocus = false

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // Headphones unplugged: don't suddenly blast sounds out of the speaker.
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) stopAll()
        }
    }
    private var noisyRegistered = false

    private fun onActiveChanged(active: Boolean) {
        if (active) {
            if (duckOthers && !hasFocus) {
                hasFocus = audioManager.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            }
            if (!noisyRegistered) {
                ContextCompat.registerReceiver(
                    appContext, noisyReceiver,
                    IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED,
                )
                noisyRegistered = true
            }
        } else {
            if (hasFocus) {
                audioManager.abandonAudioFocusRequest(focusRequest)
                hasFocus = false
            }
            if (noisyRegistered) {
                appContext.unregisterReceiver(noisyReceiver)
                noisyRegistered = false
            }
        }
    }

    companion object {
        private const val TAG = "AudioEngine"
        private const val MAX_VOICES = 48
        private const val MAX_PER_KEY = 8
        private const val LIMIT = 0.95f
    }
}
