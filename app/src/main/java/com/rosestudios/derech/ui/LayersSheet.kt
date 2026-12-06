package com.rosestudios.derech.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Traffic
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.filled.Hiking
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.rosestudios.derech.data.AppMode
import com.rosestudios.derech.data.MapDarkMode

/** Google's "Map details" sheet: tiles you tap to turn layers on and off. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LayersSheet(vm: MainViewModel, systemDark: Boolean) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = { vm.showLayers = false }, sheetState = state, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
            Text("Map details", style = MaterialTheme.typography.titleLarge)
            Text(if (vm.mode == AppMode.DRIVING) "Driving mode" else "Walking mode", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LayerTile(Icons.Filled.Traffic, "Traffic", vm.trafficOn, Modifier.weight(1f)) { vm.setTraffic(!vm.trafficOn) }
                LayerTile(Icons.Filled.ViewInAr, "3D buildings", vm.buildings3d, Modifier.weight(1f)) { vm.set3d(!vm.buildings3d) }
                LayerTile(Icons.Filled.Hiking, "Hiking trails", vm.hikingTrails, Modifier.weight(1f)) { vm.setHiking(!vm.hikingTrails) }
            }
            if (vm.tomtomKey.isBlank()) Text("Live traffic needs a free TomTom key. Add it in Settings.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            androidx.compose.material3.TextButton(onClick = { vm.showLayers = false; vm.openOffline() }, modifier = Modifier.padding(top = 6.dp)) {
                Text("Offline areas…")
            }
            Spacer(Modifier.height(12.dp))
            Text("Map colours", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LayerTile(Icons.Filled.BrightnessAuto, "Automatic", vm.mapDarkMode == MapDarkMode.WITH_THEME, Modifier.weight(1f)) { vm.setMapDark(MapDarkMode.WITH_THEME); vm.updateMapDark(systemDark) }
                LayerTile(Icons.Filled.LightMode, "Light", vm.mapDarkMode == MapDarkMode.ALWAYS_LIGHT, Modifier.weight(1f)) { vm.setMapDark(MapDarkMode.ALWAYS_LIGHT); vm.updateMapDark(systemDark) }
                LayerTile(Icons.Filled.DarkMode, "Dark", vm.mapDarkMode == MapDarkMode.ALWAYS_DARK, Modifier.weight(1f)) { vm.setMapDark(MapDarkMode.ALWAYS_DARK); vm.updateMapDark(systemDark) }
            }
        }
    }
}

@Composable
private fun LayerTile(icon: ImageVector, label: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(onClick = onClick, shape = RoundedCornerShape(14.dp), color = if (on) cs.primaryContainer else cs.surfaceContainerHigh,
            border = if (on) BorderStroke(2.dp, cs.primary) else null, modifier = Modifier.fillMaxWidth().height(56.dp)) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, null, tint = if (on) cs.onPrimaryContainer else cs.onSurfaceVariant, modifier = Modifier.size(26.dp)) }
        }
        Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, color = if (on) cs.primary else cs.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
    }
}
