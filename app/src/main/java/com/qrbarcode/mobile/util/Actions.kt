package com.qrbarcode.mobile.util

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder

object Actions {
    fun toast(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    fun copy(context: Context, text: String, quiet: Boolean = false) {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return
        cm.setPrimaryClip(ClipData.newPlainText("Scanned code", text))
        // Android 13+ shows its own "copied" confirmation.
        if (!quiet && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) toast(context, "Copied to clipboard")
    }

    fun start(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        toast(context, "No app found to handle this")
        false
    } catch (e: SecurityException) {
        toast(context, "Not allowed to open this")
        false
    }

    fun openUrl(context: Context, url: String): Boolean {
        // Some codes use upper-case schemes (HTTP://...), which browsers don't match.
        val uri = Uri.parse(url.trim()).normalizeScheme()
        return start(context, Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
    }

    fun webSearch(context: Context, query: String) =
        openUrl(context, "https://www.google.com/search?q=" + URLEncoder.encode(query, "UTF-8"))

    fun shareText(context: Context, text: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        start(context, Intent.createChooser(send, "Share"))
    }

    fun shareImage(context: Context, bitmap: Bitmap) {
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val file = File(dir, "code.png")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        shareFile(context, file, "image/png")
    }

    fun shareTextFile(context: Context, name: String, content: String, mime: String) {
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val file = File(dir, name)
        file.writeText(content)
        shareFile(context, file, mime)
    }

    private fun shareFile(context: Context, file: File, mime: String) {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType(mime)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        start(context, Intent.createChooser(send, "Share"))
    }
}
