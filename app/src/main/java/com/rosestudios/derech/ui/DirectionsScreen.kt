package com.rosestudios.derech.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rosestudios.derech.data.Format
import com.rosestudios.derech.data.Route
import com.rosestudios.derech.data.TravelMode
import com.rosestudios.derech.ui.theme.GColors

/** Google's directions layout: from/to card and mode tabs on top, route summary sheet at the bottom. */
@Composable
fun BoxScope.DirectionsScreen(vm: MainViewModel) {
    val cs = MaterialTheme.colorScheme
    // ---- top card ----
    Surface(color = cs.surface, shadowElevation = 6.dp, shape = RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp), modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()) {
        Column(Modifier.statusBarsPadding().padding(bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp, end = 4.dp)) {
                IconButton(onClick = { vm.closeDirections() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                Column(Modifier.weight(1f)) {
                    EndField(dot = { Dot(GColors.Blue, 12.dp) }, text = vm.origin?.name ?: "Your location", placeholder = false) { vm.openSearch("origin") }
                    Spacer(Modifier.height(6.dp))
                    EndField(dot = { Dot(GColors.Red, 12.dp) }, text = vm.destination?.name ?: "Choose destination", placeholder = vm.destination == null) { vm.openSearch("destination") }
                }
                Column {
                    OptionsMenu(vm)
                    IconButton(onClick = { vm.swapEnds() }) { Icon(Icons.Filled.SwapVert, "Swap start and destination") }
                }
            }
            // mode tabs with the time for the active one
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                items(TravelMode.entries.size) { i ->
                    val m = TravelMode.entries[i]
                    val sel = vm.travelMode == m
                    Surface(
                        onClick = { vm.setTravel(m) }, shape = PillShape,
                        color = if (sel) cs.secondaryContainer else cs.surface,
                        border = if (sel) null else BorderStroke(1.dp, cs.outlineVariant),
                        modifier = Modifier.height(34.dp),
                    ) {
                        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(travelIcon(m), m.label, modifier = Modifier.size(18.dp), tint = if (sel) cs.onSecondaryContainer else cs.onSurfaceVariant)
                            if (sel && vm.routes.isNotEmpty()) {
                                Spacer(Modifier.width(6.dp))
                                Text(Format.duration(vm.routes[vm.activeRoute.coerceIn(vm.routes.indices)].timeS), style = MaterialTheme.typography.labelLarge, color = cs.onSecondaryContainer)
                            } else if (sel) {
                                Spacer(Modifier.width(6.dp))
                                Text(m.label, style = MaterialTheme.typography.labelLarge, color = cs.onSecondaryContainer)
                            }
                        }
                    }
                }
            }
        }
    }

    // ---- bottom sheet ----
    Surface(shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), color = cs.surface, shadowElevation = 12.dp,
        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
        Column(Modifier.navigationBarsPadding()) {
            SheetHandle()
            if (vm.routeLoading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).height(3.dp))
            val err = vm.routeError
            val r = vm.routes.getOrNull(vm.activeRoute)
            when {
                err != null -> Text(err, style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant, modifier = Modifier.padding(20.dp))
                r != null -> RouteSummary(vm, r)
                !vm.routeLoading -> Text("Choose a destination", style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant, modifier = Modifier.padding(20.dp))
            }
        }
    }

    // ---- steps list ----
    AnimatedVisibility(vm.showSteps, modifier = Modifier.align(Alignment.BottomCenter)) {
        vm.routes.getOrNull(vm.activeRoute)?.let { StepsSheet(vm, it) }
    }
}

@Composable
private fun EndField(dot: @Composable () -> Unit, text: String, placeholder: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(22.dp), contentAlignment = Alignment.Center) { dot() }
        Spacer(Modifier.width(8.dp))
        Surface(onClick = onClick, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, cs.outlineVariant), color = cs.surface, modifier = Modifier.weight(1f).height(40.dp)) {
            Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.padding(horizontal = 12.dp)) {
                Text(text, style = MaterialTheme.typography.bodyLarge, color = if (placeholder) cs.onSurfaceVariant else cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun OptionsMenu(vm: MainViewModel) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, "Route options") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Text("Route options", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            DropdownMenuItem(text = { Text("Avoid motorways") }, onClick = { vm.setAvoidMotorwaysPref(!vm.avoidMotorways) },
                leadingIcon = { Checkbox(vm.avoidMotorways, null) })
            DropdownMenuItem(text = { Text("Avoid tolls") }, onClick = { vm.setAvoidTollsPref(!vm.avoidTolls) },
                leadingIcon = { Checkbox(vm.avoidTolls, null) })
            DropdownMenuItem(text = { Text("Avoid ferries") }, onClick = { vm.setAvoidFerriesPref(!vm.avoidFerries) },
                leadingIcon = { Checkbox(vm.avoidFerries, null) })
        }
    }
}

@Composable
private fun RouteSummary(vm: MainViewModel, r: Route) {
    val cs = MaterialTheme.colorScheme
    val fastest = vm.routes.minByOrNull { it.timeS } === r
    Column(Modifier.padding(horizontal = 20.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(Format.duration(r.timeS), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Medium,
                color = if (vm.travelMode == TravelMode.DRIVE) GColors.Green else cs.onSurface)
            Spacer(Modifier.width(8.dp))
            Text("(${Format.distance(r.lengthM, vm.miles)})", style = MaterialTheme.typography.titleMedium, color = cs.onSurfaceVariant)
        }
        val notes = buildList {
            if (fastest) add(if (vm.travelMode == TravelMode.DRIVE) "Fastest route" else "Best route")
            add("Arrive ${Format.arrival(r.timeS)}")
            if (r.hasTolls) add("Has tolls")
            if (r.hasFerry) add("Includes a ferry")
        }
        Text(notes.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
        val via = r.maneuvers.filter { it.street.isNotBlank() }.maxByOrNull { it.lengthM }?.street
        if (via != null) Text("via $via", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)

        if (vm.routes.size > 1) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 10.dp)) {
                items(vm.routes.size) { i ->
                    val alt = vm.routes[i]; val sel = i == vm.activeRoute
                    Surface(onClick = { vm.chooseRoute(i) }, shape = PillShape,
                        color = if (sel) cs.primaryContainer else cs.surface,
                        border = if (sel) null else BorderStroke(1.dp, cs.outlineVariant), modifier = Modifier.height(30.dp)) {
                        Box(Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                            Text("${Format.duration(alt.timeS)} · ${Format.distance(alt.lengthM, vm.miles)}", style = MaterialTheme.typography.labelMedium,
                                color = if (sel) cs.onPrimaryContainer else cs.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        Row(Modifier.padding(top = 14.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(onClick = { vm.startNavigation() }, shape = PillShape, color = cs.primary, contentColor = cs.onPrimary, modifier = Modifier.height(44.dp)) {
                Row(Modifier.padding(horizontal = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Navigation, null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Start", style = MaterialTheme.typography.titleSmall)
                }
            }
            Surface(onClick = { vm.showSteps = true }, shape = PillShape, color = cs.surface, contentColor = cs.primary,
                border = BorderStroke(1.dp, cs.outlineVariant), modifier = Modifier.height(44.dp)) {
                Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Filled.List, null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Steps", style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}

@Composable
fun StepsSheet(vm: MainViewModel, r: Route) {
    val cs = MaterialTheme.colorScheme
    val h = LocalConfiguration.current.screenHeightDp
    Surface(shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), color = cs.surface, shadowElevation = 16.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.navigationBarsPadding().heightIn(max = (h * 0.75f).dp)) {
            SheetHandle()
            Row(Modifier.padding(start = 20.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${Format.duration(r.timeS)} (${Format.distance(r.lengthM, vm.miles)})", style = MaterialTheme.typography.titleLarge)
                    Text("to ${vm.destination?.name ?: "destination"}", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { vm.showSteps = false }) { Icon(Icons.Filled.Close, "Close steps") }
            }
            ThinDivider()
            LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 16.dp)) {
                itemsIndexed(r.maneuvers) { i, m ->
                    Row(Modifier.fillMaxWidth().clickable { }.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(maneuverIcon(m.type), null, tint = cs.onSurface, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(20.dp))
                        Column(Modifier.weight(1f)) {
                            Text(m.instruction, style = MaterialTheme.typography.bodyLarge)
                            if (m.lengthM > 0) Text(Format.distance(m.lengthM, vm.miles), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        }
                    }
                    if (i < r.maneuvers.lastIndex) ThinDivider(64.dp)
                }
            }
        }
    }
}

@Suppress("unused")
private val keepFill = Modifier.fillMaxSize()
