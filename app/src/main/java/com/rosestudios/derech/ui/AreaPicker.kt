package com.rosestudios.derech.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rosestudios.derech.data.AreaDownloader

/** Shown over the map while choosing an area to download: everything on screen gets saved. */
@Composable
fun BoxScope.AreaPicker(vm: MainViewModel) {
    val cs = MaterialTheme.colorScheme
    // Frame round the whole map so it's clear the visible area is what's saved
    Box(Modifier.fillMaxSize().padding(6.dp).border(BorderStroke(3.dp, cs.primary), RoundedCornerShape(20.dp)))
    Surface(shape = RoundedCornerShape(24.dp), color = cs.surface, shadowElevation = 6.dp,
        modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(16.dp).fillMaxWidth()) {
        Text("Move and zoom the map so the area you want fills the screen", style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp))
    }
    Surface(shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), color = cs.surface, shadowElevation = 16.dp,
        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
        Column(Modifier.navigationBarsPadding().padding(20.dp)) {
            val box = vm.pickBox
            val tiles = box?.let { AreaDownloader.tileCount(it) } ?: 0
            val tooBig = tiles > AreaDownloader.MAX_TILES
            Text("Download this area", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(4.dp))
            Text(
                when {
                    box == null -> "Move the map a little to measure the area"
                    tooBig -> "Too big. Zoom in, or download a whole area pack instead"
                    else -> "About ${mbText(AreaDownloader.estimateBytes(box))} · map and search · routes need an area pack"
                },
                style = MaterialTheme.typography.bodyMedium, color = if (tooBig) cs.error else cs.onSurfaceVariant,
            )
            Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { vm.cancelAreaPick() }) { Text("Cancel") }
                Spacer(Modifier.weight(1f))
                if (box != null && !tooBig) ActionPill("Download", Icons.Filled.Download, filled = true) { vm.confirmArea() }
            }
        }
    }
}

private fun mbText(b: Long): String = if (b >= 1_000_000_000) "%.1f GB".format(b / 1e9) else "${(b / 1_000_000).coerceAtLeast(1)} MB"
