package com.soundboard.mobile.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Backs up every board, pad and recorded/imported sound to one .zip file, and restores it.
 * Built-in sounds aren't copied: they're part of the app.
 */
class Backup(context: Context, private val library: Library) {
    private val appContext = context.applicationContext

    suspend fun export(uri: Uri): Int = withContext(Dispatchers.IO) {
        val state = library.state.value
        val files = state.pads.map { it.sound }.filter { it.startsWith("file:") }.distinct()
        val out = appContext.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Couldn't open the backup file")
        ZipOutputStream(out.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(JSON))
            zip.write(LibraryJson.toJson(state).toString(2).toByteArray())
            zip.closeEntry()
            for (ref in files) {
                val f = File(library.soundsDir, ref.removePrefix("file:"))
                if (!f.exists()) continue
                zip.putNextEntry(ZipEntry("sounds/" + f.name))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        state.pads.size
    }

    /** Replaces the whole library with the backup's. Returns the number of pads restored. */
    suspend fun restore(uri: Uri): Int = withContext(Dispatchers.IO) {
        val staging = File(appContext.cacheDir, "restore").apply { deleteRecursively(); mkdirs() }
        var json: JSONObject? = null
        val input = appContext.contentResolver.openInputStream(uri) ?: throw IOException("Couldn't open the backup file")
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                when {
                    entry.name == JSON -> json = JSONObject(zip.readBytes().toString(Charsets.UTF_8))
                    entry.name.startsWith("sounds/") && !entry.isDirectory -> {
                        val name = File(entry.name).name
                        // Only plain file names: never let an entry write outside the staging folder.
                        if (name.matches(Regex("[A-Za-z0-9._-]+\\.wav"))) {
                            File(staging, name).outputStream().use { zip.copyTo(it) }
                        }
                    }
                }
                zip.closeEntry()
            }
        }
        val state = LibraryJson.fromJson(json ?: throw IOException("This isn't a Soundboard backup"))
        // Keep only pads whose sound we have.
        val available = staging.listFiles()?.map { it.name }?.toSet().orEmpty()
        val pads = state.pads.filter { p ->
            !p.sound.startsWith("file:") || p.sound.removePrefix("file:") in available
        }
        // Swap the sound files in.
        library.soundsDir.listFiles()?.forEach { it.delete() }
        staging.listFiles()?.forEach { f ->
            val dest = File(library.soundsDir, f.name)
            if (!f.renameTo(dest)) {
                f.copyTo(dest, overwrite = true)
                f.delete()
            }
        }
        staging.deleteRecursively()
        library.replaceAll(state.copy(pads = pads))
        pads.size
    }

    companion object {
        private const val JSON = "soundboard.json"
    }
}
