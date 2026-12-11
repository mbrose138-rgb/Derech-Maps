package com.rosestudios.derech.ui

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState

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
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.Wc
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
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
                items(vm.travelModes.size) { i ->
                    val m = vm.travelModes[i]
                    val sel = vm.travelMode == m
                    Surface(
                        onClick = { vm.setTravel(m) }, shape = PillShape,
                        color = if (sel) cs.secondaryContainer else cs.surface,
                        border = if (sel) null else BorderStroke(1.dp, cs.outlineVariant),
                        modifier = Modifier.height(34.dp),
                    ) {
                        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(travelIcon(m), m.label, modifier = Modifier.size(18.dp), tint = if (sel) cs.onSecondaryContainer else cs.onSurfaceVariant)
                            val secs = when {
                                !sel -> null
                                m == TravelMode.TRANSIT -> vm.itineraries.getOrNull(vm.activeItinerary)?.durationS?.toDouble()
                                else -> vm.routes.getOrNull(vm.activeRoute)?.timeS
                            }
                            if (secs != null) {
                                Spacer(Modifier.width(6.dp))
                                Text(Format.duration(secs), style = MaterialTheme.typography.labelLarge, color = cs.onSecondaryContainer)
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
    DragSheet(expanded = vm.directionsExpanded, onExpandedChange = { vm.directionsExpanded = it }, onDismiss = null,
        modifier = Modifier.align(Alignment.BottomCenter), peek = 0.55f, full = 0.85f) {
            if (vm.routeLoading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).height(3.dp))
            val err = vm.routeError
            val r = vm.routes.getOrNull(vm.activeRoute)
            when {
                err != null -> Text(err, style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant, modifier = Modifier.padding(20.dp))
                vm.travelMode == TravelMode.TRANSIT && vm.itineraries.isNotEmpty() ->
                    if (vm.showItinerary) ItineraryDetail(vm, vm.itineraries[vm.activeItinerary.coerceIn(vm.itineraries.indices)]) else TransitList(vm)
                vm.travelMode == TravelMode.TRANSIT -> {}
                r != null -> RouteSummary(vm, r)
                !vm.routeLoading -> Text("Choose a destination", style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant, modifier = Modifier.padding(20.dp))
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
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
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
            if (vm.routesOffline) add("Offline route")
        }
        Text(notes.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
        val via = r.maneuvers.filter { it.street.isNotBlank() }.maxByOrNull { it.lengthM }?.street
        if (via != null) Text("via $via", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        RouteExtras(vm)
        if (vm.travelMode != TravelMode.DRIVE && r.elevation.size > 2)
            ElevationChart(r.elevation, Route.ELEVATION_STEP, vm.miles, Modifier.padding(top = 10.dp))
        if (vm.travelMode == TravelMode.HIKE) Text("Hiking route: uses trails and paths of every difficulty. Check the weather and trail conditions before you go.",
            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))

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
        // Dragged up: the turn-by-turn list right here, like Google
        if (vm.directionsExpanded) {
            ThinDivider()
            r.maneuvers.forEachIndexed { i, m ->
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(maneuverIcon(m.type), null, tint = cs.onSurface, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(20.dp))
                    Column(Modifier.weight(1f)) {
                        Text(m.instruction, style = MaterialTheme.typography.bodyLarge)
                        if (m.lengthM > 0) Text(Format.distance(m.lengthM, vm.miles), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                }
                if (i < r.maneuvers.lastIndex) ThinDivider(44.dp)
            }
            Spacer(Modifier.height(16.dp))
        } else {
            Text("Drag up for all the steps", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

@Composable
fun StepsSheet(vm: MainViewModel, r: Route) {
    val cs = MaterialTheme.colorScheme
    val h = LocalConfiguration.current.screenHeightDp
    DragSheet(expanded = vm.stepsExpanded, onExpandedChange = { vm.stepsExpanded = it }, onDismiss = { vm.showSteps = false },
        peek = 0.55f, full = 0.9f, elevation = 16.dp) {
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

/** Google-style list of public transport journeys. */
@Composable
private fun TransitList(vm: MainViewModel) {
    val cs = MaterialTheme.colorScheme
    val h = LocalConfiguration.current.screenHeightDp
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = (h * 0.5f).dp), contentPadding = PaddingValues(bottom = 12.dp)) {
        itemsIndexed(vm.itineraries) { i, it ->
            Column(Modifier.fillMaxWidth().clickable { vm.chooseItinerary(i) }
                .background(if (i == vm.activeItinerary) cs.primaryContainer.copy(alpha = 0.35f) else androidx.compose.ui.graphics.Color.Transparent)
                .padding(horizontal = 20.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LegChips(it, Modifier.weight(1f))
                    Text(Format.duration(it.durationS.toDouble()), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.height(4.dp))
                Text("${clock(it.startMs)} – ${clock(it.endMs)}", style = MaterialTheme.typography.bodyMedium)
                val first = it.rides.firstOrNull()
                if (first != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${clock(first.from.timeMs)} from ${first.from.name}", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Spacer(Modifier.width(6.dp))
                    DelayText(first.realTime, first.delayMin, first.cancelled)
                }
                if (it.rides.any { r -> r.alerts.isNotEmpty() }) Text("⚠ Service alert", style = MaterialTheme.typography.labelMedium, color = GColors.Amber)
            }
            if (i < vm.itineraries.lastIndex) ThinDivider(20.dp)
        }
    }
}

/** Walk icon > bus 73 > train S1 ... */
@Composable
private fun LegChips(it: com.rosestudios.derech.data.TransitItinerary, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    LazyRow(modifier, horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        itemsIndexed(it.legs.filter { l -> !l.isWalk || l.distanceM > 80 }) { i, l ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (i > 0) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = cs.onSurfaceVariant, modifier = Modifier.size(14.dp))
                if (l.isWalk) Icon(transitIcon(l.mode), "Walk", tint = cs.onSurfaceVariant, modifier = Modifier.size(18.dp))
                else LineChip(l.mode, l.line, l.color, l.textColor, compact = true)
            }
        }
    }
}

@Composable
private fun DelayText(realTime: Boolean, delayMin: Int, cancelled: Boolean) {
    when {
        cancelled -> Text("Cancelled", style = MaterialTheme.typography.labelMedium, color = GColors.TrafficRed)
        !realTime -> {}
        delayMin >= 2 -> Text("$delayMin min late", style = MaterialTheme.typography.labelMedium, color = GColors.TrafficRed)
        delayMin <= -2 -> Text("${-delayMin} min early", style = MaterialTheme.typography.labelMedium, color = GColors.Amber)
        else -> Text("On time", style = MaterialTheme.typography.labelMedium, color = GColors.Green)
    }
}

/** Timeline of one journey: walk to the stop, ride (with stops), change, arrive. */
@Composable
fun ItineraryDetail(vm: MainViewModel, it: com.rosestudios.derech.data.TransitItinerary) {
    val cs = MaterialTheme.colorScheme
    val h = LocalConfiguration.current.screenHeightDp
    Column(Modifier.heightIn(max = (h * 0.62f).dp)) {
        Row(Modifier.padding(start = 4.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.showItinerary = false }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "All journeys") }
            Column(Modifier.weight(1f)) {
                Text(Format.duration(it.durationS.toDouble()), style = MaterialTheme.typography.titleLarge)
                Text("${clock(it.startMs)} – ${clock(it.endMs)} · ${if (it.transfers == 0) "Direct" else "${it.transfers} change${if (it.transfers > 1) "s" else ""}"}",
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            Surface(onClick = { vm.startNavigation() }, shape = PillShape, color = cs.primary, contentColor = cs.onPrimary, modifier = Modifier.height(40.dp)) {
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Navigation, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                    Text("Go", style = MaterialTheme.typography.titleSmall)
                }
            }
        }
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
            itemsIndexed(it.legs) { _, l ->
                if (l.isWalk) {
                    if (l.distanceM < 20) return@itemsIndexed
                    Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(36.dp), contentAlignment = Alignment.Center) { Icon(transitIcon(l.mode), null, tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp)) }
                        Text("Walk ${Format.distance(l.distanceM, vm.miles)} (${Format.duration(((l.to.timeMs - l.from.timeMs) / 1000).toDouble())})" +
                            (if (l.to.name.isNotBlank()) " to ${l.to.name}" else ""), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                    }
                } else RideBlock(vm, l)
            }
            item {
                Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(36.dp), contentAlignment = Alignment.Center) { Dot(GColors.Red, 12.dp) }
                    Text(vm.destination?.name ?: "Destination", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Text(clock(it.endMs), style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}

@Composable
private fun RideBlock(vm: MainViewModel, l: com.rosestudios.derech.data.TransitLeg) {
    val cs = MaterialTheme.colorScheme
    val lineColor = l.color?.let { androidx.compose.ui.graphics.Color(it) } ?: cs.primary
    var open by remember { mutableStateOf(false) }
    Column(Modifier.padding(vertical = 6.dp)) {
        StopRow(l.from.name, l.from.timeMs, l.from.track, lineColor, bold = true)
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(36.dp).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                Box(Modifier.width(5.dp).fillMaxHeight().background(lineColor))
            }
            Column(Modifier.padding(vertical = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LineChip(l.mode, l.line, l.color, l.textColor)
                    Spacer(Modifier.width(6.dp))
                    Text(l.headsign, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DelayText(l.realTime, l.delayMin, l.cancelled)
                    if (l.realTime) Spacer(Modifier.width(6.dp))
                    Text("${l.agency}".trim(), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, maxLines = 1)
                }
                Text("Ride ${l.stops.size + 1} stop${if (l.stops.isEmpty()) "" else "s"} (${Format.duration(((l.to.timeMs - l.from.timeMs) / 1000).toDouble())})  ${if (open) "▲" else "▼"}",
                    style = MaterialTheme.typography.bodySmall, color = cs.primary, modifier = Modifier.clickable { open = !open }.padding(vertical = 4.dp))
                if (open) l.stops.forEach { st ->
                    Text("${clock(st.timeMs)}  ${st.name}", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.height(26.dp))
                }
                l.alerts.take(2).forEach { a -> Text("⚠ $a", style = MaterialTheme.typography.bodySmall, color = GColors.Amber) }
            }
        }
        StopRow(l.to.name, l.to.timeMs, l.to.track, lineColor, bold = false)
    }
}

@Composable
private fun StopRow(name: String, time: Long, track: String, color: androidx.compose.ui.graphics.Color, bold: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(36.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(14.dp).clip(androidx.compose.foundation.shape.CircleShape).background(color).padding(3.dp)
                .clip(androidx.compose.foundation.shape.CircleShape).background(MaterialTheme.colorScheme.surface))
        }
        Column(Modifier.weight(1f)) {
            Text(name, style = if (bold) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (track.isNotBlank()) Text("Platform $track", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(clock(time), style = MaterialTheme.typography.titleSmall)
    }
}


/** Emission-zone warning, van note, water and toilets, and wind for cyclists. */
@Composable
private fun RouteExtras(vm: MainViewModel) {
    val cs = MaterialTheme.colorScheme
    val hit = vm.zoneHit
    if (vm.travelMode == TravelMode.DRIVE && hit != null) {
        Surface(shape = RoundedCornerShape(12.dp), color = GColors.TrafficRed.copy(alpha = 0.12f), modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
            Row(Modifier.padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Warning, null, tint = GColors.TrafficRed, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Enters ${hit.zone.name}", style = MaterialTheme.typography.titleSmall, color = GColors.TrafficRed)
                    Text("Charges may apply. Check your vehicle with the operator.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
                androidx.compose.material3.TextButton(onClick = { vm.avoidZones() }) { Text("Avoid") }
            }
        }
    } else if (vm.travelMode == TravelMode.DRIVE && (vm.avoidingZones || vm.avoidZonesAlways) && vm.zones.isNotEmpty()) {
        Text("Avoiding low-emission zones", style = MaterialTheme.typography.bodySmall, color = GColors.Green, modifier = Modifier.padding(top = 6.dp))
    }
    if (vm.travelMode == TravelMode.DRIVE && vm.van) Text(
        "Van route: avoids limits under ${"%.1f".format(vm.vanHeight)} m high or ${"%.1f".format(vm.vanWidth)} m wide",
        style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
    if (vm.travelMode != TravelMode.DRIVE && vm.along.isNotEmpty()) {
        val water = vm.along.count { it.kind == "water" }; val wc = vm.along.count { it.kind == "toilets" }
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.WaterDrop, null, tint = GColors.Blue, modifier = Modifier.size(18.dp))
            Text(" $water drinking water", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.width(12.dp))
            Icon(Icons.Filled.Wc, null, tint = androidx.compose.ui.graphics.Color(0xFF8E24AA), modifier = Modifier.size(18.dp))
            Text(" $wc toilets on the way", style = MaterialTheme.typography.bodySmall)
        }
    }
    vm.wind?.let { w -> if (vm.travelMode == TravelMode.CYCLE) WindCard(vm, w) }
}

@Composable
private fun WindCard(vm: MainViewModel, w: com.rosestudios.derech.data.Wind) {
    val cs = MaterialTheme.colorScheme
    val r = vm.routes.getOrNull(vm.activeRoute) ?: return
    val (head, tail, _) = w.along(r.shape)
    val speed = if (vm.miles) "${(w.speedKmh / 1.609).toInt()} mph" else "${w.speedKmh.toInt()} km/h"
    val gust = if (vm.miles) "${(w.gustKmh / 1.609).toInt()}" else "${w.gustKmh.toInt()}"
    val feel = when {
        w.speedKmh < 8 -> "Light wind"
        head > 0.5 -> "Mostly headwind (${(head * 100).toInt()}% of the ride)"
        tail > 0.5 -> "Mostly tailwind (${(tail * 100).toInt()}% of the ride)"
        else -> "Mostly crosswind"
    }
    Surface(shape = RoundedCornerShape(12.dp), color = cs.surfaceContainerHigh, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Navigation, "Wind direction", tint = cs.primary, modifier = Modifier.size(26.dp).rotateDeg(w.towardsDeg.toFloat()))
            Spacer(Modifier.width(10.dp))
            Column {
                Text("Wind $speed from ${com.rosestudios.derech.data.Weather.compass(w.fromDeg)}, gusts $gust", style = MaterialTheme.typography.titleSmall)
                Text("$feel · ${w.tempC.toInt()}°C", style = MaterialTheme.typography.bodySmall,
                    color = if (head > 0.5 && w.speedKmh >= 15) GColors.TrafficRed else cs.onSurfaceVariant)
            }
        }
    }
}
