package com.qrbarcode.mobile.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class ScanRecord(
    val id: Long,
    val value: String,
    val format: String,
    val timestamp: Long,
    val favorite: Boolean = false,
    val note: String = "",
    /** camera, vr, image or create */
    val source: String = "camera",
)

/**
 * Scan history, kept in memory and persisted to a JSON file.
 * Records that should not be saved (history disabled, or opened from the VR tray)
 * live in an in-memory "transient" map so they can still be shown on the result screen.
 */
class HistoryRepository(context: Context, private val scope: CoroutineScope) {
    private val file = File(context.filesDir, "history.json")
    private val writeMutex = Mutex()
    private var lastId = 0L

    private val _records = MutableStateFlow(load())
    val records: StateFlow<List<ScanRecord>> = _records.asStateFlow()

    private val transient = MutableStateFlow<Map<Long, ScanRecord>>(emptyMap())

    init {
        lastId = _records.value.maxOfOrNull { it.id } ?: 0L
    }

    @Synchronized
    private fun nextId(): Long {
        lastId = maxOf(System.currentTimeMillis(), lastId + 1)
        return lastId
    }

    fun get(id: Long): ScanRecord? = _records.value.firstOrNull { it.id == id } ?: transient.value[id]

    fun observe(id: Long): Flow<ScanRecord?> =
        combine(_records, transient) { list, t -> list.firstOrNull { it.id == id } ?: t[id] }

    fun isSaved(id: Long): Boolean = _records.value.any { it.id == id }

    fun add(
        value: String,
        format: String,
        source: String,
        persist: Boolean,
        keepDuplicates: Boolean,
    ): ScanRecord {
        val now = System.currentTimeMillis()
        if (!persist) return addTransient(value, format, source)
        var result: ScanRecord? = null
        _records.update { list ->
            val existing = if (keepDuplicates) null else list.firstOrNull { it.value == value && it.format == format }
            if (existing != null) {
                val moved = existing.copy(timestamp = now)
                result = moved
                listOf(moved) + list.filter { it.id != existing.id }
            } else {
                val r = ScanRecord(nextId(), value, format, now, source = source)
                result = r
                listOf(r) + list
            }
        }
        save()
        return result!!
    }

    fun addTransient(value: String, format: String, source: String): ScanRecord {
        val r = ScanRecord(nextId(), value, format, System.currentTimeMillis(), source = source)
        transient.update { it + (r.id to r) }
        return r
    }

    /** Moves a transient record into the saved history. */
    fun saveTransient(id: Long) {
        val r = transient.value[id] ?: return
        transient.update { it - id }
        _records.update { listOf(r) + it }
        save()
    }

    fun setFavorite(id: Long, favorite: Boolean) = modify(id) { it.copy(favorite = favorite) }

    fun setNote(id: Long, note: String) = modify(id) { it.copy(note = note) }

    fun delete(ids: Collection<Long>) {
        val set = ids.toSet()
        transient.update { it - set }
        _records.update { list -> list.filterNot { it.id in set } }
        save()
    }

    fun delete(id: Long) = delete(listOf(id))

    fun clear() {
        _records.value = emptyList()
        save()
    }

    fun clearFavorites() {
        _records.update { list -> list.map { if (it.favorite) it.copy(favorite = false) else it } }
        save()
    }

    fun exportCsv(records: List<ScanRecord>): String {
        fun esc(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
        val sb = StringBuilder("timestamp,format,value,favorite,note\n")
        records.forEach {
            sb.append(java.time.Instant.ofEpochMilli(it.timestamp)).append(',')
                .append(esc(it.format)).append(',')
                .append(esc(it.value)).append(',')
                .append(it.favorite).append(',')
                .append(esc(it.note)).append('\n')
        }
        return sb.toString()
    }

    private fun modify(id: Long, transform: (ScanRecord) -> ScanRecord) {
        if (transient.value.containsKey(id)) {
            transient.update { map -> map[id]?.let { map + (id to transform(it)) } ?: map }
            return
        }
        _records.update { list -> list.map { if (it.id == id) transform(it) else it } }
        save()
    }

    private fun save() {
        scope.launch(Dispatchers.IO) {
            writeMutex.withLock {
                try {
                    val snapshot = _records.value
                    val arr = JSONArray()
                    snapshot.forEach { r ->
                        arr.put(
                            JSONObject()
                                .put("id", r.id)
                                .put("value", r.value)
                                .put("format", r.format)
                                .put("timestamp", r.timestamp)
                                .put("favorite", r.favorite)
                                .put("note", r.note)
                                .put("source", r.source)
                        )
                    }
                    val tmp = File(file.parentFile, file.name + ".tmp")
                    tmp.writeText(arr.toString())
                    if (!tmp.renameTo(file)) {
                        file.writeText(arr.toString())
                        tmp.delete()
                    }
                } catch (_: Exception) {
                    // Best effort; history stays in memory.
                }
            }
        }
    }

    private fun load(): List<ScanRecord> = try {
        if (!file.exists()) emptyList() else {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                ScanRecord(
                    id = o.getLong("id"),
                    value = o.getString("value"),
                    format = o.optString("format", "QR_CODE"),
                    timestamp = o.optLong("timestamp", o.getLong("id")),
                    favorite = o.optBoolean("favorite", false),
                    note = o.optString("note", ""),
                    source = o.optString("source", "camera"),
                )
            }.sortedByDescending { it.timestamp }
        }
    } catch (e: Exception) {
        emptyList()
    }
}
