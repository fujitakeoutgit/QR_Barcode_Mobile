package com.soundboard.mobile.data

import com.soundboard.mobile.audio.PlayMode
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class Board(
    val id: String,
    val name: String,
    val emoji: String,
)

data class Pad(
    val id: String,
    val boardId: String,
    val name: String,
    val emoji: String,
    val color: Int,
    /** "asset:sounds/x.wav" for a built-in sound, "file:x.wav" for one in the app's storage. */
    val sound: String,
    val volume: Float = 1f,
    val speed: Float = 1f,
    val loop: Boolean = false,
    val mode: PlayMode = PlayMode.OVERLAP,
    val trimStartMs: Int = 0,
    /** 0 means "until the end". */
    val trimEndMs: Int = 0,
    val favorite: Boolean = false,
    val durationMs: Int = 0,
) {
    val isTrimmed: Boolean get() = trimStartMs > 0 || (trimEndMs in 1 until durationMs)

    /** How long one play lasts, with trim and speed applied. */
    val playMs: Int
        get() {
            val end = if (trimEndMs <= 0) durationMs else trimEndMs
            return ((end - trimStartMs).coerceAtLeast(0) / speed).toInt()
        }
}

data class LibraryState(
    val boards: List<Board> = emptyList(),
    val pads: List<Pad> = emptyList(),
    /** Which built-in sounds have been added already (see DefaultSounds.VERSION). */
    val builtinsVersion: Int = 1,
) {
    fun padsOf(boardId: String): List<Pad> = pads.filter { it.boardId == boardId }
    fun pad(id: String): Pad? = pads.firstOrNull { it.id == id }
    fun board(id: String): Board? = boards.firstOrNull { it.id == id }
    val favorites: List<Pad> get() = pads.filter { it.favorite }
}

fun newId(): String = UUID.randomUUID().toString()

/** Pad colors: bright enough to read white text on, distinct from each other. */
val PadColors: List<Int> = listOf(
    0xFFE53935, 0xFFD81B60, 0xFF8E24AA, 0xFF5E35B1, 0xFF3949AB, 0xFF1E88E5, 0xFF039BE5,
    0xFF00ACC1, 0xFF00897B, 0xFF43A047, 0xFF7CB342, 0xFFC0CA33, 0xFFFDD835, 0xFFFFB300,
    0xFFFB8C00, 0xFFF4511E, 0xFF6D4C41, 0xFF546E7A, 0xFF37474F, 0xFFEC407A,
).map { it.toInt() }

// ---------------------------------------------------------------- JSON

object LibraryJson {
    private const val VERSION = 1

    fun toJson(state: LibraryState): JSONObject = JSONObject().apply {
        put("version", VERSION)
        put("builtins", state.builtinsVersion)
        put("boards", JSONArray().apply {
            state.boards.forEach { b ->
                put(JSONObject().put("id", b.id).put("name", b.name).put("emoji", b.emoji))
            }
        })
        put("pads", JSONArray().apply {
            state.pads.forEach { p ->
                put(JSONObject().apply {
                    put("id", p.id)
                    put("board", p.boardId)
                    put("name", p.name)
                    put("emoji", p.emoji)
                    put("color", p.color)
                    put("sound", p.sound)
                    put("volume", p.volume.toDouble())
                    put("speed", p.speed.toDouble())
                    put("loop", p.loop)
                    put("mode", p.mode.name)
                    put("trimStart", p.trimStartMs)
                    put("trimEnd", p.trimEndMs)
                    put("favorite", p.favorite)
                    put("duration", p.durationMs)
                })
            }
        })
    }

    fun fromJson(json: JSONObject): LibraryState {
        val boards = json.optJSONArray("boards").objects().map { o ->
            Board(o.getString("id"), o.optString("name", "Board"), o.optString("emoji", "🎵"))
        }
        val boardIds = boards.map { it.id }.toSet()
        val pads = json.optJSONArray("pads").objects().mapNotNull { o ->
            val board = o.optString("board")
            if (board !in boardIds) return@mapNotNull null
            Pad(
                id = o.getString("id"),
                boardId = board,
                name = o.optString("name", "Sound"),
                emoji = o.optString("emoji", "🎵"),
                color = o.optInt("color", PadColors[0]),
                sound = o.getString("sound"),
                volume = o.optDouble("volume", 1.0).toFloat(),
                speed = o.optDouble("speed", 1.0).toFloat(),
                loop = o.optBoolean("loop", false),
                mode = runCatching { PlayMode.valueOf(o.optString("mode")) }.getOrDefault(PlayMode.OVERLAP),
                trimStartMs = o.optInt("trimStart", 0),
                trimEndMs = o.optInt("trimEnd", 0),
                favorite = o.optBoolean("favorite", false),
                durationMs = o.optInt("duration", 0),
            )
        }
        return LibraryState(boards, pads, json.optInt("builtins", 1))
    }

    private fun JSONArray?.objects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
}
