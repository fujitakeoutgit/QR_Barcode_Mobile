package com.qrbarcode.mobile.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

enum class ScanMode { FAST, VR }

enum class ThemeMode(val label: String) { SYSTEM("System default"), LIGHT("Light"), DARK("Dark") }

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
    val beep: Boolean = true,
    val vibrate: Boolean = true,
    val autoCopy: Boolean = false,
    val autoOpenUrl: Boolean = false,
    val saveHistory: Boolean = true,
    val keepDuplicates: Boolean = true,
    val saveVrTaps: Boolean = true,
    val theme: ThemeMode = ThemeMode.SYSTEM,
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
        return AppSettings(
            scanMode = enumOr(prefs.getString("scan_mode", null), d.scanMode),
            beep = prefs.getBoolean("beep", d.beep),
            vibrate = prefs.getBoolean("vibrate", d.vibrate),
            autoCopy = prefs.getBoolean("auto_copy", d.autoCopy),
            autoOpenUrl = prefs.getBoolean("auto_open_url", d.autoOpenUrl),
            saveHistory = prefs.getBoolean("save_history", d.saveHistory),
            keepDuplicates = prefs.getBoolean("keep_duplicates", d.keepDuplicates),
            saveVrTaps = prefs.getBoolean("save_vr_taps", d.saveVrTaps),
            theme = enumOr(prefs.getString("theme", null), d.theme),
            myContact = MyContact.fromJson(prefs.getString("my_contact", null)),
            fiducialsEnabled = prefs.getBoolean("fiducials_enabled", d.fiducialsEnabled),
            fiducialFamilies = readFamilies(d.fiducialFamilies),
            barcodeFormats = readFormats(d.barcodeFormats),
            readInverted = prefs.getBoolean("read_inverted", d.readInverted),
            showAxes = prefs.getBoolean("show_axes", d.showAxes),
            stabilize = prefs.getBoolean("stabilize", d.stabilize),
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
            .putString("my_contact", s.myContact?.toJson())
            .putBoolean("fiducials_enabled", s.fiducialsEnabled)
            .putStringSet("fiducial_families", s.fiducialFamilies)
            .putBoolean("fiducial_families_v2", true)
            .putStringSet("barcode_formats", s.barcodeFormats)
            .putBoolean("barcode_formats_v2", true)
            .putBoolean("read_inverted", s.readInverted)
            .putBoolean("show_axes", s.showAxes)
            .putBoolean("stabilize", s.stabilize)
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
