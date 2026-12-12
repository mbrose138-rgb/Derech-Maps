package com.rosestudios.derech.ui

import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.rosestudios.derech.data.AppMode
import com.rosestudios.derech.map.MapController
import com.rosestudios.derech.ui.theme.isDark
import kotlinx.coroutines.delay
import org.maplibre.android.maps.MapView

@Composable
fun DerechRoot(vm: MainViewModel) {
    val ctx = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val appDark = isDark(vm.themeMode)
    val density = LocalDensity.current
    var bottomH by remember { mutableStateOf(0.dp) }
    var topPx by remember { mutableStateOf(0) }
    var bottomPx by remember { mutableStateOf(0) }
    // Tell the map how much of it is hidden, so "centre on me" uses the part you can see
    LaunchedEffect(topPx, bottomPx, vm.screen, vm.pickingArea) {
        if (vm.screen == Screen.MAP && !vm.pickingArea) vm.setMapInsets(topPx, bottomPx)
    }

    LaunchedEffect(systemDark, vm.themeMode, vm.mapDarkMode) { vm.updateMapDark(systemDark) }
    LaunchedEffect(vm.message) { if (vm.message != null) { delay(2800); vm.message = null } }

    // Status bar icons follow what's under them
    val view = LocalView.current
    SideEffect {
        (ctx as? android.app.Activity)?.window?.let { w ->
            val c = WindowCompat.getInsetsController(w, view)
            val lightBg = when (vm.screen) { Screen.NAVIGATING -> false; Screen.MAP -> !appDark; else -> !appDark }
            c.isAppearanceLightStatusBars = lightBg
            c.isAppearanceLightNavigationBars = !appDark
        }
        view.keepScreenOn = vm.screen == Screen.NAVIGATING && vm.keepScreenOn
    }

    BackHandler(enabled = vm.screen != Screen.MAP || vm.pickingArea || vm.showGpsInfo || vm.showWhatsNew || vm.showUpdate || vm.selected != null || vm.category != null || vm.showLayers || vm.showSteps || vm.showItinerary || vm.sheetExpanded) {
        vm.back()
    }

    val voiceLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val text = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!text.isNullOrBlank()) { if (vm.screen != Screen.SEARCH) vm.openSearch(); vm.onQuery(text) }
    }
    val onVoice: () -> Unit = {
        runCatching {
            voiceLauncher.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a place or address"))
        }.onFailure { vm.message = "Voice search isn't available on this phone" }
    }

    Box(Modifier.fillMaxSize()) {
        MapHost(vm, systemDark)

        when (vm.screen) {
            Screen.MAP -> if (vm.pickingArea) AreaPicker(vm) else {
                Box(Modifier.onSizeChanged { topPx = it.height }) { MapTopBar(vm, onVoice) }
                MapButtons(vm, bottomH)
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().onSizeChanged { bottomH = with(density) { it.height.toDp() }; bottomPx = it.height }) {
                    val sel = vm.selected
                    when {
                        sel != null -> PlaceSheet(vm, sel)
                        vm.category != null -> CategorySheet(vm)
                        else -> BottomBar(vm)
                    }
                }
            }
            Screen.SEARCH -> SearchScreen(vm, onVoice)
            Screen.DIRECTIONS -> DirectionsScreen(vm)
            Screen.NAVIGATING -> {
                NavigationScreen(vm)
                if (vm.showSteps) vm.routes.firstOrNull()?.let { r ->
                    Box(Modifier.align(Alignment.BottomCenter)) { StepsSheet(vm, r) }
                }
                if (vm.showItinerary) vm.itineraries.getOrNull(vm.activeItinerary)?.let { itn ->
                    DragSheet(expanded = true, onExpandedChange = null, onDismiss = { vm.showItinerary = false },
                        modifier = Modifier.align(Alignment.BottomCenter), peek = 0.75f, elevation = 16.dp) { ItineraryDetail(vm, itn) }
                }
            }
            Screen.EMERGENCY -> EmergencyScreen(vm)
            Screen.OFFLINE -> OfflineScreen(vm)
            Screen.SAVED, Screen.SETTINGS -> {
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f)) {
                        if (vm.screen == Screen.SAVED) SavedScreen(vm, 0.dp) else SettingsScreen(vm, systemDark, 0.dp)
                    }
                    Box(Modifier.onSizeChanged { bottomH = with(density) { it.height.toDp() } }) { BottomBar(vm) }
                }
            }
        }

        if (vm.showLayers) LayersSheet(vm, systemDark)
        if (vm.showGpsInfo) GpsInfoSheet(vm)
        if (vm.showWhatsNew) WhatsNewSheet(vm)
        if (vm.showUpdate) UpdateDialog(vm)
        if (vm.showSetup && !vm.showWhatsNew && !vm.showUpdate) SetupSheet(vm)
        MessageBar(vm.message, if (vm.screen == Screen.NAVIGATING) 96.dp else bottomH)
    }
}

/** The MapLibre map view, kept alive for the whole app so it never reloads between screens. */
@Composable
private fun MapHost(vm: MainViewModel, systemDark: Boolean) {
    val ctx = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val mapView = remember { MapView(ctx).apply { onCreate(null) } }
    val controller = remember { MapController(ctx, mapView) }
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> { mapView.onPause(); vm.rememberCamera() }
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                else -> {}
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs); vm.detachMap() }
    }
    LaunchedEffect(controller) {
        vm.attachMap(controller, systemDark)
        controller.init(vm.mapStartGeo(), vm.mapStartZoom(), vm.mapDarkFor(systemDark), false) // footpaths always shown
    }
    AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())
}
