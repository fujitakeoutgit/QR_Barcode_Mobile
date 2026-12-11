package com.qrbarcode.mobile.ui.common

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** A square with motion lines either side (stabilize on), or just the square (off). */
object StabilizeIcons {
    val On: ImageVector by lazy { build(withLines = true) }
    val Off: ImageVector by lazy { build(withLines = false) }

    private fun build(withLines: Boolean) = ImageVector.Builder(
        name = if (withLines) "StabilizeOn" else "StabilizeOff",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.7f,
            strokeLineCap = StrokeCap.Butt,
            strokeLineJoin = StrokeJoin.Miter,
        ) {
            // The square.
            moveTo(7.2f, 7.7f)
            lineTo(16.8f, 7.7f)
            lineTo(16.8f, 16.3f)
            lineTo(7.2f, 16.3f)
            close()
            if (withLines) {
                // Two lines on the left, anchored at the bottom: short outside, taller inside.
                moveTo(2.9f, 14.0f); lineTo(2.9f, 16.5f)
                moveTo(4.9f, 11.6f); lineTo(4.9f, 16.5f)
                // Two lines on the right, anchored at the top: taller inside, short outside.
                moveTo(19.1f, 7.5f); lineTo(19.1f, 12.9f)
                moveTo(21.1f, 7.5f); lineTo(21.1f, 10.4f)
            }
        }
    }.build()
}
