package com.qrbarcode.mobile.scan

import android.graphics.Bitmap

/**
 * The camera frame with the most codes seen this session, for the MAX overlay.
 * [bitmap] is upright, [width] x [height]; [codes] are in the same upright image coordinates.
 */
class MaxFrame(
    val bitmap: Bitmap,
    val width: Int,
    val height: Int,
    val codes: List<Detection>,
)
