package com.rosestudios.derech.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.Accessible
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rosestudios.derech.data.Format
import com.rosestudios.derech.data.Place

private val SheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

/** Google's place card: name, type, distance, open status and action buttons; drag up for details. */
@Composable
fun PlaceSheet(vm: MainViewModel, p: Place) {
    val ctx = LocalContext.current
    val screenH = LocalConfiguration.current.screenHeightDp
    val dist = vm.fix?.geo?.distanceTo(p.geo)
    val saved = vm.isSaved(p)
    Surface(
        shape = SheetShape, color = MaterialTheme.colorScheme.surface, shadowElevation = 12.dp,
        modifier = Modifier.fillMaxWidth().animateContentSize()
            .pointerInput(p) {
                detectVerticalDragGestures { _, drag ->
                    if (drag < -12) vm.sheetExpanded = true
                    if (drag > 12) { if (vm.sheetExpanded) vm.sheetExpanded = false else vm.clearSelection() }
                }
            },
    ) {
        Column(Modifier.navigationBarsPadding().heightIn(max = if (vm.sheetExpanded) (screenH * 0.82f).dp else (screenH * 0.5f).dp)) {
            SheetHandle(Modifier.clickable { vm.sheetExpanded = !vm.sheetExpanded })
            Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f).padding(top = 2.dp)) {
                    Text(p.name, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val sub = listOfNotNull(p.category.takeIf { it.isNotBlank() && it != p.name }, dist?.let { Format.distance(it, vm.miles) })
                    if (sub.isNotEmpty()) Text(sub.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (p.openingHours.isNotBlank()) OpenStatus(p.openingHours, Modifier.padding(top = 2.dp))
                    else if (!p.isPin && p.address.isNotBlank()) Text(p.address, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { vm.clearSelection() }) {
                    Box(Modifier.size(30.dp).clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Close, "Close", modifier = Modifier.size(18.dp))
                    }
                }
            }
            if (vm.placeLoading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).height(2.dp))
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { ActionPill("Directions", Icons.Filled.Directions, filled = true) { vm.directionsTo(p) } }
                if (vm.fix != null) item { ActionPill("Start", Icons.Filled.Navigation, filled = false) { vm.directionsTo(p); vm.pendingStart = true } }
                item { ActionPill(if (saved) "Saved" else "Save", if (saved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, filled = false) { vm.toggleSave(p) } }
                item { ActionPill("Share", Icons.Filled.Share, filled = false) { sharePlace(ctx, p) } }
                if (p.phone.isNotBlank()) item { ActionPill("Call", Icons.Filled.Call, filled = false) { open(ctx, "tel:${p.phone.replace(" ", "")}") } }
                if (p.website.isNotBlank()) item { ActionPill("Website", Icons.Filled.Language, filled = false) { open(ctx, fixUrl(p.website)) } }
            }
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (vm.isTransitStop(p)) { ThinDivider(); DeparturesBoard(vm) }
                ThinDivider()
                if (p.address.isNotBlank()) DetailRow(Icons.Filled.Place, p.address)
                if (p.openingHours.isNotBlank()) DetailRow(Icons.Filled.Schedule, prettyHours(p.openingHours))
                if (p.phone.isNotBlank()) DetailRow(Icons.Filled.Call, p.phone) { open(ctx, "tel:${p.phone.replace(" ", "")}") }
                if (p.website.isNotBlank()) DetailRow(Icons.Filled.Language, p.website.removePrefix("https://").removePrefix("http://").removeSuffix("/")) { open(ctx, fixUrl(p.website)) }
                if (p.cuisine.isNotBlank()) DetailRow(Icons.Filled.Restaurant, p.cuisine)
                if (p.wheelchair == "yes" || p.wheelchair == "limited") DetailRow(Icons.Filled.Accessible, if (p.wheelchair == "yes") "Wheelchair accessible entrance" else "Partly wheelchair accessible")
                DetailRow(Icons.Filled.MyLocation, "%.5f, %.5f".format(p.geo.lat, p.geo.lon), "Coordinates")
                ThinDivider()
                DetailRow(Icons.Filled.Home, "Set as Home") { vm.setLabel(p, "Home") }
                DetailRow(Icons.Filled.Work, "Set as Work") { vm.setLabel(p, "Work") }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

/** List of places for a category chip (Restaurants, Petrol...). */
@Composable
fun CategorySheet(vm: MainViewModel) {
    val c = vm.category ?: return
    val screenH = LocalConfiguration.current.screenHeightDp
    Surface(shape = SheetShape, color = MaterialTheme.colorScheme.surface, shadowElevation = 12.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.navigationBarsPadding().heightIn(max = (screenH * 0.48f).dp)) {
            SheetHandle()
            Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(categoryIcon(c.id), null, tint = categoryTint(c.id), modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text(c.label, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                if (vm.categoryLoading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                IconButton(onClick = { vm.clearCategory() }) { Icon(Icons.Filled.Close, "Close") }
            }
            LazyColumn(contentPadding = ListPadding) {
                itemsIndexed(vm.categoryResults, key = { i, it -> "$i${it.name}" }) { i, p ->
                    Row(Modifier.fillMaxWidth().clickable { vm.select(p, fromList = true) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val d = vm.fix?.geo?.distanceTo(p.geo)
                            Text(listOfNotNull(p.category.ifBlank { null }, p.cuisine.ifBlank { null }, d?.let { Format.distance(it, vm.miles) }).joinToString(" · "),
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (p.openingHours.isNotBlank()) OpenStatus(p.openingHours)
                            else if (p.address.isNotBlank()) Text(p.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        Spacer(Modifier.width(8.dp))
                        Surface(onClick = { vm.directionsTo(p) }, shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.size(40.dp)) {
                            Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.Directions, "Directions", tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(20.dp)) }
                        }
                    }
                    if (i < vm.categoryResults.lastIndex) ThinDivider(16.dp)
                }
            }
        }
    }
}

fun sharePlace(ctx: android.content.Context, p: Place) {
    val link = "https://www.openstreetmap.org/?mlat=${p.geo.lat}&mlon=${p.geo.lon}#map=18/${p.geo.lat}/${p.geo.lon}"
    val text = listOf(p.name, p.address, link).filter { it.isNotBlank() }.joinToString("\n")
    runCatching { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share place")) }
}

fun open(ctx: android.content.Context, uri: String) {
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private fun fixUrl(u: String) = if (u.startsWith("http")) u else "https://$u"

/** "Mo-Fr 08:00-18:00; Sa 09:00-13:00" -> "Mon–Fri 08:00–18:00 · Sat 09:00–13:00" */
private fun prettyHours(raw: String): String {
    val map = mapOf("Mo" to "Mon", "Tu" to "Tue", "We" to "Wed", "Th" to "Thu", "Fr" to "Fri", "Sa" to "Sat", "Su" to "Sun", "PH" to "Holidays")
    var s = raw
    map.forEach { (k, v) -> s = s.replace(Regex("\\b$k\\b"), v) }
    return s.replace("-", "–").replace(";", " ·").replace("24/7", "Open 24 hours")
}



/** Live departure board for a bus stop or station (Transitous, refreshed every 30 s). */
@Composable
private fun DeparturesBoard(vm: MainViewModel) {
    val cs = MaterialTheme.colorScheme
    val b = vm.departures
    Column(Modifier.padding(bottom = 6.dp)) {
        Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Departures", style = MaterialTheme.typography.titleMedium)
                if (b != null && b.stopName.isNotBlank()) Text(b.stopName, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1)
            }
            if (vm.departuresLoading) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            else if (b != null && b.departures.any { it.realTime }) Row(verticalAlignment = Alignment.CenterVertically) {
                Dot(com.rosestudios.derech.ui.theme.GColors.Green, 8.dp); Spacer(Modifier.width(4.dp))
                Text("Live", style = MaterialTheme.typography.labelMedium, color = com.rosestudios.derech.ui.theme.GColors.Green)
            }
        }
        when {
            b == null && !vm.departuresLoading -> Text("No departure times found for this stop", style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            b != null && b.departures.isEmpty() -> Text("No departures soon", style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            b != null -> b.departures.take(10).forEach { d ->
                val late = ((d.timeMs - d.scheduledMs) / 60000L).toInt()
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    LineChip(d.mode, d.line, d.color, d.textColor)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(d.headsign.ifBlank { d.line }, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (d.track.isNotBlank()) Text("Platform ${d.track}", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            if (d.cancelled) "Cancelled" else minutesUntil(d.timeMs), style = MaterialTheme.typography.titleSmall,
                            color = when {
                                d.cancelled -> com.rosestudios.derech.ui.theme.GColors.TrafficRed
                                d.realTime && late >= 2 -> com.rosestudios.derech.ui.theme.GColors.TrafficRed
                                d.realTime -> com.rosestudios.derech.ui.theme.GColors.Green
                                else -> cs.onSurface
                            },
                        )
                        Text(
                            when { d.cancelled -> clock(d.scheduledMs); d.realTime && late >= 2 -> "$late min late"; d.realTime -> "On time"; else -> "Scheduled" },
                            style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
