package com.qrbarcode.mobile.scan

import android.graphics.Bitmap
import android.graphics.Color
import android.util.Log

/**
 * The AprilTag 3 detector (native, see src/main/cpp). Detection handles are not thread safe:
 * use each one from a single thread.
 */
object AprilTagNative {
    /** False when the native library couldn't be loaded; AprilTag families are then skipped. */
    val ready: Boolean = try {
        System.loadLibrary("apriltag_jni")
        true
    } catch (t: Throwable) {
        Log.e("AprilTagNative", "AprilTag library unavailable", t)
        false
    }

    /** Floats per detection returned by [detect]. */
    const val STRIDE = 14

    /**
     * Creates a detector for the given family codes, each allowing [bitsCorrected] bit errors.
     * Returns 0 on failure. Free with [destroy].
     */
    fun create(familyCodes: IntArray, bitsCorrected: IntArray, decimate: Float = 2f, threads: Int = 2): Long =
        if (ready) nativeCreate(familyCodes, bitsCorrected, decimate, threads) else 0L

    fun destroy(handle: Long) {
        if (ready && handle != 0L) nativeDestroy(handle)
    }

    /**
     * Detects tags in an 8-bit grayscale image. Returns [STRIDE] floats per detection:
     * family code, id, hamming, decision margin, center x/y, then corners p0..p3 (x, y),
     * counter-clockwise as seen in the image (p0 is the tag's bottom left).
     */
    fun detect(handle: Long, gray: ByteArray, width: Int, height: Int, stride: Int = width): FloatArray =
        if (ready && handle != 0L) nativeDetect(handle, gray, width, height, stride) else FloatArray(0)

    /** Draws tag [id] of a family at [modulePx] pixels per module, with a white quiet zone. */
    fun render(familyCode: Int, id: Int, modulePx: Int, quietModules: Int = 2): Bitmap? {
        if (!ready) return null
        val modules = nativeRender(familyCode, id) ?: return null
        val tw = Math.round(Math.sqrt(modules.size.toDouble())).toInt()
        val side = (tw + quietModules * 2) * modulePx
        val pixels = IntArray(side * side) { Color.WHITE }
        for (my in 0 until tw) for (mx in 0 until tw) {
            if (modules[my * tw + mx].toInt() and 0xFF >= 128) continue
            val x0 = (mx + quietModules) * modulePx
            val y0 = (my + quietModules) * modulePx
            for (y in y0 until y0 + modulePx) {
                val row = y * side
                for (x in x0 until x0 + modulePx) pixels[row + x] = Color.BLACK
            }
        }
        return Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888)
    }

    private external fun nativeCreate(familyCodes: IntArray, bitsCorrected: IntArray, decimate: Float, threads: Int): Long
    private external fun nativeDestroy(handle: Long)
    private external fun nativeDetect(handle: Long, data: ByteArray, width: Int, height: Int, stride: Int): FloatArray
    private external fun nativeRender(familyCode: Int, id: Int): ByteArray?
}
