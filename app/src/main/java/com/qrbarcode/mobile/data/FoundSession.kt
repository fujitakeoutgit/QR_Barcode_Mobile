package com.qrbarcode.mobile.data

import com.qrbarcode.mobile.scan.MaxFrame
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class FoundCode(val value: String, val format: String, val firstSeen: Long) {
    val key: String get() = "$format|$value"
}

/**
 * The "found" table for the current app session: every unique code seen in VR mode.
 * Lives as long as the app process; cleared from the tray.
 */
class FoundSession {
    private val _items = MutableStateFlow<List<FoundCode>>(emptyList())
    val items: StateFlow<List<FoundCode>> = _items.asStateFlow()

    private val _maxFrame = MutableStateFlow<MaxFrame?>(null)

    /** The VR frame with the most codes this session, shown by the MAX overlay. */
    val maxFrame: StateFlow<MaxFrame?> = _maxFrame.asStateFlow()

    /** Keeps [frame] if it has more codes than the current MAX frame. */
    fun offerMax(frame: MaxFrame): Boolean {
        val current = _maxFrame.value
        if (current != null && current.codes.size >= frame.codes.size) return false
        _maxFrame.value = frame
        return true
    }

    /** Value of the last code handled by Fast mode, used to avoid instantly re-scanning it. */
    @Volatile
    var lastFastValue: String? = null

    /** Adds the code if it is new. Returns true when it was not in the table yet. */
    fun add(value: String, format: String): Boolean {
        var added = false
        _items.update { list ->
            if (list.any { it.value == value && it.format == format }) list
            else {
                added = true
                listOf(FoundCode(value, format, System.currentTimeMillis())) + list
            }
        }
        return added
    }

    fun remove(code: FoundCode) = _items.update { list -> list.filterNot { it.key == code.key } }

    fun clear() {
        _items.value = emptyList()
        _maxFrame.value = null
    }
}
