package com.soundboard.mobile.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode(val label: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }

data class Settings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val wallpaperColors: Boolean = false,
    /** 0 = pick from the screen width. */
    val columns: Int = 0,
    val showNames: Boolean = true,
    val playOnTouchDown: Boolean = false,
    val solo: Boolean = false,
    val duckOthers: Boolean = true,
    val haptics: Boolean = true,
    val keepScreenOn: Boolean = false,
    val masterVolume: Float = 1f,
    val lastBoardId: String? = null,
)

/** App settings in SharedPreferences, exposed as a StateFlow. */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<Settings> = _state.asStateFlow()

    private fun read() = Settings(
        theme = runCatching { ThemeMode.valueOf(prefs.getString("theme", null) ?: "") }.getOrDefault(ThemeMode.SYSTEM),
        wallpaperColors = prefs.getBoolean("wallpaperColors", false),
        columns = prefs.getInt("columns", 0),
        showNames = prefs.getBoolean("showNames", true),
        playOnTouchDown = prefs.getBoolean("playOnTouchDown", false),
        solo = prefs.getBoolean("solo", false),
        duckOthers = prefs.getBoolean("duckOthers", true),
        haptics = prefs.getBoolean("haptics", true),
        keepScreenOn = prefs.getBoolean("keepScreenOn", false),
        masterVolume = prefs.getFloat("masterVolume", 1f),
        lastBoardId = prefs.getString("lastBoardId", null),
    )

    fun update(transform: (Settings) -> Settings) {
        val s = transform(_state.value)
        _state.value = s
        prefs.edit()
            .putString("theme", s.theme.name)
            .putBoolean("wallpaperColors", s.wallpaperColors)
            .putInt("columns", s.columns)
            .putBoolean("showNames", s.showNames)
            .putBoolean("playOnTouchDown", s.playOnTouchDown)
            .putBoolean("solo", s.solo)
            .putBoolean("duckOthers", s.duckOthers)
            .putBoolean("haptics", s.haptics)
            .putBoolean("keepScreenOn", s.keepScreenOn)
            .putFloat("masterVolume", s.masterVolume)
            .putString("lastBoardId", s.lastBoardId)
            .apply()
    }
}
