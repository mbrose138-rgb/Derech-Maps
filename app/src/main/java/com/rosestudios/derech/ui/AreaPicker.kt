package com.rosestudios.derech.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.rosestudios.derech.data.AreaDownloader
import kotlin.math.roundToInt

/**
 * Choosing an area to download, like Google's "Select your own map": search for a place or move
 * the map, then drag the blue box's corners to cover exactly what you want. Outside the box is dimmed.
 * The map can still be moved and zoomed inside and around the box.
 */
@Composable
fun BoxScope.AreaPicker(vm: MainViewModel) {
    val cs = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val minSide = with(density) { 90.dp.toPx() }
    val handleR = with(density) { 14.dp.toPx() }
    var screen by remember { mutableStateOf(Size.Zero) }
    var box by remember { mutableStateOf<Rect?>(null) }
    var name by rememberSaveable { mutableStateOf("") }

    // Start with a box in the middle of the free space
    LaunchedEffect(screen) {
        if (box == null && screen.width > 0) with(density) {
            box = Rect(28.dp.toPx(), 170.dp.toPx() + 24.dp.toPx(), screen.width - 28.dp.toPx(), screen.height - 300.dp.toPx())
        }
    }
    // Once: your blue dot in the middle of the box
    var centred by remember { mutableStateOf(false) }
    LaunchedEffect(box) {
        val b = box
        if (!centred && b != null) { centred = true; vm.centreAreaPicker(b.top.roundToInt(), (screen.height - b.bottom).roundToInt()) }
    }
    // Measure the box on the map whenever it changes or the map stops moving
    LaunchedEffect(box) { box?.let { vm.updatePickBox(it.left, it.top, it.right, it.bottom) } }
    DisposableEffect(Unit) {
        vm.onAreaCameraIdle = { box?.let { vm.updatePickBox(it.left, it.top, it.right, it.bottom) } }
        onDispose { vm.onAreaCameraIdle = null }
    }

    // Dimmed surroundings and the blue frame (no touch handling, so the map underneath still moves)
    Canvas(Modifier.fillMaxSize().onSizeChanged { screen = Size(it.width.toFloat(), it.height.toFloat()) }) {
        val b = box ?: return@Canvas
        clipRect(b.left, b.top, b.right, b.bottom, clipOp = ClipOp.Difference) { drawRect(Color.Black.copy(alpha = 0.42f)) }
        drawRect(Color(0xFF1A73E8), topLeft = b.topLeft, size = b.size, style = Stroke(width = 3.dp.toPx()))
    }

    // Corner handles: drag to resize
    box?.let { b ->
        listOf(0, 1, 2, 3).forEach { corner ->
            val c = when (corner) { 0 -> b.topLeft; 1 -> b.topRight; 2 -> b.bottomLeft; else -> b.bottomRight }
            Box(
                Modifier.offset { IntOffset((c.x - handleR * 1.6f).roundToInt(), (c.y - handleR * 1.6f).roundToInt()) }
                    .size(with(density) { (handleR * 3.2f).toDp() })
                    .pointerInput(corner) {
                        detectDragGestures { change, drag ->
                            change.consume()
                            val cur = box ?: return@detectDragGestures
                            val maxB = screen.height - with(density) { 230.dp.toPx() }
                            val minT = with(density) { 150.dp.toPx() }
                            box = when (corner) {
                                0 -> cur.copy(left = (cur.left + drag.x).coerceIn(0f, cur.right - minSide), top = (cur.top + drag.y).coerceIn(minT, cur.bottom - minSide))
                                1 -> cur.copy(right = (cur.right + drag.x).coerceIn(cur.left + minSide, screen.width), top = (cur.top + drag.y).coerceIn(minT, cur.bottom - minSide))
                                2 -> cur.copy(left = (cur.left + drag.x).coerceIn(0f, cur.right - minSide), bottom = (cur.bottom + drag.y).coerceIn(cur.top + minSide, maxB))
                                else -> cur.copy(right = (cur.right + drag.x).coerceIn(cur.left + minSide, screen.width), bottom = (cur.bottom + drag.y).coerceIn(cur.top + minSide, maxB))
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(with(density) { (handleR * 2).toDp() }).background(Color.White, CircleShape)
                    .border(3.dp, Color(0xFF1A73E8), CircleShape))
            }
        }
    }

    // Top: back and search for a place
    Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth()) {
        Surface(onClick = { vm.searchForArea() }, shape = PillShape, color = cs.surface, shadowElevation = 4.dp, modifier = Modifier.fillMaxWidth().height(48.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.cancelAreaPick() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                Text("Search for a town or place", style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f))
                Icon(Icons.Filled.Search, null, tint = cs.onSurfaceVariant, modifier = Modifier.padding(end = 16.dp).size(22.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Surface(shape = PillShape, color = cs.inverseSurface, contentColor = cs.inverseOnSurface, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("Drag the corners. Move or zoom the map to fit", style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
        }
    }

    // Bottom: size, name, download
    DragSheet(expanded = false, onExpandedChange = null, onDismiss = { vm.cancelAreaPick() },
        modifier = Modifier.align(Alignment.BottomCenter), peek = 0.6f, elevation = 16.dp) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp)) {
            val pb = vm.pickBox
            val tiles = pb?.let { AreaDownloader.tileCount(it) } ?: 0
            val tooBig = tiles > AreaDownloader.MAX_TILES
            Text("Download this area?", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(2.dp))
            // Already on the phone?
            val inside = pb?.let { b -> vm.downloadedBoxes.firstOrNull { (_, d) -> b[0] >= d[0] && b[1] >= d[1] && b[2] <= d[2] && b[3] <= d[3] } }
            val overlaps = pb != null && inside == null && vm.downloadedBoxes.any { (_, d) -> pb[0] < d[2] && d[0] < pb[2] && pb[1] < d[3] && d[1] < pb[3] }
            if (inside != null || overlaps) Surface(shape = RoundedCornerShape(10.dp), color = cs.surfaceContainerHighest, modifier = Modifier.padding(vertical = 6.dp)) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.CheckCircle, null, tint = cs.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (inside != null) "Already downloaded in ${inside.first}" else "The grey part is already downloaded",
                        style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                }
            }
            Text(
                when {
                    pb == null -> "Move the map a little to measure the area"
                    tooBig -> "Too big. Make the box smaller or zoom in, or download a whole area pack instead"
                    else -> "About ${mbText(AreaDownloader.estimateBytes(pb))} · ${sizeText(pb, vm.miles)} · map and search, plus offline directions for the region around it"
                },
                style = MaterialTheme.typography.bodyMedium, color = if (tooBig) cs.error else cs.onSurfaceVariant,
            )
            OutlinedTextField(
                value = name, onValueChange = { name = it.take(40) }, singleLine = true,
                label = { Text("Name (optional)") }, placeholder = { Text("Named after the place") },
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            )
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { vm.cancelAreaPick() }) { Text("Cancel") }
                Spacer(Modifier.weight(1f))
                if (pb != null && !tooBig) ActionPill("Download", Icons.Filled.Download, filled = true) { vm.confirmArea(name) }
            }
        }
    }
}

private fun mbText(b: Long): String = if (b >= 1_000_000_000) "%.1f GB".format(b / 1e9) else "${(b / 1_000_000).coerceAtLeast(1)} MB"

/** "12 × 8 km" for the chosen box. */
private fun sizeText(b: DoubleArray, miles: Boolean): String {
    val midLat = (b[1] + b[3]) / 2
    val w = com.rosestudios.derech.data.Geo(midLat, b[0]).distanceTo(com.rosestudios.derech.data.Geo(midLat, b[2]))
    val h = com.rosestudios.derech.data.Geo(b[1], b[0]).distanceTo(com.rosestudios.derech.data.Geo(b[3], b[0]))
    val f = if (miles) 1609.344 else 1000.0
    val unit = if (miles) "miles" else "km"
    fun n(m: Double) = if (m / f < 10) "%.1f".format(m / f) else "${(m / f).roundToInt()}"
    return "${n(w)} × ${n(h)} $unit"
}
