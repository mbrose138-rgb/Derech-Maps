package com.rosestudios.derech.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rosestudios.derech.data.PackRegion
import com.rosestudios.derech.ui.theme.GColors
import kotlinx.coroutines.delay

private fun mb(bytes: Long): String = when {
    bytes >= 1_000_000_000 -> "%.1f GB".format(bytes / 1e9)
    bytes >= 1_000_000 -> "${bytes / 1_000_000} MB"
    else -> "${(bytes / 1000).coerceAtLeast(1)} KB"
}

private fun partLabel(p: String) = when (p) {
    "map" -> "Map"
    "search" -> "Search"
    "routing" -> "Routes"
    "transit" -> "Bus and train times"
    else -> p.replaceFirstChar { it.uppercase() }
}

private fun partNote(p: String) = when (p) {
    "map" -> "See the map with no signal"
    "search" -> "Find places and addresses offline"
    "routing" -> "Car, walk and bike directions with no signal"
    "transit" -> "Timetables for offline journeys"
    else -> ""
}

/** Download areas for use without internet, and manage what's on the phone. */
@Composable
fun OfflineScreen(vm: MainViewModel) {
    val cs = MaterialTheme.colorScheme
    // Keep progress bars moving while this screen is open
    LaunchedEffect(Unit) { while (true) { delay(1000); vm.refreshPackStates() } }
    Surface(color = cs.background, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.statusBarsPadding().navigationBarsPadding(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
                    IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    Text("Offline areas", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    if (vm.manifestLoading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else IconButton(onClick = { vm.loadManifest() }) { Icon(Icons.Filled.Refresh, "Refresh") }
                }
            }
            item { SwitchRow(Icons.Filled.CloudOff, "Fully offline", "Use only downloaded areas. No internet at all", vm.fullyOffline) { vm.setFullyOfflinePref(it) } }
            item { SwitchRow(Icons.Filled.Map, "Use downloaded maps", "Faster and saves data, even when online", vm.useDownloaded) { vm.setUseDownloadedPref(it) } }
            item { SwitchRow(Icons.Filled.SignalCellularAlt, "Download over mobile data", "Off: downloads wait for Wi-Fi", vm.allowMobileData) { vm.setAllowMobileDataPref(it) } }
            item {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Storage, null, tint = cs.primary, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(20.dp))
                    Text("Using ${mb(vm.offlineUsedBytes)} on this phone", style = MaterialTheme.typography.bodyLarge)
                }
            }
            item { SectionTitle("Offline directions") }
            item { EngineCard(vm) }
            item { SectionTitle("World map") }
            item { WorldCard(vm) }
            item { SectionTitle("Download any area") }
            item { AnyAreaCard(vm) }
            items(vm.customAreas, key = { it.id }) { r -> CustomAreaRow(vm, r) }
            vm.manifestError?.let { e -> item { Text(e, color = cs.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp)) } }
            val m = vm.manifest
            if (m == null && !vm.manifestLoading && vm.manifestError == null) item {
                Text("No areas yet. They appear after the weekly pack build has run once.", style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant, modifier = Modifier.padding(16.dp))
            }
            if (m != null) {
                item { SectionTitle("Areas (updated ${m.updated})") }
                items(m.regions, key = { it.id }) { r -> RegionCard(vm, r) }
                item {
                    Text("Areas are built every week on GitHub. To add your area, add it to packs/regions.json in the Derech-Maps repo and run \"Build offline packs\" in Actions.",
                        style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(16.dp))
                }
            }
        }
    }
}

@Composable
private fun RegionCard(vm: MainViewModel, r: PackRegion) {
    val cs = MaterialTheme.colorScheme
    val states = r.parts.associate { it.part to vm.packStates[it.file] }
    val installed = r.parts.filter { states[it.part]?.installed == true }
    val downloading = r.parts.filter { states[it.part]?.downloading == true }
    var chosen by remember(r.id) { mutableStateOf(r.parts.map { it.part }.toSet()) }
    val here = vm.fix?.geo?.let { r.contains(it) } == true
    Surface(shape = RoundedCornerShape(16.dp), color = cs.surfaceContainerHigh, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(r.name, style = MaterialTheme.typography.titleMedium)
                    Text(listOfNotNull(mb(r.totalSize), if (here) "You're here" else null, if (r.totalSize > 3_000_000_000) "Large: use Wi-Fi" else null).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
                if (installed.size == r.parts.size) Icon(Icons.Filled.CheckCircle, "Downloaded", tint = GColors.Green)
            }
            Spacer(Modifier.height(6.dp))
            r.parts.forEach { p ->
                val st = states[p.part]
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (st?.installed == true) Icon(Icons.Filled.CheckCircle, null, tint = GColors.Green, modifier = Modifier.padding(12.dp).size(20.dp))
                    else Checkbox(p.part in chosen, { on -> chosen = if (on) chosen + p.part else chosen - p.part }, enabled = st?.downloading != true)
                    Column(Modifier.weight(1f)) {
                        Text("${partLabel(p.part)} · ${mb(p.size)}", style = MaterialTheme.typography.bodyMedium)
                        Text(partNote(p.part), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                        if (st?.downloading == true) {
                            val frac = if (st.total > 0) (st.bytes.toFloat() / st.total) else 0f
                            LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                            Text(if (st.needsJoin) "Putting the pieces together…" else "${mb(st.bytes)} of ${mb(if (st.total > 0) st.total else p.size)}",
                                style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                        }
                        if (st?.failed == true) Text("Download failed, try again", style = MaterialTheme.typography.labelSmall, color = cs.error)
                    }
                    if (st?.downloading == true) TextButton(onClick = { vm.cancelPart(p) }) { Text("Cancel") }
                }
            }
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val toGet = r.parts.filter { it.part in chosen && states[it.part]?.installed != true && states[it.part]?.downloading != true }
                if (toGet.isNotEmpty()) ActionPill("Download ${mb(toGet.sumOf { it.size })}", Icons.Filled.Download, filled = true) {
                    vm.downloadRegion(r, toGet.map { it.part }.toSet())
                }
                if (installed.isNotEmpty() || downloading.isNotEmpty()) Surface(onClick = { vm.deleteRegion(r) }, shape = PillShape, color = cs.surface,
                    contentColor = cs.error, border = BorderStroke(1.dp, cs.outlineVariant), modifier = Modifier.height(36.dp)) {
                    Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) { Text("Delete", style = MaterialTheme.typography.labelLarge) }
                }
            }
        }
    }
}

/** The whole world down to country level, for zooming out with no signal. */
@Composable
private fun WorldCard(vm: MainViewModel) {
    val cs = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(16.dp), color = cs.surfaceContainerHigh, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            val p = vm.worldProgress
            when {
                vm.worldInstalled -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.CheckCircle, null, tint = GColors.Green, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("World map is on", style = MaterialTheme.typography.titleSmall)
                        Text("Every country, its cities and main roads, with no signal", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                    TextButton(onClick = { vm.removeWorld() }) { Text("Remove", color = cs.error) }
                }
                p != null -> {
                    Text("Downloading the world map…", style = MaterialTheme.typography.titleSmall)
                    LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                }
                else -> {
                    Text("See the whole world, every country, its cities and main roads, even with no signal. About 40 MB, updated weekly.",
                        style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                    Spacer(Modifier.height(10.dp))
                    ActionPill("Download world map", Icons.Filled.Download, filled = true) { vm.downloadWorld() }
                }
            }
        }
    }
}

/** The directions engine: a separate download so the app itself stays small. */
@Composable
private fun EngineCard(vm: MainViewModel) {
    val cs = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(16.dp), color = cs.surfaceContainerHigh, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            val p = vm.engineProgress
            when {
                vm.engineInstalled -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.CheckCircle, null, tint = GColors.Green, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Offline directions are on", style = MaterialTheme.typography.titleSmall)
                        Text("Routes are planned on the phone in areas with a routes pack · ${mb(vm.engine.sizeBytes)}",
                            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                    TextButton(onClick = { vm.removeEngine() }) { Text("Remove", color = cs.error) }
                }
                p != null -> {
                    Text("Downloading offline directions…", style = MaterialTheme.typography.titleSmall)
                    LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                }
                else -> {
                    Text("Plan driving, walking and cycling routes with no signal. Needs a one-off ${vm.engine.downloadMb} MB download, plus a routes pack for your area below.",
                        style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                    Spacer(Modifier.height(10.dp))
                    ActionPill("Turn on offline directions", Icons.Filled.Download, filled = true) { vm.downloadEngine() }
                }
            }
        }
    }
}

/** Pick any box on the map: map and search from the online map tiles. Routes still need an area pack. */
@Composable
private fun AnyAreaCard(vm: MainViewModel) {
    val cs = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(16.dp), color = cs.surfaceContainerHigh, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            val job = vm.areaJob
            if (job == null) {
                Text("Choose any place on the map, up to about 90 km across. You get the map and search for it. For directions without signal, also download the area pack below.",
                    style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                ActionPill("Choose on map", Icons.Filled.CropFree, filled = true) { vm.startAreaPick() }
            } else {
                Text(job.name, style = MaterialTheme.typography.titleMedium)
                if (job.error != null) {
                    Text(job.error, style = MaterialTheme.typography.bodySmall, color = cs.error)
                    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionPill("Try again", Icons.Filled.Refresh, filled = true) { vm.cancelAreaJob(); vm.startAreaPick() }
                        TextButton(onClick = { vm.cancelAreaJob() }) { Text("Dismiss") }
                    }
                } else {
                    val frac = if (job.total > 0) job.done.toFloat() / job.total else 0f
                    LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(when {
                            job.routes -> "Adding offline directions… ${job.done}% · ${mb(job.bytes)}"
                            job.done >= job.total && job.total > 0 -> "Building search…"
                            else -> "Map ${(frac * 100).toInt()}% · ${mb(job.bytes)} · keep Derech open"
                        },
                            style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f))
                        TextButton(onClick = { vm.cancelAreaJob() }) { Text("Cancel") }
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomAreaRow(vm: MainViewModel, r: PackRegion) {
    val cs = MaterialTheme.colorScheme
    val here = vm.fix?.geo?.let { r.contains(it) } == true
    Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.CheckCircle, null, tint = GColors.Green, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(r.name, style = MaterialTheme.typography.bodyLarge)
            Text(listOfNotNull("Map and search", mb(r.totalSize), if (here) "You're here" else null).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
        TextButton(onClick = { vm.deleteCustomArea(r) }) { Text("Delete", color = cs.error) }
    }
}
