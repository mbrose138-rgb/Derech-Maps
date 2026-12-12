package com.rosestudios.derech.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.LocationSearching
import androidx.compose.material.icons.filled.LocationDisabled
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.rosestudios.derech.data.AppMode
import com.rosestudios.derech.ui.theme.GColors

/** Top of the map: Google's floating search pill, then the mode switch and category chips. */
@Composable
fun MapTopBar(vm: MainViewModel, onVoice: () -> Unit) {
    Column(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 8.dp)) {
        Surface(
            onClick = { vm.openSearch() }, shape = PillShape, color = MaterialTheme.colorScheme.surface, shadowElevation = 4.dp,
            modifier = Modifier.padding(horizontal = 12.dp).fillMaxWidth().height(48.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(14.dp))
                Icon(Icons.Filled.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Text(
                    "Search here",
                    style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, modifier = Modifier.weight(1f),
                )
                if (vm.fullyOffline) Icon(Icons.Filled.CloudOff, "Fully offline", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                IconButton(onClick = onVoice) { Icon(Icons.Filled.Mic, "Voice search", tint = MaterialTheme.colorScheme.primary) }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            LazyRow(
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(vm.categories, key = { it.id }) { c ->
                    CategoryChip(c, vm.category?.id == c.id) { if (vm.category?.id == c.id) vm.clearCategory() else vm.showCategory(c) }
                }
            }
        }
    }
}

/** Right-hand map buttons: compass (only when rotated), layers, my location; directions on the home screen. */
@Composable
fun BoxScope.MapButtons(vm: MainViewModel, bottomPadding: androidx.compose.ui.unit.Dp) {
    Column(
        Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 112.dp, end = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.End,
    ) {
        AnimatedVisibility(vm.mapBearing > 1 && vm.mapBearing < 359, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
            MapFab(Icons.Filled.Navigation, "Face north", size = 40.dp, tint = GColors.Red, iconRotation = -vm.mapBearing.toFloat()) { vm.resetNorth() }
        }
        MapFab(Icons.Filled.Layers, "Map details", size = 40.dp) { vm.showLayers = true }
        // 3D / 2D: tilt the map or lay it flat again
        Surface(onClick = { vm.toggleTilt() }, shape = CircleShape, color = MaterialTheme.colorScheme.surface, shadowElevation = 3.dp, modifier = Modifier.size(40.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Text(if (vm.mapTilt < 10) "3D" else "2D", style = MaterialTheme.typography.labelLarge,
                    color = if (vm.mapTilt < 10) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary)
            }
        }
    }
    Column(
        Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = bottomPadding + 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.End,
    ) {
        val (locIcon, locTint, locDesc) = if (!vm.locationOn) Triple(Icons.Filled.LocationDisabled, MaterialTheme.colorScheme.onSurfaceVariant, "Location is off")
        else when (vm.locMode) {
            LocMode.FREE -> Triple(Icons.Filled.LocationSearching, MaterialTheme.colorScheme.onSurfaceVariant, "Show your location")
            LocMode.CENTERED -> Triple(Icons.Filled.MyLocation, MaterialTheme.colorScheme.primary, "Compass mode")
            LocMode.COMPASS -> Triple(Icons.Filled.Explore, MaterialTheme.colorScheme.primary, "Leave compass mode")
        }
        MapFab(locIcon, locDesc, size = 48.dp, tint = locTint) { vm.myLocation() }
        if (vm.selected == null && vm.category == null) {
            Surface(
                onClick = { vm.openSearch() }, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primary,
                shadowElevation = 4.dp, modifier = Modifier.size(56.dp),
            ) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.Directions, "Directions", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(28.dp)) }
            }
        }
    }
}

/** Google Maps-style bottom bar. */
@Composable
fun BottomBar(vm: MainViewModel) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp,
        windowInsets = WindowInsets.navigationBars, modifier = Modifier.height(64.dp + navBarHeight()),
    ) {
        item(vm, Tab.EXPLORE, "Explore", Icons.Filled.Explore, Icons.Outlined.Explore)
        item(vm, Tab.SAVED, "Saved", Icons.Filled.Bookmark, Icons.Filled.BookmarkBorder)
        item(vm, Tab.SETTINGS, "Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.item(vm: MainViewModel, t: Tab, label: String, on: ImageVector, off: ImageVector) {
    val sel = vm.tab == t
    NavigationBarItem(
        selected = sel, onClick = { vm.goTab(t) },
        icon = { Icon(if (sel) on else off, label) },
        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
    )
}

@Composable
fun navBarHeight(): androidx.compose.ui.unit.Dp {
    val d = androidx.compose.ui.platform.LocalDensity.current
    return with(d) { WindowInsets.navigationBars.getBottom(d).toDp() }
}

/** Snackbar-style message at the bottom. */
@Composable
fun BoxScope.MessageBar(text: String?, bottom: androidx.compose.ui.unit.Dp) {
    AnimatedVisibility(
        visible = text != null, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut(),
        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = bottom + 12.dp, start = 12.dp, end = 72.dp),
    ) {
        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.inverseSurface, contentColor = MaterialTheme.colorScheme.inverseOnSurface, shadowElevation = 4.dp) {
            Text(text ?: "", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp))
        }
    }
}

