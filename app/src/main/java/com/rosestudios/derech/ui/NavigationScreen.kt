package com.rosestudios.derech.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Traffic
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosestudios.derech.data.AppMode
import com.rosestudios.derech.data.Format
import com.rosestudios.derech.data.TravelMode
import com.rosestudios.derech.data.Transit
import com.rosestudios.derech.ui.theme.GColors

/**
 * Turn-by-turn screen. Driving: big green Google banner, large text, traffic button.
 * Walking: lighter banner and smaller panel so more of the map shows.
 */
@Composable
fun BoxScope.NavigationScreen(vm: MainViewModel) {
    if (vm.travelMode == TravelMode.TRANSIT) { TransitNavigation(vm); return }
    val p = vm.progress
    val driving = vm.travelMode == TravelMode.DRIVE
    val next = p?.next
    val bannerColor = if (driving) GColors.NavGreen else GColors.Blue

    // ---- next-turn banner ----
    Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(8.dp).fillMaxWidth()) {
        Surface(color = bannerColor, contentColor = Color.White, shape = RoundedCornerShape(16.dp), shadowElevation = 6.dp, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = if (driving) 14.dp else 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(next?.let { maneuverIcon(it.type) } ?: Icons.Filled.Navigation, null, modifier = Modifier.size(if (driving) 44.dp else 34.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (p == null) "Starting…" else Format.distance(p.distanceToNextM, vm.miles),
                        fontSize = if (driving) 26.sp else 20.sp, fontWeight = FontWeight.Medium,
                    )
                    Text(
                        next?.let { it.street.ifBlank { it.instruction } } ?: (vm.destination?.name ?: ""),
                        fontSize = if (driving) 17.sp else 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        vm.zoneAheadM?.let { d ->
            Surface(color = GColors.TrafficRed, contentColor = Color.White, shape = RoundedCornerShape(12.dp), modifier = Modifier.padding(top = 6.dp)) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Warning, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp))
                    Text("${vm.zoneHit?.zone?.name ?: "Zone"} in ${Format.distance(d, vm.miles)}", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        p?.after?.let { a ->
            Surface(color = if (driving) GColors.NavGreenDark else Color(0xFF1558B0), contentColor = Color.White,
                shape = RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp), modifier = Modifier.padding(start = 12.dp)) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Then", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.width(6.dp))
                    Icon(maneuverIcon(a.type), null, modifier = Modifier.size(18.dp))
                }
            }
        }
    }

    // ---- right side buttons ----
    Column(Modifier.align(Alignment.CenterEnd).padding(end = 12.dp)) {
        val voiceOn = if (driving) vm.voice else vm.walkingVoice
        MapFab(if (voiceOn) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff, "Voice guidance", size = 44.dp) {
            if (driving) vm.setVoicePref(!vm.voice) else vm.setWalkingVoicePref(!vm.walkingVoice)
            vm.applyVoice()
        }
        if (vm.mode == AppMode.DRIVING) {
            Spacer(Modifier.height(10.dp))
            MapFab(Icons.Filled.Traffic, "Live traffic", size = 44.dp, tint = if (vm.trafficOn) GColors.Green else MaterialTheme.colorScheme.onSurfaceVariant) { vm.setTraffic(!vm.trafficOn) }
        }
        Spacer(Modifier.height(10.dp))
        MapFab(Icons.AutoMirrored.Filled.List, "Steps", size = 44.dp) { vm.showSteps = true }
    }

    // ---- re-centre ----
    if (!vm.following) {
        Surface(onClick = { vm.recentre() }, shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.primary,
            shadowElevation = 4.dp, modifier = Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(start = 12.dp, bottom = 104.dp).height(40.dp)) {
            Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Navigation, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Re-centre", style = MaterialTheme.typography.labelLarge)
            }
        }
    }

    // ---- current speed (driving) ----
    val speed = vm.fix?.speedMps ?: 0f
    if (driving && speed > 1.5f) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface, shadowElevation = 4.dp,
            modifier = Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(start = 12.dp, bottom = if (vm.following) 104.dp else 156.dp).size(56.dp)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
                Text("${(speed * if (vm.miles) 2.23694f else 3.6f).toInt()}", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(if (vm.miles) "mph" else "km/h", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    // ---- bottom panel: time, distance, arrival, exit; drag up for the turns still to come ----
    DragSheet(expanded = vm.navExpanded, onExpandedChange = { vm.navExpanded = it }, onDismiss = null,
        modifier = Modifier.align(Alignment.BottomCenter), peek = 0.3f, full = 0.7f) {
        Row(Modifier.padding(start = 16.dp, end = 12.dp, top = 4.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                Surface(onClick = { vm.stopNavigation() }, shape = CircleShape, color = Color.Transparent, modifier = Modifier.size(44.dp)) {
                    Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.Close, "Exit navigation", tint = MaterialTheme.colorScheme.onSurface) }
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (p == null) "–" else Format.duration(p.remainingS), fontSize = if (driving) 24.sp else 20.sp, fontWeight = FontWeight.Medium,
                    color = if (driving) GColors.Green else MaterialTheme.colorScheme.onSurface)
                Text(
                    if (p == null) "" else "${Format.distance(p.remainingM, vm.miles)} · ${Format.arrival(p.remainingS)}",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(58.dp))
        }
        if (vm.navExpanded) {
            val r = vm.routes.firstOrNull()
            val nextIdx = r?.maneuvers?.indexOf(p?.next)?.takeIf { it >= 0 } ?: 0
            ThinDivider()
            androidx.compose.foundation.lazy.LazyColumn {
                val left = r?.maneuvers?.drop(nextIdx).orEmpty()
                items(left.size) { i ->
                    val m = left[i]
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(maneuverIcon(m.type), null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(20.dp))
                        Column(Modifier.weight(1f)) {
                            Text(m.instruction, style = MaterialTheme.typography.bodyLarge)
                            if (m.lengthM > 0) Text(Format.distance(m.lengthM, vm.miles), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}


/** Public transport guidance: which bus or train to take, stops left, and a big "Get off" alert. */
@Composable
private fun BoxScope.TransitNavigation(vm: MainViewModel) {
    val cs = MaterialTheme.colorScheme
    val tp = vm.transitProgress
    val it = vm.itineraries.getOrNull(vm.activeItinerary)
    val leg = tp?.leg ?: it?.legs?.firstOrNull()
    val alert = tp?.getOffNow == true
    val lineColor = leg?.color
    val lineText = leg?.textColor
    val walking = leg?.isWalk ?: true
    val bg = when {
        alert -> GColors.TrafficRed
        lineColor != null && !walking -> Color(lineColor)
        else -> GColors.Blue
    }
    val fg = if (lineText != null && !alert && !walking) Color(lineText) else Color.White

    Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(8.dp).fillMaxWidth()) {
        Surface(color = bg, contentColor = fg, shape = RoundedCornerShape(16.dp), shadowElevation = 6.dp, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                if (leg == null) Text("Starting…", fontSize = 20.sp)
                else if (alert) {
                    Text("Get off at the next stop", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(leg.to.name, fontSize = 16.sp)
                } else if (leg.isWalk) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(transitIcon("WALK"), null, modifier = Modifier.size(30.dp)); Spacer(Modifier.width(10.dp))
                        Column {
                            Text(if (tp != null) Format.distance(tp.toLegEndM, vm.miles) else Format.distance(leg.distanceM, vm.miles), fontSize = 22.sp, fontWeight = FontWeight.Medium)
                            Text(if (leg.to.name.isNotBlank()) "Walk to ${leg.to.name}" else "Walk to your destination", fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    tp?.next?.takeIf { n -> !n.isWalk }?.let { n ->
                        Text("Then ${Transit.modeName(n.mode).lowercase()} ${n.line} at ${clock(n.from.timeMs)} ${if (n.realTime && n.delayMin >= 2) "(${n.delayMin} min late)" else ""}",
                            fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(transitIcon(leg.mode), null, modifier = Modifier.size(30.dp)); Spacer(Modifier.width(10.dp))
                        Column {
                            Text("${Transit.modeName(leg.mode)} ${leg.line}", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            if (leg.headsign.isNotBlank()) Text("towards ${leg.headsign}", fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    val stops = tp?.stopsLeft ?: (leg.stops.size + 1)
                    Text("$stops stop${if (stops == 1) "" else "s"} · get off at ${leg.to.name}", fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp))
                    if (leg.from.track.isNotBlank()) Text("From platform ${leg.from.track}", fontSize = 14.sp)
                }
            }
        }
    }

    Column(Modifier.align(Alignment.CenterEnd).padding(end = 12.dp)) {
        val voiceOn = vm.voice || vm.walkingVoice
        MapFab(if (voiceOn) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff, "Voice", size = 44.dp) {
            vm.setVoicePref(!voiceOn); vm.setWalkingVoicePref(!voiceOn); vm.applyVoice()
        }
        Spacer(Modifier.height(10.dp))
        MapFab(Icons.AutoMirrored.Filled.List, "Journey", size = 44.dp) { vm.showItinerary = true }
    }

    if (!vm.following) {
        Surface(onClick = { vm.recentre() }, shape = RoundedCornerShape(50), color = cs.surface, contentColor = cs.primary,
            shadowElevation = 4.dp, modifier = Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(start = 12.dp, bottom = 104.dp).height(40.dp)) {
            Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Navigation, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                Text("Re-centre", style = MaterialTheme.typography.labelLarge)
            }
        }
    }

    DragSheet(expanded = vm.navExpanded, onExpandedChange = { vm.navExpanded = it }, onDismiss = null,
        modifier = Modifier.align(Alignment.BottomCenter), peek = 0.3f, full = 0.75f) {
        Row(Modifier.padding(start = 16.dp, end = 12.dp, top = 4.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(onClick = { vm.stopNavigation() }, shape = CircleShape, color = cs.surfaceVariant, modifier = Modifier.size(44.dp)) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.Close, "Exit", tint = cs.onSurface) }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                val end = it?.endMs ?: 0L
                Text(if (end > 0) "Arrive ${clock(end)}" else "–", fontSize = 20.sp, fontWeight = FontWeight.Medium, color = GColors.Green)
                if (end > 0) Text("${Format.duration(((end - System.currentTimeMillis()) / 1000).coerceAtLeast(60).toDouble())} left",
                    style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
            }
            Spacer(Modifier.width(58.dp))
        }
        // Dragged up: the whole journey
        if (vm.navExpanded && it != null) { ThinDivider(); ItineraryDetail(vm, it) }
    }
}
