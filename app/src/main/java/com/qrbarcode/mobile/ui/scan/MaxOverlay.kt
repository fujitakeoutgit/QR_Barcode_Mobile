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
import androidx.compose.runtime.LaunchedEffect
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
 * [opacity], with that frame's boxes and labels.
 *
 * Tapping a code selects it: it turns [SelectedBoxColor], is drawn on top with its full
 * value, and the other codes dim and hide their labels. Tapping it again, or tapping empty
 * space, clears the selection. A long press opens or copies a code ([onOpen]).
 */
@Composable
fun MaxOverlay(
    frame: MaxFrame?,
    opacity: Float,
    highlightId: Long?,
    showAxes: Boolean,
    onOpen: (Track) -> Unit,
    modifier: Modifier = Modifier,
    fit: Boolean = false,
    onSelectionChange: (Track?) -> Unit = {},
    emptyMessage: String? = "No codes yet. MAX shows the frame with the most codes found this session.",
) {
    // The selection is kept by value, so it survives when a better MAX frame replaces this one.
    var selected by remember { mutableStateOf<Pair<String, String>?>(null) }
    val measurer = rememberTextMeasurer()
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    val image = remember(frame) { frame?.bitmap?.asImageBitmap() }

    // The frame's codes as fixed tracks, mapped onto this view the same way as the camera.
    val codes = remember(frame, viewSize) {
        if (frame == null || viewSize.width == 0 || viewSize.height == 0) return@remember emptyList()
        val mapper = ViewMapper(frame.width, frame.height, viewSize.width.toFloat(), viewSize.height.toFloat(), fit)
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
    val selectedTrack = selected?.let { key -> codes.firstOrNull { (t, _) -> t.value to t.format == key }?.first }
    val selectionChanged by rememberUpdatedState(onSelectionChange)
    LaunchedEffect(selectedTrack?.value, selectedTrack?.format) { selectionChanged(selectedTrack) }
    val currentCodes by rememberUpdatedState(codes)
    val open by rememberUpdatedState(onOpen)
    val currentSelected by rememberUpdatedState(selected)
    fun keyOf(t: Track) = t.value to t.format

    Box(modifier.fillMaxSize().onSizeChanged { viewSize = it }) {
        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    val slop = 12.dp.toPx()
                    fun hit(p: Offset): Track? {
                        val hits = currentCodes.filter { (_, g) -> hitArea(g.rect, slop).contains(p) }
                        // The selected code is drawn on top, so it wins where it overlaps others.
                        return (hits.firstOrNull { (t, _) -> keyOf(t) == currentSelected }
                            ?: hits.minByOrNull { (_, g) -> g.rect.width * g.rect.height })?.first
                    }
                    detectTapGestures(
                        onTap = { p ->
                            val t = hit(p)
                            selected = when {
                                t == null -> null
                                keyOf(t) == currentSelected -> null
                                else -> keyOf(t)
                            }
                        },
                        onLongPress = { p -> hit(p)?.let(open) },
                    )
                }
        ) {
            if (frame == null || image == null) return@Canvas
            val mapper = ViewMapper(frame.width, frame.height, size.width, size.height, fit)
            val dst = mapper.map(RectF(0f, 0f, frame.width.toFloat(), frame.height.toFloat()))
            drawImage(
                image,
                dstOffset = IntOffset(dst.left.roundToInt(), dst.top.roundToInt()),
                dstSize = IntSize(dst.width.roundToInt(), dst.height.roundToInt()),
                alpha = opacity.coerceIn(0f, 1f),
            )
            val sel = selected?.let { key -> codes.firstOrNull { (t, _) -> keyOf(t) == key } }
            for ((t, g) in codes) {
                if (sel == null) {
                    drawTrack(t, g, 1f, t.id == highlightId, showAxes, measurer)
                } else if (t !== sel.first) {
                    drawTrack(t, g, DIMMED_ALPHA, false, showAxes, measurer, labels = false)
                }
            }
            if (sel != null) {
                val (t, g) = sel
                drawTrack(t, g, 1f, true, showAxes, measurer, colorOverride = SelectedBoxColor, valueLines = 4)
            }
        }
        if (frame == null && emptyMessage != null) {
            Surface(
                modifier = Modifier.align(Alignment.Center).padding(32.dp),
                shape = RoundedCornerShape(12.dp),
                color = Color.Black.copy(alpha = 0.65f),
                contentColor = Color.White,
            ) {
                Text(
                    emptyMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }
}

private const val FIXED_TIME = 1L
private const val DIMMED_ALPHA = 0.35f

/** Box and type color of the selected code in the MAX layer. */
val SelectedBoxColor = Color(0xFFFFC107)
