package com.soundboard.mobile.ui.board

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.zIndex
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import kotlin.math.floor
import kotlin.math.max
import com.soundboard.mobile.data.Pad
import com.soundboard.mobile.ui.theme.StarColor
import com.soundboard.mobile.ui.theme.contentColorOn
import kotlinx.coroutines.launch

/**
 * The pads of one board. Tap plays, long-press opens the pad's menu. In [arranging] mode,
 * long-press and drag moves a pad.
 */
@Composable
fun PadGrid(
    pads: List<Pad>,
    columns: Int,
    showNames: Boolean,
    arranging: Boolean,
    playOnTouchDown: Boolean,
    haptics: Boolean,
    progressOf: (String) -> Float?,
    onPlay: (Pad) -> Unit,
    onMenu: (Pad) -> Unit,
    onMove: (fromId: String, toId: String) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val view = LocalView.current
    var dragKey by remember { mutableStateOf<String?>(null) }
    var dragDelta by remember { mutableStateOf(Offset.Zero) }
    val currentOnMove by rememberUpdatedState(onMove)

    val dragModifier = if (!arranging) Modifier else Modifier.pointerInput(Unit) {
        val edge = with(density) { 72.dp.toPx() }
        detectDragGesturesAfterLongPress(
            onDragStart = { pos ->
                val hit = gridState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                    pos.x >= item.offset.x && pos.x <= item.offset.x + item.size.width &&
                        pos.y >= item.offset.y && pos.y <= item.offset.y + item.size.height
                }
                if (hit != null) {
                    dragKey = hit.key as? String
                    dragDelta = Offset.Zero
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                }
            },
            onDrag = { change, amount ->
                val key = dragKey ?: return@detectDragGesturesAfterLongPress
                change.consume()
                dragDelta += amount
                val items = gridState.layoutInfo.visibleItemsInfo
                val cur = items.firstOrNull { it.key == key } ?: return@detectDragGesturesAfterLongPress
                val cx = cur.offset.x + cur.size.width / 2f + dragDelta.x
                val cy = cur.offset.y + cur.size.height / 2f + dragDelta.y
                val target = items.firstOrNull {
                    it.key != key && cx >= it.offset.x && cx <= it.offset.x + it.size.width &&
                        cy >= it.offset.y && cy <= it.offset.y + it.size.height
                }
                if (target != null) {
                    // The dragged pad takes the target's slot: keep it under the finger.
                    dragDelta += Offset(
                        (cur.offset.x - target.offset.x).toFloat(),
                        (cur.offset.y - target.offset.y).toFloat(),
                    )
                    currentOnMove(key, target.key as String)
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
                // Scroll when dragging near the top or bottom edge.
                val height = gridState.layoutInfo.viewportSize.height
                val dy = when {
                    change.position.y < edge -> -24f
                    change.position.y > height - edge -> 24f
                    else -> 0f
                }
                if (dy != 0f) scope.launch {
                    val moved = gridState.scrollBy(dy)
                    dragDelta += Offset(0f, moved)
                }
            },
            onDragEnd = { dragKey = null; dragDelta = Offset.Zero },
            onDragCancel = { dragKey = null; dragDelta = Offset.Zero },
        )
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
    val layoutDirection = LocalLayoutDirection.current
    val width = maxWidth - contentPadding.calculateStartPadding(layoutDirection) - contentPadding.calculateEndPadding(layoutDirection)
    val height = maxHeight - contentPadding.calculateTopPadding() - contentPadding.calculateBottomPadding()
    val layout = remember(pads.size, columns, width, height) { fitLayout(pads.size, columns, width, height) }

    LazyVerticalGrid(
        columns = GridCells.Fixed(layout.columns),
        state = gridState,
        contentPadding = PaddingValues(
            start = contentPadding.calculateStartPadding(layoutDirection) + layout.padH,
            end = contentPadding.calculateEndPadding(layoutDirection) + layout.padH,
            top = contentPadding.calculateTopPadding() + layout.padTop,
            bottom = contentPadding.calculateBottomPadding(),
        ),
        horizontalArrangement = Arrangement.spacedBy(Gap),
        verticalArrangement = Arrangement.spacedBy(Gap),
        modifier = Modifier.fillMaxSize().then(dragModifier),
    ) {
        items(pads, key = { it.id }) { pad ->
            val dragging = pad.id == dragKey
            val itemModifier = if (dragging) {
                Modifier
                    .zIndex(1f)
                    .graphicsLayer {
                        translationX = dragDelta.x
                        translationY = dragDelta.y
                        scaleX = 1.08f
                        scaleY = 1.08f
                        shadowElevation = 24f
                    }
            } else {
                Modifier.animateItem()
            }
            PadTile(
                pad = pad,
                showName = showNames,
                interactive = !arranging,
                wiggle = arranging && !dragging,
                playOnTouchDown = playOnTouchDown,
                haptics = haptics,
                progress = { progressOf(pad.id) },
                onPlay = { onPlay(pad) },
                onMenu = { onMenu(pad) },
                modifier = itemModifier,
            )
        }
    }
    }
}

private val Gap = 10.dp
private val MinTile = 96.dp

/** [padH] and [padTop] center the block of pads when they all fit on screen. */
private class GridLayout(val columns: Int, val padH: Dp = 0.dp, val padTop: Dp = 0.dp)

/**
 * Pads are always square. When every pad fits on screen, they're as big as possible (the
 * column count that gives the largest squares) and centered. Otherwise the grid scrolls.
 */
private fun fitLayout(count: Int, fixedColumns: Int, width: Dp, height: Dp): GridLayout {
    val maxColumns = if (fixedColumns > 0) fixedColumns else max(1, ((width + Gap) / (MinTile + Gap)).toInt())
    if (count == 0) return GridLayout(maxColumns)
    val candidates = if (fixedColumns > 0) listOf(fixedColumns) else (1..maxColumns).toList()
    var best: GridLayout? = null
    var bestSide = 0.dp
    for (c in candidates) {
        val rows = (count + c - 1) / c
        val tileW = (width - Gap * (c - 1)) / c
        val tileH = (height - Gap * (rows - 1)) / rows
        val side = floor(minOf(tileW, tileH).value).dp
        if (side < MinTile * 0.8f || side <= bestSide) continue
        bestSide = side
        best = GridLayout(
            columns = c,
            padH = ((width - side * c - Gap * (c - 1)) / 2).coerceAtLeast(0.dp),
            padTop = ((height - side * rows - Gap * (rows - 1)) / 2).coerceAtLeast(0.dp),
        )
    }
    return best ?: GridLayout(maxColumns)
}

@Composable
fun PadTile(
    pad: Pad,
    showName: Boolean,
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
    wiggle: Boolean = false,
    playOnTouchDown: Boolean = false,
    haptics: Boolean = true,
    progress: () -> Float? = { null },
    onPlay: () -> Unit = {},
    onMenu: () -> Unit = {},
) {
    val base = Color(pad.color)
    val fg = contentColorOn(base)
    val top = lerp(base, Color.White, 0.18f)
    val bottom = lerp(base, Color.Black, 0.12f)
    val shape = RoundedCornerShape(22.dp)
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (pressed) 0.92f else 1f, spring(dampingRatio = 0.5f, stiffness = 1500f), label = "press")
    val view = LocalView.current

    val play by rememberUpdatedState(onPlay)
    val menu by rememberUpdatedState(onMenu)
    val touchDown by rememberUpdatedState(playOnTouchDown)
    val buzz by rememberUpdatedState(haptics)

    val rotation = if (wiggle) {
        val t = rememberInfiniteTransition(label = "wiggle")
        val r by t.animateFloat(
            initialValue = -1.6f, targetValue = 1.6f,
            animationSpec = infiniteRepeatable(tween(130 + (pad.id.hashCode() and 31)), RepeatMode.Reverse),
            label = "wiggle",
        )
        r
    } else 0f

    val gestures = if (!interactive) Modifier else Modifier.pointerInput(Unit) {
        detectTapGestures(
            onPress = {
                pressed = true
                if (touchDown) {
                    if (buzz) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    play()
                }
                tryAwaitRelease()
                pressed = false
            },
            onTap = {
                if (!touchDown) {
                    if (buzz) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    play()
                }
            },
            onLongPress = {
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                menu()
            },
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .aspectRatio(1f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                rotationZ = rotation
            }
            .clip(shape)
            .background(Brush.verticalGradient(listOf(top, bottom)))
            .drawWithContent {
                drawContent()
                val p = progress()
                if (p != null) {
                    drawRect(Color.White.copy(alpha = 0.24f), size = Size(size.width * p, size.height))
                    val w = 3.dp.toPx()
                    drawRoundRect(
                        color = Color.White,
                        topLeft = Offset(w / 2, w / 2),
                        size = Size(size.width - w, size.height - w),
                        cornerRadius = CornerRadius(22.dp.toPx() - w / 2),
                        style = Stroke(width = w),
                    )
                }
            }
            .then(gestures),
    ) {
        val side = minOf(maxWidth, maxHeight)
        val emojiSize = with(LocalDensity.current) { (side * if (showName) 0.30f else 0.44f).toSp() }.value.coerceAtMost(110f).sp
        val nameSize = with(LocalDensity.current) { (side * 0.115f).toSp() }.value.coerceIn(10f, 22f).sp
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 8.dp),
        ) {
            Text(pad.emoji, fontSize = emojiSize, lineHeight = emojiSize, maxLines = 1)
            if (showName) {
                Text(
                    pad.name,
                    color = fg,
                    fontSize = nameSize,
                    lineHeight = nameSize * 1.15f,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        if (pad.loop) {
            Icon(
                Icons.Filled.Repeat, contentDescription = "Loops",
                tint = fg.copy(alpha = 0.85f),
                modifier = Modifier.align(Alignment.TopStart).padding(7.dp).size(16.dp),
            )
        }
        if (pad.favorite) {
            Icon(
                Icons.Filled.Star, contentDescription = "Favorite",
                tint = StarColor,
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(18.dp),
            )
        }
    }
}
