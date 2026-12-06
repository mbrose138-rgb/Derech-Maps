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
import com.rosestudios.derech.ui.theme.GColors

/**
 * Turn-by-turn screen. Driving: big green Google banner, large text, traffic button.
 * Walking: lighter banner and smaller panel so more of the map shows.
 */
@Composable
fun BoxScope.NavigationScreen(vm: MainViewModel) {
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

    // ---- bottom panel: time, distance, arrival, exit ----
    Surface(shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 12.dp,
        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
        Row(Modifier.navigationBarsPadding().padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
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
    }
}
