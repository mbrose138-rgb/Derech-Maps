package com.rosestudios.derech.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rosestudios.derech.data.Format
import com.rosestudios.derech.data.SavedPlace
import com.rosestudios.derech.ui.theme.GColors

/** Your places: Home, Work, saved places and recently viewed. Everything stays on the phone. */
@Composable
fun SavedScreen(vm: MainViewModel, bottomPad: androidx.compose.ui.unit.Dp) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.background, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.statusBarsPadding(), contentPadding = PaddingValues(bottom = bottomPad + 16.dp)) {
            item { Text("Saved", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp)) }
            item {
                Row(Modifier.fillMaxWidth().clickable { vm.openOffline() }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Filled.DownloadForOffline, tint = GColors.Blue, bg = cs.primaryContainer)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Offline areas", style = MaterialTheme.typography.bodyLarge)
                        Text("Download maps to use without internet", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().clickable { vm.openEmergency() }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Filled.LocalHospital, tint = androidx.compose.ui.graphics.Color.White, bg = GColors.TrafficRed)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Emergency info", style = MaterialTheme.typography.bodyLarge)
                        Text("Your exact location, nearest address and hospital. Works offline", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                }
            }
            item {
                LabelRow(vm, Icons.Filled.Home, "Home", vm.home)
                LabelRow(vm, Icons.Filled.Work, "Work", vm.work)
            }
            val others = vm.saved.filter { it.label.isBlank() }
            item { SectionTitle("Saved places (${others.size})") }
            if (others.isEmpty()) item {
                Text("Tap Save on any place to keep it here.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
            items(others) { s -> SavedRow(vm, s) }
            if (vm.recents.isNotEmpty()) {
                item { SectionTitle("Recently viewed") }
                items(vm.recents.take(15)) { p ->
                    Row(Modifier.fillMaxWidth().clickable { vm.goTab(Tab.EXPLORE); vm.select(p) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Filled.Schedule)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (p.address.isNotBlank()) Text(p.address, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LabelRow(vm: MainViewModel, icon: ImageVector, label: String, s: SavedPlace?) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clickable { if (s == null) vm.openSearch(label) else vm.directionsTo(s.place) }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        IconBadge(icon, tint = GColors.Blue, bg = cs.primaryContainer)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(s?.place?.let { it.address.ifBlank { it.name } } ?: "Set location", style = MaterialTheme.typography.bodySmall,
                color = if (s == null) cs.primary else cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (s != null) IconButton(onClick = { vm.openSearch(label) }) { Icon(Icons.Filled.MoreVert, "Change $label") }
    }
}

@Composable
private fun SavedRow(vm: MainViewModel, s: SavedPlace) {
    val cs = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    val d = vm.fix?.geo?.distanceTo(s.place.geo)
    Row(Modifier.fillMaxWidth().clickable { vm.goTab(Tab.EXPLORE); vm.select(s.place) }.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        IconBadge(Icons.Filled.Bookmark, tint = GColors.Green, bg = cs.tertiaryContainer)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(s.place.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = listOfNotNull(s.place.category.ifBlank { null }, d?.let { Format.distance(it, vm.miles) }).joinToString(" · ")
            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1)
        }
        IconButton(onClick = { vm.directionsTo(s.place) }) { Icon(Icons.Filled.Directions, "Directions", tint = cs.primary) }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Set as Home") }, onClick = { menu = false; vm.setLabel(s.place, "Home") })
                DropdownMenuItem(text = { Text("Set as Work") }, onClick = { menu = false; vm.setLabel(s.place, "Work") })
                DropdownMenuItem(text = { Text("Remove") }, onClick = { menu = false; vm.removeSaved(s) })
            }
        }
    }
}
