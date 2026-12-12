package com.qrbarcode.mobile.ui.scan

import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.qrbarcode.mobile.scan.MaxFrame
import kotlin.math.roundToInt

/**
 * The MAX layer: the session's frame with the most codes, drawn over the live camera at
 * [opacity], with that frame's boxes and labels. Codes here can be tapped like live ones.
 */
@Composable
fun MaxOverlay(
    frame: MaxFrame?,
    opacity: Float,
    highlightId: Long?,
    showAxes: Boolean,
    onTap: (Track) -> Unit,
    onLongPress: (Track) -> Unit,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    val image = remember(frame) { frame?.bitmap?.asImageBitmap() }

    // The frame's codes as fixed tracks, mapped onto this view the same way as the camera.
    val codes = remember(frame, viewSize) {
        if (frame == null || viewSize.width == 0 || viewSize.height == 0) return@remember emptyList()
        val mapper = ViewMapper(frame.width, frame.height, viewSize.width.toFloat(), viewSize.height.toFloat())
        frame.codes.mapIndexedNotNull { i, d ->
            val corners = d.corners?.takeIf { it.size == 4 }?.map { mapper.map(it) }
                ?: d.box?.let { mapper.map(it) }?.let { r -> listOf(r.topLeft, r.topRight, r.bottomRight, r.bottomLeft) }
                ?: return@mapIndexedNotNull null
            val pose = d.pose?.let { p ->
                ViewPose(mapper.map(p.origin), p.originDepth, p.tips.map { ViewTip(it.axis, mapper.map(it.point), it.depth) })
            }
            val track = Track(-(i + 1L), d.value, d.format, stabilize = true)
            track.update(d.value, d.format, d.grid, emptyList(), corners, pose, FIXED_TIME)
            track to track.geometryAt(FIXED_TIME)
        }.sortedByDescending { (_, g) -> g.rect.width * g.rect.height }
    }
    val currentCodes by rememberUpdatedState(codes)
    val tap by rememberUpdatedState(onTap)
    val longPress by rememberUpdatedState(onLongPress)

    Box(modifier.fillMaxSize().onSizeChanged { viewSize = it }) {
        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    val slop = 12.dp.toPx()
                    fun hit(p: Offset) = currentCodes
                        .filter { (_, g) -> hitArea(g.rect, slop).contains(p) }
                        .minByOrNull { (_, g) -> g.rect.width * g.rect.height }
                        ?.first
                    detectTapGestures(
                        onTap = { p -> hit(p)?.let(tap) },
                        onLongPress = { p -> hit(p)?.let(longPress) },
                    )
                }
        ) {
            if (frame == null || image == null) return@Canvas
            val mapper = ViewMapper(frame.width, frame.height, size.width, size.height)
            val dst = mapper.map(RectF(0f, 0f, frame.width.toFloat(), frame.height.toFloat()))
            drawImage(
                image,
                dstOffset = IntOffset(dst.left.roundToInt(), dst.top.roundToInt()),
                dstSize = IntSize(dst.width.roundToInt(), dst.height.roundToInt()),
                alpha = opacity.coerceIn(0f, 1f),
            )
            for ((t, g) in codes) drawTrack(t, g, 1f, t.id == highlightId, showAxes, measurer)
        }
        if (frame == null) {
            Surface(
                modifier = Modifier.align(Alignment.Center).padding(32.dp),
                shape = RoundedCornerShape(12.dp),
                color = Color.Black.copy(alpha = 0.65f),
                contentColor = Color.White,
            ) {
                Text(
                    "No codes yet. MAX shows the frame with the most codes found this session.",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }
}

private const val FIXED_TIME = 1L
