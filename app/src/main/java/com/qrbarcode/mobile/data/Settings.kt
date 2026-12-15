package com.qrbarcode.mobile.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

enum class ScanMode { FAST, VR }

enum class ThemeMode(val label: String) { SYSTEM("System default"), LIGHT("Light"), DARK("Dark") }

/**
 * App accent color. [light] is used for the top bar (in both themes) and as the
 * accent in light theme; [dark] is a lighter shade used as the accent in dark theme.
 * Both are dark enough for white text on them. [WALLPAPER] takes the colors from
 * the phone's wallpaper (Android 12+); its values here are only a fallback.
 */
enum class AccentColor(val label: String, val light: Long, val dark: Long) {
    BLUE("Blue", 0xFF0B7AF5, 0xFF3D8EF7),
    INDIGO("Indigo", 0xFF3F51B5, 0xFF6F7FE0),
    PURPLE("Purple", 0xFF7B3FD0, 0xFF9C6CE8),
    PINK("Pink", 0xFFD81B60, 0xFFEC5A8C),
    RED("Red", 0xFFD32F2F, 0xFFEF5350),
    ORANGE("Orange", 0xFFE65100, 0xFFF57C2A),
    GREEN("Green", 0xFF2E7D32, 0xFF43A047),
    TEAL("Teal", 0xFF00897B, 0xFF26A69A),
    GRAY("Gray", 0xFF546E7A, 0xFF78909C),
    WALLPAPER("Wallpaper colors", 0xFF0B7AF5, 0xFF3D8EF7),
    /** Any color the user picks; it is stored in [AppSettings.accentCustom]. */
    CUSTOM("Custom", 0xFF0B7AF5, 0xFF3D8EF7),
}

data class MyContact(
    val name: String = "",
    val organization: String = "",
    val address: String = "",
    val phone: String = "",
    val email: String = "",
    val notes: String = "",
) {
    fun isEmpty() = listOf(name, organization, address, phone, email, notes).all { it.isBlank() }

    fun toJson(): String = JSONObject()
        .put("name", name).put("organization", organization).put("address", address)
        .put("phone", phone).put("email", email).put("notes", notes)
        .toString()

    companion object {
        fun fromJson(json: String?): MyContact? = try {
            if (json.isNullOrBlank()) null else JSONObject(json).let {
                MyContact(
                    name = it.optString("name"),
                    organization = it.optString("organization"),
                    address = it.optString("address"),
                    phone = it.optString("phone"),
                    email = it.optString("email"),
                    notes = it.optString("notes"),
                )
            }
        } catch (e: Exception) {
            null
        }
    }
}

data class AppSettings(
    val scanMode: ScanMode = ScanMode.FAST,
    val beep: Boolean = false,
    val vibrate: Boolean = true,
    val autoCopy: Boolean = false,
    val autoOpenUrl: Boolean = false,
    val saveHistory: Boolean = true,
    val keepDuplicates: Boolean = true,
    val saveVrTaps: Boolean = true,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val accent: AccentColor = AccentColor.BLUE,
    /** The custom accent as opaque ARGB, used when [accent] is CUSTOM. */
    val accentCustom: Long = 0xFF0B7AF5,
    val myContact: MyContact? = null,
    val fiducialsEnabled: Boolean = true,
    val fiducialFamilies: Set<String> = FiducialFamily.defaults,
    /** Barcode formats the camera looks for (names as in [BarcodeFormats]). */
    val barcodeFormats: Set<String> = BarcodeFormats.defaults,
    /** Also look for light-on-dark (inverted) codes with the second reader. */
    val readInverted: Boolean = true,
    val showAxes: Boolean = true,
    val stabilize: Boolean = false,
)

class SettingsRepository(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<AppSettings> = _state.asStateFlow()

    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_state.value)
        _state.value = next
        write(next)
    }

    private fun read(): AppSettings {
        val d = AppSettings()
        // Beep and Stabilize became off by default; existing installs switch to that once.
        val newDefaults = !prefs.getBoolean("defaults_v3", false)
        return AppSettings(
            scanMode = enumOr(prefs.getString("scan_mode", null), d.scanMode),
            beep = if (newDefaults) d.beep else prefs.getBoolean("beep", d.beep),
            vibrate = prefs.getBoolean("vibrate", d.vibrate),
            autoCopy = prefs.getBoolean("auto_copy", d.autoCopy),
            autoOpenUrl = prefs.getBoolean("auto_open_url", d.autoOpenUrl),
            saveHistory = prefs.getBoolean("save_history", d.saveHistory),
            keepDuplicates = prefs.getBoolean("keep_duplicates", d.keepDuplicates),
            saveVrTaps = prefs.getBoolean("save_vr_taps", d.saveVrTaps),
            theme = enumOr(prefs.getString("theme", null), d.theme),
            accent = enumOr(prefs.getString("accent", null), d.accent),
            accentCustom = prefs.getLong("accent_custom", d.accentCustom),
            myContact = MyContact.fromJson(prefs.getString("my_contact", null)),
            fiducialsEnabled = prefs.getBoolean("fiducials_enabled", d.fiducialsEnabled),
            fiducialFamilies = readFamilies(d.fiducialFamilies),
            barcodeFormats = readFormats(d.barcodeFormats),
            readInverted = prefs.getBoolean("read_inverted", d.readInverted),
            showAxes = prefs.getBoolean("show_axes", d.showAxes),
            stabilize = if (newDefaults) d.stabilize else prefs.getBoolean("stabilize", d.stabilize),
        )
    }

    private fun write(s: AppSettings) {
        prefs.edit()
            .putString("scan_mode", s.scanMode.name)
            .putBoolean("beep", s.beep)
            .putBoolean("vibrate", s.vibrate)
            .putBoolean("auto_copy", s.autoCopy)
            .putBoolean("auto_open_url", s.autoOpenUrl)
            .putBoolean("save_history", s.saveHistory)
            .putBoolean("keep_duplicates", s.keepDuplicates)
            .putBoolean("save_vr_taps", s.saveVrTaps)
            .putString("theme", s.theme.name)
            .putString("accent", s.accent.name)
            .putLong("accent_custom", s.accentCustom)
            .putString("my_contact", s.myContact?.toJson())
            .putBoolean("fiducials_enabled", s.fiducialsEnabled)
            .putStringSet("fiducial_families", s.fiducialFamilies)
            .putBoolean("fiducial_families_v2", true)
            .putStringSet("barcode_formats", s.barcodeFormats)
            .putBoolean("barcode_formats_v2", true)
            .putBoolean("read_inverted", s.readInverted)
            .putBoolean("show_axes", s.showAxes)
            .putBoolean("stabilize", s.stabilize)
            .putBoolean("defaults_v3", true)
            .apply()
    }

    /** Saved tag families; installs from before AprilTag 3 support also get its default families. */
    private fun readFamilies(default: Set<String>): Set<String> {
        val saved = prefs.getStringSet("fiducial_families", null)?.toSet() ?: return default
        return if (prefs.getBoolean("fiducial_families_v2", false)) saved else saved + FiducialFamily.addedInV2
    }

    /** Saved barcode formats; installs from before the second reader also get its default formats. */
    private fun readFormats(default: Set<String>): Set<String> {
        val saved = prefs.getStringSet("barcode_formats", null)?.toSet() ?: return default
        return if (prefs.getBoolean("barcode_formats_v2", false)) saved else saved + BarcodeFormats.addedInV2
    }

    private inline fun <reified T : Enum<T>> enumOr(name: String?, default: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: default
}
