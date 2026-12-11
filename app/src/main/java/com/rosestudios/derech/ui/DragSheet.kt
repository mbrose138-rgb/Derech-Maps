package com.rosestudios.derech.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

val SheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

/**
 * Google-style bottom sheet: drag (or flick) up to expand, down to shrink, and down again to close.
 * Lists inside it scroll normally; once a list is at the top, pulling further down moves the sheet.
 *
 * [peek] is the most it may take up when not expanded and [full] when expanded (fractions of the
 * screen height). [onDismiss] null means the sheet can't be closed by dragging (it just shrinks).
 * [onExpandedChange] null means the sheet has only one size.
 */
@Composable
fun DragSheet(
    expanded: Boolean,
    onExpandedChange: ((Boolean) -> Unit)?,
    onDismiss: (() -> Unit)?,
    modifier: Modifier = Modifier,
    peek: Float = 0.5f,
    full: Float = 0.85f,
    elevation: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    val screenH = LocalConfiguration.current.screenHeightDp
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }      // how far the sheet has been pulled down (px)
    val upPull = remember { floatArrayOf(0f) }    // how far it has been pushed up in this drag (px)
    val canExpand = onExpandedChange != null
    val expandedNow by rememberUpdatedState(expanded)
    val onExp by rememberUpdatedState(onExpandedChange)
    val onDis by rememberUpdatedState(onDismiss)
    val threshold = with(density) { 72.dp.toPx() }
    val maxH by animateDpAsState(
        (screenH * (if (expanded && canExpand) full else peek)).dp,
        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow), label = "sheetHeight",
    )

    fun drag(dy: Float) {
        if (dy < 0 && offset.value <= 0f) { upPull[0] += -dy; return }
        scope.launch { offset.snapTo((offset.value + dy).coerceAtLeast(0f)) }
    }

    fun settle(velocityY: Float) {
        val pulledDown = offset.value
        val pushedUp = upPull[0]
        upPull[0] = 0f
        scope.launch {
            when {
                // Up: expand
                (pushedUp > threshold * 0.6f || velocityY < -1200f) && pulledDown < threshold && canExpand && !expandedNow -> {
                    onExp?.invoke(true); offset.animateTo(0f)
                }
                // Down far or fast: shrink if expanded, else close
                pulledDown > threshold || (velocityY > 1400f && pulledDown > 4f) -> {
                    if (expandedNow && canExpand) { onExp?.invoke(false); offset.animateTo(0f) }
                    else if (onDis != null) { offset.animateTo(with(density) { (screenH * peek).dp.toPx() }); onDis?.invoke(); offset.snapTo(0f) }
                    else offset.animateTo(0f)
                }
                else -> offset.animateTo(0f)
            }
        }
    }

    // Lets lists inside the sheet hand over the drag once they can't scroll any further
    val nested = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                // Pushing back up while the sheet is pulled down: move the sheet first
                if (available.y < 0 && offset.value > 0f) {
                    val use = maxOf(available.y, -offset.value)
                    drag(use); return Offset(0f, use)
                }
                // Swiping up on a small sheet: grow it before scrolling its list
                if (available.y < 0 && canExpand && !expandedNow) { drag(available.y); return Offset(0f, available.y) }
                return Offset.Zero
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0) { drag(available.y); return Offset(0f, available.y) }
                return Offset.Zero
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (offset.value > 0f || upPull[0] > 0f) { settle(available.y); return available }
                return Velocity.Zero
            }
        }
    }

    Surface(
        shape = SheetShape, color = MaterialTheme.colorScheme.surface, shadowElevation = elevation,
        modifier = modifier.fillMaxWidth()
            .offset { IntOffset(0, offset.value.roundToInt()) }
            .nestedScroll(nested)
            .draggable(
                orientation = Orientation.Vertical,
                state = rememberDraggableState { dy -> drag(dy) },
                onDragStopped = { v -> settle(v) },
            ),
    ) {
        Column(Modifier.navigationBarsPadding().heightIn(max = maxH)) {
            SheetHandle(Modifier.then(if (canExpand) Modifier.clickableNoRipple { onExp?.invoke(!expandedNow) } else Modifier))
            content()
        }
    }
}

/** Click without the grey ripple (used on the sheet handle). */
@Composable
fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier = this.clickable(
    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
    indication = null, onClick = onClick,
)
