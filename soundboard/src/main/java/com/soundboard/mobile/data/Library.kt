package com.soundboard.mobile.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import android.util.LruCache
import androidx.core.content.FileProvider
import com.soundboard.mobile.audio.AudioDecoder
import com.soundboard.mobile.audio.Sample
import com.soundboard.mobile.audio.Wav
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException

/**
 * The boards and pads, saved as JSON in the app's private storage, plus the sound files
 * themselves (recordings and imports are stored as WAV next to it, in `sounds/`).
 */
class Library(context: Context) {
    private val appContext = context.applicationContext
    private val file = File(appContext.filesDir, "library.json")
    val soundsDir = File(appContext.filesDir, "sounds").apply { mkdirs() }
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val saveLock = Mutex()

    private val _state = MutableStateFlow(LibraryState())
    val state: StateFlow<LibraryState> = _state.asStateFlow()

    /** Decoded sounds, by sound ref, bounded by memory (16-bit mono: 2 bytes per frame). */
    private val cache = object : LruCache<String, Sample>(
        (Runtime.getRuntime().maxMemory() / 4).coerceAtMost(96L * 1024 * 1024).toInt()
    ) {
        override fun sizeOf(key: String, value: Sample) = value.data.size * 2 + 64
    }

    /** Built-in sound files that exist in this version of the app. */
    private val assetSounds: Set<String> by lazy {
        listOf("sounds", "kenney").flatMap { dir ->
            appContext.assets.list(dir).orEmpty().map { "asset:$dir/$it" }
        }.toSet()
    }

    init {
        _state.value = load()?.let(::upgrade) ?: seed()
    }

    /**
     * After an app update: drops pads whose built-in sound was removed from the app, and adds
     * built-in sounds that are new since this library was last upgraded (once only).
     */
    private fun upgrade(loaded: LibraryState): LibraryState {
        var s = loaded
        val pads = s.pads.filter { !it.sound.startsWith("asset:") || it.sound in assetSounds }
        if (pads.size != s.pads.size) s = s.copy(pads = pads)
        if (s.builtinsVersion < DefaultSounds.VERSION) {
            val from = s.builtinsVersion
            // The app opens on Favorites: if there are none yet, start with the suggested ones.
            val noFavorites = s.pads.none { it.favorite }
            val favoriteRefs = DefaultSounds.all.filter { it.favorite }.map { it.ref }.toSet()
            val boards = s.boards.toMutableList()
            val newPads = s.pads.map { if (noFavorites && it.sound in favoriteRefs) it.copy(favorite = true) else it }.toMutableList()
            val have = newPads.map { it.sound }.toSet()
            for (b in DefaultSounds.boards) {
                val added = b.sounds.filter { it.since > from && it.ref !in have }
                if (added.isEmpty()) continue
                val board = boards.firstOrNull { it.name == b.name } ?: Board(newId(), b.name, b.emoji).also { boards += it }
                added.forEach { newPads += builtInPad(it, board.id, favorite = noFavorites && it.favorite) }
            }
            val withFavorites = newPads
            s = s.copy(boards = boards, pads = withFavorites, builtinsVersion = DefaultSounds.VERSION)
        }
        if (s != loaded) persist(s)
        return s
    }

    private fun load(): LibraryState? = try {
        if (file.exists()) LibraryJson.fromJson(JSONObject(file.readText())) else null
    } catch (e: Exception) {
        Log.e(TAG, "Couldn't read the library; starting over", e)
        runCatching { file.copyTo(File(file.parentFile, "library.broken.json"), overwrite = true) }
        null
    }

    private fun seed(): LibraryState {
        val boards = ArrayList<Board>()
        val pads = ArrayList<Pad>()
        for (b in DefaultSounds.boards) {
            val board = Board(newId(), b.name, b.emoji)
            boards += board
            b.sounds.forEach { pads += builtInPad(it, board.id) }
        }
        return LibraryState(boards, pads, DefaultSounds.VERSION).also { persist(it) }
    }

    private fun builtInPad(def: DefaultSounds.Def, boardId: String, favorite: Boolean = def.favorite): Pad = Pad(
        id = newId(), boardId = boardId, name = def.name, emoji = def.emoji, color = def.color,
        sound = def.ref, durationMs = assetDurationMs(def.path), loop = def.loop, favorite = favorite,
    )

    private fun assetDurationMs(path: String): Int = try {
        if (path.endsWith(".wav")) {
            // Synthesized built-ins are 16-bit mono 22050 Hz with a 44-byte header, stored uncompressed.
            appContext.assets.openFd(path).use { ((it.length - 44) * 1000 / (22050 * 2)).toInt() }
        } else {
            appContext.assets.openFd(path).use { AudioDecoder.durationMs(it) }
        }
    } catch (e: Exception) {
        0
    }

    // ----------------------------------------------------------------- saving

    private fun update(transform: (LibraryState) -> LibraryState) {
        _state.update(transform)
        val snapshot = _state.value
        io.launch { saveLock.withLock { persist(snapshot) } }
    }

    private fun persist(state: LibraryState) {
        try {
            val tmp = File(file.parentFile, "library.json.tmp")
            tmp.writeText(LibraryJson.toJson(state).toString())
            if (!tmp.renameTo(file)) Log.e(TAG, "Couldn't replace library.json")
        } catch (e: IOException) {
            Log.e(TAG, "Couldn't save the library", e)
        }
    }

    // ----------------------------------------------------------------- pads

    fun addPad(pad: Pad, afterId: String? = null) = update { s ->
        val list = s.pads.toMutableList()
        val at = afterId?.let { id -> list.indexOfFirst { it.id == id } }?.takeIf { it >= 0 }
        if (at != null) list.add(at + 1, pad) else list.add(pad)
        s.copy(pads = list)
    }

    fun updatePad(pad: Pad) = update { s -> s.copy(pads = s.pads.map { if (it.id == pad.id) pad else it }) }

    fun deletePad(id: String) {
        val pad = _state.value.pad(id) ?: return
        update { s -> s.copy(pads = s.pads.filterNot { it.id == id }) }
        releaseSound(pad.sound)
    }

    fun duplicatePad(id: String): Pad? {
        val pad = _state.value.pad(id) ?: return null
        val copy = pad.copy(id = newId(), name = "${pad.name} 2", favorite = false)
        addPad(copy, afterId = id)
        return copy
    }

    fun toggleFavorite(id: String) = update { s ->
        s.copy(pads = s.pads.map { if (it.id == id) it.copy(favorite = !it.favorite) else it })
    }

    fun movePadToBoard(id: String, boardId: String) = update { s ->
        val pad = s.pad(id) ?: return@update s
        // Goes to the end of its new board.
        s.copy(pads = s.pads.filterNot { it.id == id } + pad.copy(boardId = boardId))
    }

    /** Drag-and-drop: put [fromId] where [toId] is now. */
    fun movePad(fromId: String, toId: String) = update { s ->
        val list = s.pads.toMutableList()
        val from = list.indexOfFirst { it.id == fromId }
        val to = list.indexOfFirst { it.id == toId }
        if (from < 0 || to < 0 || from == to) return@update s
        list.add(to, list.removeAt(from))
        s.copy(pads = list)
    }

    // ----------------------------------------------------------------- boards

    fun addBoard(name: String, emoji: String): Board {
        val board = Board(newId(), name.ifBlank { "New board" }, emoji.ifBlank { "🎵" })
        update { s -> s.copy(boards = s.boards + board) }
        return board
    }

    fun updateBoard(board: Board) = update { s -> s.copy(boards = s.boards.map { if (it.id == board.id) board else it }) }

    fun moveBoard(id: String, delta: Int) = update { s ->
        val list = s.boards.toMutableList()
        val i = list.indexOfFirst { it.id == id }
        val j = i + delta
        if (i < 0 || j !in list.indices) return@update s
        list.add(j, list.removeAt(i))
        s.copy(boards = list)
    }

    fun deleteBoard(id: String) {
        val removed = _state.value.padsOf(id)
        update { s -> s.copy(boards = s.boards.filterNot { it.id == id }, pads = s.pads.filterNot { it.boardId == id }) }
        removed.forEach { releaseSound(it.sound) }
    }

    /** Adds back any built-in sound that was deleted (and its board, if that's gone too). */
    fun restoreBuiltIns(): Int {
        var added = 0
        update { s ->
            added = 0
            val boards = s.boards.toMutableList()
            val pads = s.pads.toMutableList()
            val have = pads.map { it.sound }.toSet()
            for (b in DefaultSounds.boards) {
                val missing = b.sounds.filter { it.ref !in have }
                if (missing.isEmpty()) continue
                val board = boards.firstOrNull { it.name == b.name } ?: Board(newId(), b.name, b.emoji).also { boards += it }
                missing.forEach { pads += builtInPad(it, board.id, favorite = false) }
                added += missing.size
            }
            s.copy(boards = boards, pads = pads)
        }
        return added
    }

    fun replaceAll(state: LibraryState) {
        cache.evictAll()
        val upgraded = upgrade(state)
        update { upgraded }
    }

    // ----------------------------------------------------------------- sound files

    /** Deletes a recorded/imported file once no pad uses it any more. */
    private fun releaseSound(ref: String) {
        if (!ref.startsWith("file:")) return
        if (_state.value.pads.any { it.sound == ref }) return
        cache.remove(ref)
        File(soundsDir, ref.removePrefix("file:")).delete()
    }

    fun cachedSample(ref: String): Sample? = cache.get(ref)

    /** Loads (and caches) a pad's sound. Call off the main thread. */
    fun loadSample(ref: String): Sample {
        cache.get(ref)?.let { return it }
        val sample = when {
            ref.startsWith("asset:") && ref.endsWith(".wav") ->
                appContext.assets.open(ref.removePrefix("asset:")).use { Wav.read(it.buffered()) }
            ref.startsWith("asset:") ->
                appContext.assets.openFd(ref.removePrefix("asset:")).use { AudioDecoder.decode(it).sample }
            ref.startsWith("file:") -> Wav.read(File(soundsDir, ref.removePrefix("file:")))
            else -> throw IOException("Unknown sound: $ref")
        }
        cache.put(ref, sample)
        return sample
    }

    /** Loads the sounds of [pads] into memory ahead of time, so the first tap plays at once. */
    fun preload(pads: List<Pad>) {
        io.launch {
            for (p in pads) {
                if (cache.get(p.sound) == null) runCatching { loadSample(p.sound) }
            }
        }
    }

    /** Stores a recording or decoded import as a new WAV file and returns its sound ref. */
    fun saveSound(sample: Sample): String {
        val name = newId() + ".wav"
        Wav.write(File(soundsDir, name), sample)
        val ref = "file:$name"
        cache.put(ref, sample)
        return ref
    }

    class Imported(val pad: Pad, val truncated: Boolean)

    /** Decodes an audio file from another app and adds it as a pad on [boardId]. */
    suspend fun importFile(uri: Uri, boardId: String, favorite: Boolean = false, onProgress: (Float) -> Unit = {}): Imported = withContext(Dispatchers.IO) {
        val result = AudioDecoder.decode(appContext, uri, onProgress)
        val ref = saveSound(result.sample)
        val pad = Pad(
            id = newId(),
            boardId = boardId,
            name = displayName(uri)?.substringBeforeLast('.')?.take(40)?.ifBlank { null } ?: "Imported sound",
            emoji = "🎵",
            color = PadColors.random(),
            sound = ref,
            durationMs = result.sample.durationMs,
            favorite = favorite,
        )
        addPad(pad)
        Imported(pad, result.truncated)
    }

    fun displayName(uri: Uri): String? = try {
        appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: uri.lastPathSegment
    } catch (e: Exception) {
        uri.lastPathSegment
    }

    /** A share intent for the pad's sound, as heard (trim applied), named after the pad. */
    suspend fun shareIntent(pad: Pad): Intent = withContext(Dispatchers.IO) {
        val sample = loadSample(pad.sound).let { if (pad.isTrimmed) it.slice(pad.trimStartMs, pad.trimEndMs) else it }
        val dir = File(appContext.cacheDir, "shared").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val safe = pad.name.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().ifBlank { "sound" }
        val out = File(dir, "$safe.wav")
        Wav.write(out, sample)
        val uri = FileProvider.getUriForFile(appContext, appContext.packageName + ".fileprovider", out)
        Intent(Intent.ACTION_SEND).apply {
            type = "audio/wav"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, pad.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    companion object {
        private const val TAG = "Library"
    }
}
