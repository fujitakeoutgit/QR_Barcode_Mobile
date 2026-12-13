package com.soundboard.mobile

import android.app.Application
import android.net.Uri
import android.util.Log
import com.soundboard.mobile.audio.AudioEngine
import com.soundboard.mobile.audio.PlayRequest
import com.soundboard.mobile.audio.Recorder
import com.soundboard.mobile.data.Backup
import com.soundboard.mobile.data.Library
import com.soundboard.mobile.data.Pad
import com.soundboard.mobile.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

class SoundboardApp : Application() {
    lateinit var container: Container
        private set

    override fun onCreate() {
        super.onCreate()
        container = Container(this)
    }
}

/** The app's long-lived objects. */
class Container(app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val settings = SettingsStore(app)
    val library = Library(app)
    val engine = AudioEngine(app)
    val recorder = Recorder()
    val backup = Backup(app, library)

    /** Audio files shared to the app from elsewhere, waiting to be imported. */
    val incoming = MutableStateFlow<List<Uri>>(emptyList())

    /** A snackbar message; [editPadId] adds an "Edit" action that opens that pad. */
    data class Message(val text: String, val editPadId: String? = null)

    private val _messages = MutableSharedFlow<Message>(extraBufferCapacity = 8)
    val messages: SharedFlow<Message> = _messages.asSharedFlow()

    /** "Importing 2 of 5…" while an import runs, else null. */
    val importStatus = MutableStateFlow<String?>(null)

    init {
        scope.launch {
            settings.state.collect {
                engine.masterVolume = it.masterVolume
                engine.duckOthers = it.duckOthers
            }
        }
    }

    fun message(text: String, editPadId: String? = null) {
        _messages.tryEmit(Message(text, editPadId))
    }

    /** Imports audio files as new pads on [boardId], in the background. */
    fun importSounds(uris: List<Uri>, boardId: String, favorite: Boolean = false) {
        if (uris.isEmpty()) return
        scope.launch {
            val added = ArrayList<Pad>()
            var failed = 0
            var truncated = false
            uris.forEachIndexed { i, uri ->
                importStatus.value = if (uris.size > 1) "Importing ${i + 1} of ${uris.size}…" else "Importing…"
                try {
                    val r = library.importFile(uri, boardId, favorite)
                    added += r.pad
                    truncated = truncated || r.truncated
                } catch (e: Exception) {
                    Log.w("Import", "Couldn't import $uri", e)
                    failed++
                }
            }
            importStatus.value = null
            val parts = ArrayList<String>()
            when (added.size) {
                0 -> {}
                1 -> parts += "Added \"${added[0].name}\""
                else -> parts += "Added ${added.size} sounds"
            }
            if (failed > 0) parts += if (failed == 1 && uris.size == 1) "Couldn't read that file" else "$failed couldn't be read"
            if (truncated) parts += "long files were cut to ${com.soundboard.mobile.audio.AudioDecoder.MAX_SECONDS / 60} minutes"
            message(parts.joinToString(" · "), editPadId = added.singleOrNull()?.id)
        }
    }

    /** Plays a pad with its own volume, speed, trim and loop settings. */
    fun play(pad: Pad) {
        val solo = settings.state.value.solo
        val cached = library.cachedSample(pad.sound)
        if (cached != null) {
            engine.play(request(pad, cached, solo))
            return
        }
        scope.launch(Dispatchers.IO) {
            try {
                engine.play(request(pad, library.loadSample(pad.sound), solo))
            } catch (e: Exception) {
                message("Couldn't play \"${pad.name}\": ${e.message ?: "the sound file is missing"}")
            }
        }
    }

    private fun request(pad: Pad, sample: com.soundboard.mobile.audio.Sample, solo: Boolean) = PlayRequest(
        key = pad.id,
        sample = sample,
        startMs = pad.trimStartMs,
        endMs = pad.trimEndMs,
        volume = pad.volume,
        speed = pad.speed,
        loop = pad.loop,
        mode = pad.mode,
        solo = solo,
    )
}
