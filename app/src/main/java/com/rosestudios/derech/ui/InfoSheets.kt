package com.rosestudios.derech.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.GpsNotFixed
import androidx.compose.material.icons.filled.GpsOff
import androidx.compose.material.icons.filled.Height
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Satellite
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rosestudios.derech.BuildConfig
import com.rosestudios.derech.data.Emergency
import com.rosestudios.derech.data.Format
import com.rosestudios.derech.data.Place
import com.rosestudios.derech.ui.theme.GColors
import kotlinx.coroutines.delay

/** Long-press the blue dot: how good your position is, where it comes from, and handy actions. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GpsInfoSheet(vm: MainViewModel) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    val cs = MaterialTheme.colorScheme
    // Redraw every second so "updated 4 s ago" counts up
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() } }
    val f = vm.fix
    val sats = vm.satellites
    val ageS = f?.let { ((now - it.time) / 1000).coerceAtLeast(0) }

    val (statusIcon, statusColor, statusText) = when {
        !vm.locationOn -> Triple(Icons.Filled.GpsOff, GColors.TrafficRed, "Location is off")
        f == null -> Triple(Icons.Filled.GpsNotFixed, cs.onSurfaceVariant, "Looking for your position…")
        vm.locationStale -> Triple(Icons.Filled.GpsNotFixed, Color(0xFF9AA0A6), "No signal. Last position ${ago(ageS ?: 0)}")
        f.accuracyM <= 15 -> Triple(Icons.Filled.GpsFixed, GColors.Green, "Good signal")
        f.accuracyM <= 50 -> Triple(Icons.Filled.GpsFixed, GColors.Amber, "Fair signal")
        else -> Triple(Icons.Filled.GpsFixed, GColors.TrafficRed, "Weak signal")
    }

    ModalBottomSheet(onDismissRequest = { vm.showGpsInfo = false }, sheetState = state, containerColor = cs.surface) {
        Column(Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(statusColor.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                    Icon(statusIcon, null, tint = statusColor, modifier = Modifier.size(24.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Your location", style = MaterialTheme.typography.titleLarge)
                    Text(statusText, style = MaterialTheme.typography.bodyMedium, color = statusColor, fontWeight = FontWeight.Medium)
                }
            }
            if (f != null) {
                // Accuracy bar: full when within 5 m, empty at 100 m or worse
                val q = (1f - ((f.accuracyM - 5f) / 95f)).coerceIn(0.05f, 1f)
                Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                    Row {
                        Text("Accurate to about ${Format.distance(f.accuracyM.toDouble(), vm.miles)}", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    }
                    Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(6.dp).clip(CircleShape).background(cs.surfaceContainerHighest)) {
                        Box(Modifier.fillMaxWidth(q).height(6.dp).clip(CircleShape).background(statusColor))
                    }
                }
            }
            LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (f != null) {
                    item { ActionPill("Share", Icons.Filled.Share, filled = true) { sharePlace(ctx, Place("My location", f.geo)) } }
                    item { ActionPill("Copy", Icons.Filled.ContentCopy, filled = false) {
                        clip.setText(AnnotatedString("%.6f, %.6f".format(f.geo.lat, f.geo.lon))); vm.message = "Coordinates copied"
                    } }
                }
                item { ActionPill("Location settings", Icons.Filled.Settings, filled = false) { vm.openLocationSettings() } }
                item { ActionPill("Share location log", Icons.Filled.Share, filled = false) { vm.shareLocationLog() } }
            }
            Spacer(Modifier.height(10.dp)); ThinDivider()
            DetailRow(if (f?.source == "wifi" || f?.source == "network") Icons.Filled.Wifi else Icons.Filled.MyLocation,
                vm.locationSourceLabel(f), "Where the position comes from")
            DetailRow(Icons.Filled.Satellite,
                if (sats == null) "No satellite data" else "${sats.used} in use · ${sats.inView} in view",
                if (sats != null && sats.used < 4) "GPS needs 4 or more. Go outside or near a window" else "Satellites")
            if (ageS != null) DetailRow(Icons.Filled.Schedule, if (ageS < 2) "Just now" else "Updated ${ago(ageS)}", "Last update")
            if (f != null) {
                DetailRow(Icons.Filled.MyLocation, "%.6f, %.6f".format(f.geo.lat, f.geo.lon), Emergency.dms(f.geo))
                DetailRow(Icons.Filled.Tag, Emergency.plusCode(f.geo), "Plus code (works without an address)")
                f.altitudeM?.let { a -> DetailRow(Icons.Filled.Height, if (vm.miles) "${(a * 3.28084).toInt()} ft" else "${a.toInt()} m", "Height above sea level (GPS, rough)") }
                if (f.speedMps > 0.5f) DetailRow(Icons.Filled.Speed, "${(f.speedMps * if (vm.miles) 2.23694f else 3.6f).toInt()} ${if (vm.miles) "mph" else "km/h"}", "Speed")
            }
            val h = vm.heading
            DetailRow(Icons.Filled.Explore,
                if (h == null || !vm.tracker.hasCompass) (if (vm.tracker.hasCompass) "Compass not ready" else "No compass on this phone")
                else "${h.toInt()}° ${com.rosestudios.derech.data.Weather.compass(h.toDouble())}",
                if (vm.tracker.hasCompass) "Facing · if the beam is wide, move the phone in a figure 8" else null)
            if (vm.tracker.approximateOnly()) Surface(shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp), color = cs.errorContainer,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth()) {
                Text("Derech only has your approximate location, so GPS is off for it. Fix: Settings › Apps › Derech › Permissions › Location › turn on \"Use precise location\".",
                    style = MaterialTheme.typography.bodyMedium, color = cs.onErrorContainer, modifier = Modifier.padding(12.dp))
            }
            if (!vm.tracker.hasNetworkProvider())
                Text(
                    if (vm.wifiLocation) "This phone has no built-in Wi-Fi location, so Derech looks up nearby Wi-Fi on BeaconDB when GPS is weak."
                    else "Tip: turn on Wi-Fi location in Settings to find you faster indoors.",
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
        }
    }
}

private fun ago(s: Long): String = when {
    s < 60 -> "$s s ago"
    s < 3600 -> "${s / 60} min ago"
    s < 86400 -> "${s / 3600} h ago"
    else -> "${s / 86400} days ago"
}

/** What changed in this version. Shown once after an update, and from Settings > About. */
data class Change(val icon: ImageVector, val title: String, val text: String)

val whatsNew = listOf(
    Change(Icons.Filled.MyLocation, "Smarter blue dot", "Turns grey when there's no GPS signal. Press and hold it for GPS details: accuracy, satellites, coordinates and plus code."),
    Change(Icons.Filled.Wifi, "Wi-Fi helps find you", "Uses the phone's own Wi-Fi location, and BeaconDB on phones without it, so you're found faster indoors."),
    Change(Icons.Filled.Explore, "Re-centre that fits", "Centres on you in the part of the map you can see, and moves back when you close a card."),
    Change(Icons.Filled.Explore, "Tidier map", "The walk / drive switch is gone. All the category chips are in one row, and footpaths and marked hiking trails show on the map."),
    Change(Icons.Filled.NewReleases, "Drag every card", "Place cards, lists, directions and navigation: drag up to see more, drag down to close."),
    Change(Icons.Filled.GpsFixed, "Google-style routes", "Thicker blue route lines with a dark edge, time bubbles on each route, and the line behind you disappears as you go."),
    Change(Icons.Filled.Speed, "Smooth navigation", "The arrow glides along the road between GPS updates."),
    Change(Icons.Filled.Search, "Search fixed", "If one search server is down, another is used. Real errors are shown instead of nothing."),
    Change(Icons.Filled.MyLocation, "Location and navigation fixes", "GPS is no longer ignored on phones that time-stamp it oddly, a bad GPS reading can't throw the arrow to the end of the route or end the trip early, and navigation keeps going with the screen off."),
    Change(Icons.Filled.Public, "World map with no signal", "A 40 MB map of the whole world: every country, its cities and main roads. Offered when you start Derech, or in Offline areas."),
    Change(Icons.Filled.Download, "Smarter area downloads", "Areas you already have show greyed out when you pick a new one, your blue dot starts in the middle of the box, and areas in the same region share their directions, so nothing downloads twice."),
    Change(Icons.Filled.Explore, "3D button", "Tilt the map with the 3D button, and it goes flat again when you leave directions."),
    Change(Icons.Filled.Download, "Much smaller app", "Derech is now about 11 MB. Offline directions are a separate download: turn them on in Offline areas when you want them."),
    Change(Icons.Filled.Download, "Download any area, your way", "Search for a town, then drag the corners of the box to choose exactly what to save, and name it."),
    Change(Icons.Filled.RecordVoiceOver, "Tidier voice list", "Repeated voices are merged and grouped by accent, with a play button to hear each one."),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhatsNewSheet(vm: MainViewModel) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    val cs = MaterialTheme.colorScheme
    ModalBottomSheet(onDismissRequest = { vm.showWhatsNew = false }, sheetState = state, containerColor = cs.surface) {
        Column(Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
            Text("What's new in Derech ${BuildConfig.VERSION_NAME.substringBefore('-')}", style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 20.dp))
            Text("by RFKosher", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp))
            Spacer(Modifier.height(8.dp))
            whatsNew.forEach { c ->
                Row(Modifier.padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.Top) {
                    Box(Modifier.size(40.dp).clip(CircleShape).background(cs.primaryContainer), contentAlignment = Alignment.Center) {
                        Icon(c.icon, null, tint = cs.onPrimaryContainer, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(c.title, style = MaterialTheme.typography.titleMedium)
                        Text(c.text, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { vm.showWhatsNew = false }) { Text("Got it") }
            }
        }
    }
}

/** "Update available" dialog, Google Play style. */
@Composable
fun UpdateDialog(vm: MainViewModel) {
    val u = vm.update ?: return
    val prog = vm.updateProgress
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { if (prog == null) vm.showUpdate = false },
        icon = { Icon(Icons.Filled.SystemUpdate, null) },
        title = { Text("Update available") },
        text = {
            Column {
                Text("Derech ${u.versionName} (build ${u.versionCode}) is ready. You have build ${vm.updater.currentCode}.")
                if (u.notes.isNotBlank()) Text(u.notes, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                if (prog != null) androidx.compose.material3.LinearProgressIndicator(progress = { prog }, modifier = Modifier.fillMaxWidth().padding(top = 14.dp))
                Text("Your saved places and downloaded areas are kept.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = { TextButton(onClick = { vm.installUpdate() }, enabled = prog == null) { Text(if (prog == null) "Update" else "Downloading…") } },
        dismissButton = { if (prog == null) TextButton(onClick = { vm.showUpdate = false }) { Text("Later") } },
    )
}

/** First start: offer what makes Derech work with no signal. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupSheet(vm: MainViewModel) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val cs = MaterialTheme.colorScheme
    var directions by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(!vm.engineInstalled) }
    var world by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(!vm.worldInstalled) }
    ModalBottomSheet(onDismissRequest = { vm.finishSetup(false, false) }, sheetState = state, containerColor = cs.surface) {
        Column(Modifier.navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 16.dp)) {
            Text("Get ready for no signal", style = MaterialTheme.typography.titleLarge)
            Text("Optional downloads. You can add or remove them later in Offline areas.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            SetupChoice(Icons.Filled.Directions, "Offline directions", "Plan routes with no signal in the areas you download · 33 MB",
                directions, vm.engineInstalled) { directions = it }
            SetupChoice(Icons.Filled.Public, "World map", "Every country, its cities and main roads, with no signal · about 40 MB",
                world, vm.worldInstalled) { world = it }
            Text("Use Wi-Fi if you can.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { vm.finishSetup(false, false) }) { Text("Not now") }
                Spacer(Modifier.width(8.dp))
                ActionPill("Download", Icons.Filled.Download, filled = true) { vm.finishSetup(directions, world) }
            }
        }
    }
}

@Composable
private fun SetupChoice(icon: ImageVector, title: String, text: String, checked: Boolean, done: Boolean, onChange: (Boolean) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(onClick = { if (!done) onChange(!checked) }, shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
        color = if (checked && !done) cs.primaryContainer else cs.surfaceContainerHigh, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = cs.primary, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(if (done) "Already on this phone" else text, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            if (done) Icon(Icons.Filled.CheckCircle, null, tint = GColors.Green)
            else androidx.compose.material3.Checkbox(checked = checked, onCheckedChange = onChange)
        }
    }
}
