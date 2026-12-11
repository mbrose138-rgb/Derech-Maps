package com.rosestudios.derech.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rosestudios.derech.data.Format
import com.rosestudios.derech.data.Place
import com.rosestudios.derech.ui.theme.GColors

/** Full-screen search: suggestions as you type, then recent searches, recent places, and category shortcuts. */
@Composable
fun SearchScreen(vm: MainViewModel, onVoice: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.surface, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.statusBarsPadding().imePadding()) {
            // Search field
            Surface(shape = PillShape, color = cs.surfaceContainerHigh, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth().height(48.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    BasicTextField(
                        value = vm.query, onValueChange = { vm.onQuery(it) }, singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = cs.onSurface),
                        cursorBrush = SolidColor(cs.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { vm.submitQuery() }),
                        modifier = Modifier.weight(1f).focusRequester(focus),
                        decorationBox = { inner ->
                            if (vm.query.isEmpty()) Text(
                                when (vm.pickingFor) { "origin" -> "Choose start"; "destination" -> "Choose destination"; "Home" -> "Set your home address"; "Work" -> "Set your work address"; "area" -> "Town or place to download"; else -> "Search here" },
                                style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant)
                            inner()
                        },
                    )
                    if (vm.searching) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    if (vm.query.isNotEmpty()) IconButton(onClick = { vm.onQuery("") }) { Icon(Icons.Filled.Close, "Clear") }
                    else IconButton(onClick = onVoice) { Icon(Icons.Filled.Mic, "Voice search", tint = cs.primary) }
                }
            }

            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                if (vm.fullyOffline) item {
                    Surface(shape = MaterialTheme.shapes.medium, color = cs.secondaryContainer, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp).fillMaxWidth()) {
                        Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.CloudOff, null, tint = cs.onSecondaryContainer, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp))
                            Text("Fully offline: only downloaded areas are searched", style = MaterialTheme.typography.bodyMedium,
                                color = cs.onSecondaryContainer, modifier = Modifier.weight(1f))
                            TextButton(onClick = { vm.setFullyOfflinePref(false); if (vm.query.isNotBlank()) vm.onQuery(vm.query) }) { Text("Go online") }
                        }
                    }
                }
                if (vm.query.isBlank()) {
                    if (vm.pickingFor == null) item {
                        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(vm.categories, key = { it.id }) { c -> CategoryChip(c, false) { vm.pickCategoryFromSearch(c) } }
                        }
                    }
                    if (vm.pickingFor == "origin" || vm.pickingFor == "destination") item {
                        ResultRow(Icons.Filled.MyLocation, "Your location", null, iconTint = GColors.Blue) {
                            vm.fix?.let { vm.pickResult(Place("Your location", it.geo)) }
                        }
                    }
                    val home = vm.home; val work = vm.work
                    if (home != null || work != null) item {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            home?.let { h -> ShortcutChip(Icons.Filled.Home, "Home") { vm.pickResult(h.place) } }
                            work?.let { w -> ShortcutChip(Icons.Filled.Work, "Work") { vm.pickResult(w.place) } }
                        }
                    }
                    if (vm.recentQueries.isNotEmpty()) {
                        item {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                SectionTitle("Recent searches", Modifier.weight(1f))
                                TextButton(onClick = { vm.clearRecentQueries() }) { Text("Clear") }
                            }
                        }
                        items(vm.recentQueries.take(6)) { q -> ResultRow(Icons.Filled.History, q, null) { vm.onQuery(q) } }
                    }
                    if (vm.recents.isNotEmpty()) {
                        item { SectionTitle("Recently viewed") }
                        items(vm.recents.take(10)) { p -> PlaceResultRow(vm, p, Icons.Filled.Schedule) }
                    }
                } else {
                    vm.queryCategory?.let { cat ->
                        item {
                            ResultRow(categoryIcon(cat.id), "${cat.label} near you", "Show all of them on the map", iconTint = categoryTint(cat.id)) {
                                vm.pickCategoryFromSearch(cat)
                            }
                        }
                    }
                    items(vm.suggestions) { p -> PlaceResultRow(vm, p, placeIcon(p)) }
                    if (!vm.searching && vm.suggestions.isEmpty() && vm.query.length > 2) item {
                        val err = vm.searchError
                        Column(Modifier.padding(24.dp)) {
                            Text(err ?: "No results. Try a different spelling or a nearby town.", style = MaterialTheme.typography.bodyMedium,
                                color = if (err != null) cs.error else cs.onSurfaceVariant)
                            if (err != null) TextButton(onClick = { vm.onQuery(vm.query) }) { Text("Try again") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaceResultRow(vm: MainViewModel, p: Place, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    val d = vm.fix?.geo?.distanceTo(p.geo)
    Row(Modifier.fillMaxWidth().clickable { vm.pickResult(p) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            IconBadge(icon)
            if (d != null) Text(Format.distance(d, vm.miles), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(p.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = listOf(p.category, p.address).filter { it.isNotBlank() && it != p.name }.joinToString(" · ")
            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ResultRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String?, iconTint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurfaceVariant, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(48.dp), horizontalAlignment = Alignment.CenterHorizontally) { IconBadge(icon, tint = iconTint) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ShortcutChip(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = PillShape, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.height(36.dp)) {
        Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}
