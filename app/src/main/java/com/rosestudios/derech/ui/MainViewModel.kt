package com.rosestudios.derech.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rosestudios.derech.BuildConfig
import com.rosestudios.derech.data.AppMode
import com.rosestudios.derech.data.Categories
import com.rosestudios.derech.data.Category
import com.rosestudios.derech.data.Fix
import com.rosestudios.derech.data.Geo
import com.rosestudios.derech.data.LocationTracker
import com.rosestudios.derech.data.MapDarkMode
import com.rosestudios.derech.data.Place
import com.rosestudios.derech.data.Prefs
import com.rosestudios.derech.data.Route
import com.rosestudios.derech.data.Routing
import com.rosestudios.derech.data.SavedPlace
import com.rosestudios.derech.data.Search
import com.rosestudios.derech.data.ThemeMode
import com.rosestudios.derech.data.Transit
import com.rosestudios.derech.data.TransitItinerary
import com.rosestudios.derech.data.DepartureBoard
import com.rosestudios.derech.data.TravelMode
import com.rosestudios.derech.data.Amenity
import com.rosestudios.derech.data.AlongRoute
import com.rosestudios.derech.data.Emergency
import com.rosestudios.derech.data.Weather
import com.rosestudios.derech.data.Wind
import com.rosestudios.derech.data.Zone
import com.rosestudios.derech.data.ZoneHit
import com.rosestudios.derech.data.Zones
import com.rosestudios.derech.nav.VoiceOption
import com.rosestudios.derech.data.OfflinePacks
import com.rosestudios.derech.data.PackManifest
import com.rosestudios.derech.data.PackRegion
import com.rosestudios.derech.data.FileState
import com.rosestudios.derech.data.Net
import com.rosestudios.derech.nav.TransitGuide
import com.rosestudios.derech.nav.TransitProgress
import com.rosestudios.derech.map.MapController
import com.rosestudios.derech.nav.NavProgress
import com.rosestudios.derech.nav.Navigator
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class Screen { MAP, SEARCH, DIRECTIONS, NAVIGATING, SAVED, SETTINGS, EMERGENCY, OFFLINE }
enum class Tab { EXPLORE, SAVED, SETTINGS }
/** Location button: free map -> follow you -> compass (map turns with the phone). */
enum class LocMode { FREE, CENTERED, COMPASS }

class MainViewModel(app: Application) : AndroidViewModel(app) {
    val prefs = Prefs(app)
    val tracker = LocationTracker(app, viewModelScope)
    private val navigator = Navigator(app)
    private var map: MapController? = null

    // ----- settings mirrored as state so the UI redraws -----
    var themeMode by mutableStateOf(prefs.themeMode); private set
    var dynamicColor by mutableStateOf(prefs.dynamicColor); private set
    var mapDarkMode by mutableStateOf(prefs.mapDark); private set
    var miles by mutableStateOf(prefs.miles); private set
    var voice by mutableStateOf(prefs.voice); private set
    var walkingVoice by mutableStateOf(prefs.walkingVoice); private set
    var avoidTolls by mutableStateOf(prefs.avoidTolls); private set
    var avoidMotorways by mutableStateOf(prefs.avoidMotorways); private set
    var avoidFerries by mutableStateOf(prefs.avoidFerries); private set
    var trafficDriving by mutableStateOf(prefs.trafficInDriving); private set
    var trafficWalking by mutableStateOf(prefs.trafficInWalking); private set
    var buildings3d by mutableStateOf(prefs.buildings3d); private set
    var userTomtomKey by mutableStateOf(prefs.tomtomKey); private set
    var keepScreenOn by mutableStateOf(prefs.keepScreenOn); private set
    var hikingTrails by mutableStateOf(prefs.hikingTrails); private set
    var van by mutableStateOf(prefs.van); private set
    var vanHeight by mutableStateOf(prefs.vanHeight); private set
    var vanWidth by mutableStateOf(prefs.vanWidth); private set
    var zoneWarnings by mutableStateOf(prefs.zoneWarnings); private set
    var avoidZonesAlways by mutableStateOf(prefs.avoidZones); private set
    var alongAmenities by mutableStateOf(prefs.alongAmenities); private set
    var voiceGender by mutableStateOf(prefs.voiceGender); private set
    var voiceName by mutableStateOf(prefs.voiceName); private set
    var ttsEngine by mutableStateOf(prefs.ttsEngine); private set
    var pauseMusic by mutableStateOf(prefs.pauseMusic); private set
    var wifiLocation by mutableStateOf(prefs.wifiLocation); private set
    var voiceOptions by mutableStateOf<List<VoiceOption>>(emptyList()); private set
    var engineOptions by mutableStateOf<List<Pair<String, String>>>(emptyList()); private set

    // route extras
    var zones by mutableStateOf<List<Zone>>(emptyList()); private set
    var zoneHit by mutableStateOf<ZoneHit?>(null); private set
    var avoidingZones by mutableStateOf(false); private set
    var zoneAheadM by mutableStateOf<Double?>(null); private set
    var along by mutableStateOf<List<Amenity>>(emptyList()); private set
    var wind by mutableStateOf<Wind?>(null); private set

    // offline
    val offline = OfflinePacks(app)
    var fullyOffline by mutableStateOf(prefs.fullyOffline); private set
    var useDownloaded by mutableStateOf(prefs.useDownloaded); private set
    var manifest by mutableStateOf(offline.cachedManifest()); private set
    var manifestLoading by mutableStateOf(false); private set
    var manifestError by mutableStateOf<String?>(null); private set
    var packStates by mutableStateOf<Map<String, FileState>>(emptyMap()); private set
    var allowMobileData by mutableStateOf(offline.allowMobileData()); private set
    var offlineUsedBytes by mutableStateOf(0L); private set

    // Offline directions engine (downloaded on demand, not part of the app)
    val engine = com.rosestudios.derech.data.RoutingEngine(app)
    var engineInstalled by mutableStateOf(engine.installed); private set
    /** Download progress 0..1 while the engine downloads, else null. */
    var engineProgress by mutableStateOf<Float?>(null); private set

    // World base map (zoom 0-6, about 40 MB)
    var worldInstalled by mutableStateOf(offline.worldInstalled()); private set
    var worldProgress by mutableStateOf<Float?>(null); private set
    /** First-start offer: offline directions and the world map. */
    var showSetup by mutableStateOf(!prefs.setupOffered)

    fun downloadWorld() {
        if (fullyOffline) { message = "Turn off Fully offline to download"; return }
        viewModelScope.launch {
            val m = manifest ?: offline.cachedManifest() ?: runCatching { offline.fetchManifest() }.getOrNull()?.also { manifest = it }
            offline.downloadWorld(m); refreshWorld()
        }
    }

    fun removeWorld() { offline.deleteWorld(); styleJsonCache.remove("world"); refreshWorld(); message = "World map removed" }

    private fun refreshWorld() {
        val st = offline.worldState()
        val was = worldInstalled
        worldInstalled = offline.worldInstalled()
        worldProgress = if (st.downloading) (if (st.total > 0) st.bytes.toFloat() / st.total else 0f) else null
        if (st.failed) message = "World map download failed. Try again"
        if (!was && worldInstalled) { message = "World map is ready"; styleJsonCache.remove("world"); map?.refreshStyle() }
    }

    /** From the first-start sheet. */
    fun finishSetup(directions: Boolean, world: Boolean) {
        prefs.setupOffered = true; showSetup = false
        if (directions && !engine.installed) downloadEngine()
        if (world && !offline.worldInstalled()) downloadWorld()
        if (directions || world) message = "Downloading in the background. You can keep using Derech"
    }

    // "Download any area"
    data class AreaJob(val id: String, val name: String, val done: Int, val total: Int, val bytes: Long, val error: String? = null, val routes: Boolean = false)
    var customAreas by mutableStateOf(offline.customAreas()); private set
    var pickingArea by mutableStateOf(false); private set
    var pickBox by mutableStateOf<DoubleArray?>(null); private set
    var areaJob by mutableStateOf<AreaJob?>(null); private set
    private var areaWork: kotlinx.coroutines.Job? = null
    private val styleJsonCache = HashMap<String, String?>()
    private val joining = java.util.Collections.synchronizedSet(HashSet<String>())
    private var screenBeforeOffline = Screen.SETTINGS

    // emergency
    var emergencyAddress by mutableStateOf(prefs.lastAddress); private set
    var emergencyHospital by mutableStateOf<Emergency.Hospital?>(null); private set
    var emergencyLoading by mutableStateOf(false); private set
    private var screenBeforeEmergency = Screen.MAP

    // ----- app state -----
    var mode by mutableStateOf(prefs.appMode); private set
    var screen by mutableStateOf(Screen.MAP); private set
    var tab by mutableStateOf(Tab.EXPLORE); private set
    var fix by mutableStateOf<Fix?>(null); private set
    var heading by mutableStateOf<Float?>(null); private set
    var mapBearing by mutableStateOf(0.0); private set
    /** How tilted the map is (0 = flat): drives the 3D / 2D button. */
    var mapTilt by mutableStateOf(0.0); private set
    var mapReady by mutableStateOf(false); private set
    var hasLocationPermission by mutableStateOf(false)
    var showLayers by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    var locMode by mutableStateOf(LocMode.FREE); private set
    private var lastCentre: Geo? = null
    /** No fresh position (GPS lost or location switched off): the dot turns grey. */
    var locationStale by mutableStateOf(false); private set
    var locationOn by mutableStateOf(true); private set
    var satellites by mutableStateOf<com.rosestudios.derech.data.Satellites?>(null); private set
    /** GPS details sheet (long-press the blue dot). */
    var showGpsInfo by mutableStateOf(false)
    /** "What's new" sheet, shown once after an update and from Settings. */
    var showWhatsNew by mutableStateOf(false)
    // in-app updates from GitHub
    val updater = com.rosestudios.derech.data.Updater(app)
    var update by mutableStateOf<com.rosestudios.derech.data.AppUpdate?>(null); private set
    var showUpdate by mutableStateOf(false)
    var updateChecking by mutableStateOf(false); private set
    var updateProgress by mutableStateOf<Float?>(null); private set
    var updateStatus by mutableStateOf<String?>(null); private set
    private var insetTop = 0
    private var insetBottom = 0
    private var insetJob: Job? = null

    // search
    var query by mutableStateOf(""); private set
    var suggestions by mutableStateOf<List<Place>>(emptyList()); private set
    var searching by mutableStateOf(false); private set
    /** Why the last search found nothing, when it was a problem rather than no matches. */
    var searchError by mutableStateOf<String?>(null); private set
    var recentQueries by mutableStateOf(prefs.loadQueries()); private set
    var recents by mutableStateOf(prefs.loadRecents()); private set
    private var searchJob: Job? = null

    // place sheet
    var selected by mutableStateOf<Place?>(null); private set
    var placeLoading by mutableStateOf(false); private set
    var sheetExpanded by mutableStateOf(false)

    // category results
    var category by mutableStateOf<Category?>(null); private set
    var categoryResults by mutableStateOf<List<Place>>(emptyList()); private set
    var categoryLoading by mutableStateOf(false); private set

    // saved
    var saved by mutableStateOf(prefs.loadSaved()); private set

    // directions
    var origin by mutableStateOf<Place?>(null); private set   // null = your location
    var destination by mutableStateOf<Place?>(null); private set
    var travelMode by mutableStateOf(if (prefs.appMode == AppMode.DRIVING) TravelMode.DRIVE else TravelMode.WALK); private set
    var routes by mutableStateOf<List<Route>>(emptyList()); private set
    var activeRoute by mutableIntStateOf(0); private set
    var routeLoading by mutableStateOf(false); private set
    var routeError by mutableStateOf<String?>(null); private set
    /** The shown routes were planned on the phone from a downloaded pack. */
    var routesOffline by mutableStateOf(false); private set
    var showSteps by mutableStateOf(false)
    /** Bottom sheets dragged up to full height. */
    var directionsExpanded by mutableStateOf(false)
    var stepsExpanded by mutableStateOf(false)
    var navExpanded by mutableStateOf(false)
    var pickingFor by mutableStateOf<String?>(null) // "origin" / "destination" / "Home" / "Work" while search is used to pick
    var pendingStart = false // "Start" on the place card: start navigating as soon as the route is ready

    // navigation
    var progress by mutableStateOf<NavProgress?>(null); private set
    var following by mutableStateOf(true); private set
    private var lastReroute = 0L

    // public transport
    var itineraries by mutableStateOf<List<TransitItinerary>>(emptyList()); private set
    var activeItinerary by mutableIntStateOf(0); private set
    var showItinerary by mutableStateOf(false)
    var transitProgress by mutableStateOf<TransitProgress?>(null); private set
    var departures by mutableStateOf<DepartureBoard?>(null); private set
    var departuresLoading by mutableStateOf(false); private set
    private var departuresJob: Job? = null
    private val transitGuide = TransitGuide(say = { navigator.speak(it) }, buzz = { vibrate() })
    private var centredOnce = false

    val tomtomKey: String get() = userTomtomKey.ifBlank { BuildConfig.TOMTOM_API_KEY }
    /** One traffic switch now that the map has no walk / drive mode. */
    val trafficOn: Boolean get() = trafficDriving
    val categories: List<Category> get() = Categories.all
    /** Directions tabs; the default one (first) comes from Settings > Directions start with. */
    val travelModes: List<TravelMode> get() = TravelMode.forAppMode(mode)
    val home: SavedPlace? get() = saved.firstOrNull { it.label == "Home" }
    val work: SavedPlace? get() = saved.firstOrNull { it.label == "Work" }

    init {
        Net.offline = prefs.fullyOffline
        com.rosestudios.derech.data.OfflineRouter.init(app)
        // Offline routes need both a downloaded routing pack and the offline directions engine
        Routing.localTar = { a, b -> if (engine.installed) offline.routingTarFor(a, b) else null }
        Routing.preferOffline = { fullyOffline || useDownloaded || !offline.online() }
        navigator.gender = prefs.voiceGender; navigator.voiceName = prefs.voiceName; navigator.pauseMusic = prefs.pauseMusic
        navigator.onVoicesReady = { voiceOptions = navigator.voices(); engineOptions = navigator.engines() }
        if (prefs.ttsEngine.isNotBlank()) navigator.initEngine(prefs.ttsEngine)
        tracker.wifiLookup = prefs.wifiLocation
        viewModelScope.launch { tracker.fix.collect { f -> fix = f; onFix(f) } }
        viewModelScope.launch { tracker.satellites.collect { satellites = it } }
        // Every few seconds: is the position still live? (grey dot when it isn't)
        viewModelScope.launch {
            while (true) {
                delay(2000)
                locationOn = tracker.locationOn()
                // Keep background downloads' progress up to date anywhere in the app
                if (engineProgress != null || worldProgress != null) { refreshEngine(); refreshWorld() }
                val stale = isStale(fix)
                if (stale != locationStale) { locationStale = stale; pushLocation() }
            }
        }
        // "What's new" once after an update
        val v = BuildConfig.VERSION_NAME.substringBefore('-')
        if (prefs.lastSeenVersion != v) {
            if (prefs.hasRunBefore) showWhatsNew = true
            prefs.lastSeenVersion = v
        }
        prefs.hasRunBefore = true
        // Look for a newer build twice a day at most
        if (System.currentTimeMillis() - updater.lastCheck > 12 * 3600_000L) viewModelScope.launch { delay(6000); checkForUpdate(manual = false) }
        viewModelScope.launch {
            tracker.heading.collect { h ->
                heading = h; pushLocation()
                val f = fix
                if (locMode == LocMode.COMPASS && f != null && h != null && screen == Screen.MAP) map?.rotateWith(f.geo, h)
                if (locMode == LocMode.COMPASS && h == null) { locMode = LocMode.CENTERED; map?.resetNorth() }
            }
        }
    }

    // ---------- map ----------

    fun attachMap(c: MapController, systemDark: Boolean) {
        map = c
        c.onReady = {
            mapReady = true
            c.setTraffic(trafficOn, tomtomKey, force = true)
            c.set3dBuildings(buildings3d)
            c.setHikingTrails(hikingTrails)
            c.setSelected(selected); c.setResults(categoryResults)
            pushRoutes(); pushLocation()
            selected?.let { c.moveTo(it.geo, 16.0, animate = false) }
        }
        c.onCameraMoved = { b, _, _ -> mapBearing = b }
        c.onTiltChanged = { mapTilt = it }
        c.styleProvider = { styleChoice() }
        c.onCameraIdle = { c.refreshStyle(); if (pickingArea) onAreaCameraIdle?.invoke() }
        c.onMapClick = { onMapTap() }
        c.onMapLongClick = { g -> dropPin(g) }
        c.onMeClick = { showGpsInfo = true }
        c.setInsets(insetTop, insetBottom)
        c.onPoiClick = { name, cls, g -> openPoi(name, cls, g) }
        c.onResultClick = { i -> categoryResults.getOrNull(i)?.let { select(it, fromList = true) } }
        c.onRouteClick = { i -> chooseRoute(i) }
        c.onUserGesture = {
            if (screen == Screen.NAVIGATING) following = false
            if (locMode != LocMode.FREE) { if (locMode == LocMode.COMPASS) map?.resetNorth(); locMode = LocMode.FREE }
        }
        updateMapDark(systemDark)
    }

    fun detachMap() { map = null; mapReady = false }

    fun mapDarkFor(systemDark: Boolean): Boolean = when (mapDarkMode) {
        MapDarkMode.ALWAYS_DARK -> true
        MapDarkMode.ALWAYS_LIGHT -> false
        MapDarkMode.WITH_THEME -> when (themeMode) { ThemeMode.DARK -> true; ThemeMode.LIGHT -> false; ThemeMode.SYSTEM -> systemDark }
    }

    fun updateMapDark(systemDark: Boolean) { map?.setDark(mapDarkFor(systemDark)) }

    /** A location shared from another app (geo: link). */
    fun openGeo(lat: Double, lon: Double, label: String?, query: String) {
        if (lat != 0.0 || lon != 0.0) {
            centredOnce = true
            screen = Screen.MAP; tab = Tab.EXPLORE
            val g = Geo(lat, lon)
            if (label != null) select(Place(label, g)) else dropPin(g)
            map?.moveTo(g, 16.0)
        } else if (query.isNotBlank()) {
            openSearch(); onQuery(query)
        }
    }

    fun mapStartGeo() = Geo(prefs.lastLat, prefs.lastLon)
    fun mapStartZoom() = prefs.lastZoom

    fun rememberCamera() {
        map?.target()?.let { prefs.lastLat = it.lat; prefs.lastLon = it.lon }
        map?.let { prefs.lastZoom = it.zoom() }
    }

    private fun onMapTap() {
        when {
            selected != null && screen == Screen.MAP -> clearSelection()
        }
    }

    fun resetNorth() = map?.resetNorth()
    /** 3D / 2D button. */
    fun toggleTilt() { map?.setTilted(mapTilt < 10) }

    // ---------- location ----------

    fun onPermission(granted: Boolean) {
        hasLocationPermission = granted
        if (granted) tracker.start(fast = true)
    }

    /** Old position: none for 30 s (GPS lost), or location switched off. */
    private fun isStale(f: Fix?): Boolean = f == null || !tracker.locationOn() || f.ageMs > 30_000

    private fun onFix(f: Fix?) {
        locationStale = isStale(f)
        pushLocation()
        if (f == null) return
        if (!centredOnce && screen == Screen.MAP && selected == null) { centredOnce = true; map?.moveTo(f.geo, 15.5) }
        prefetchHospitals(f.geo)
        // Follow mode: keep the blue dot in the middle as you move
        if (locMode == LocMode.CENTERED && screen == Screen.MAP && (lastCentre?.distanceTo(f.geo) ?: 99.0) > 8) { lastCentre = f.geo; map?.moveTo(f.geo) }
        if (screen == Screen.NAVIGATING) navStep(f)
    }

    private fun pushLocation() {
        val f = fix
        val p = progress
        val course = p?.courseDeg ?: f?.bearing
        // Only pass a heading while the compass is really sending readings (none on phones without one)
        val h = if (tracker.headingFresh()) heading else null
        // Navigating and on the route: the arrow sits on the line and slides along it
        val at = if (screen == Screen.NAVIGATING && p != null && onRoute) p.snapped else f?.geo
        map?.setMyLocation(at, f?.accuracyM ?: 0f, h, course, tracker.headingAccuracy.value, stale = locationStale)
    }

    /**
     * How much of the map the top bar and bottom sheet cover (px). Changes as sheets open, close
     * and are dragged; when following your location the map re-centres in the part you can see.
     */
    fun setMapInsets(top: Int, bottom: Int) {
        if (top == insetTop && bottom == insetBottom) return
        val grew = bottom > insetBottom + 40
        insetTop = top; insetBottom = bottom
        map?.setInsets(top, bottom)
        insetJob?.cancel()
        insetJob = viewModelScope.launch {
            delay(180) // wait until the sheet stops moving
            if (screen != Screen.MAP || pickingArea) return@launch
            val f = fix
            val sel = selected
            when {
                locMode == LocMode.CENTERED && f != null -> { lastCentre = f.geo; map?.moveTo(f.geo) }
                locMode == LocMode.COMPASS && f != null && heading != null -> map?.rotateWith(f.geo, heading!!)
                // A sheet came up over the chosen place: slide the map so the pin shows above it
                grew && sel != null && map?.isCovered(sel.geo) == true -> map?.moveTo(sel.geo)
            }
        }
    }

    /** Copy-ready description of where you are, for the GPS details sheet. */
    fun locationSourceLabel(f: Fix?): String = when (f?.source) {
        null -> "No position yet"
        "gps" -> "GPS"
        "fused" -> "GPS, Wi-Fi and mobile network"
        "network" -> "Wi-Fi and mobile network"
        "wifi" -> "Nearby Wi-Fi (BeaconDB)"
        "last" -> "Last known position"
        else -> f.source
    }

    fun openLocationSettings() {
        runCatching {
            getApplication<Application>().startActivity(android.content.Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun checkForUpdate(manual: Boolean = true) {
        if (updateChecking || fullyOffline) { if (manual && fullyOffline) message = "Turn off Fully offline to check for updates"; return }
        viewModelScope.launch {
            updateChecking = true; updateStatus = null
            runCatching { updater.check() }
                .onSuccess { u ->
                    update = u
                    updateStatus = if (u == null) "You have the latest version" else "Version ${u.versionName} (build ${u.versionCode}) is ready"
                    if (u != null) showUpdate = true else if (manual) message = "Derech is up to date"
                }
                .onFailure { e -> updateStatus = "Couldn't check (${shortError(e)})"; if (manual) message = updateStatus }
            updateChecking = false
        }
    }

    /** Download the new version, then open Android's installer. */
    fun installUpdate() {
        val u = update ?: return
        if (!updater.canInstall()) {
            message = "Allow Derech to install updates, then tap Update again"
            updater.openInstallPermission(); return
        }
        if (updateProgress != null) return
        val id = runCatching { updater.download(u) }.getOrElse { message = "Couldn't start the download"; return }
        viewModelScope.launch {
            updateProgress = 0f
            while (true) {
                delay(700)
                val p = updater.progress(id)
                if (p < 0) { updateProgress = null; message = "Update download failed. Try again"; return@launch }
                updateProgress = p
                if (p >= 1f) break
            }
            updateProgress = null; showUpdate = false
            if (!updater.sameSignature(u)) {
                message = "This build is signed with a different key. Uninstall Derech once, then install it"
            }
            runCatching { updater.install(u) }.onFailure { message = "Couldn't open the installer" }
        }
    }

    /** Share the location log (from GPS details), e.g. by WhatsApp or email. */
    fun shareLocationLog() {
        runCatching {
            getApplication<Application>().startActivity(android.content.Intent.createChooser(
                android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(android.content.Intent.EXTRA_SUBJECT, "Derech location log")
                    .putExtra(android.content.Intent.EXTRA_TEXT, tracker.logText()), "Send location log")
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun setWifiLocationPref(v: Boolean) { wifiLocation = v; prefs.wifiLocation = v; tracker.wifiLookup = v }

    fun myLocation() {
        if (!hasLocationPermission) { message = "Allow location access to see where you are"; return }
        val f = fix
        if (f == null) { message = if (tracker.gpsEnabled()) "Finding your location…" else "Turn on location in your phone's settings"; return }
        if (locationStale && !tracker.locationOn()) message = "Location is off. Showing where you were last"
        else if (locationStale) message = "Waiting for GPS. Showing your last position"
        if (screen == Screen.NAVIGATING) { following = true; return }
        when (locMode) {
            LocMode.FREE -> { map?.moveTo(f.geo, maxOf(map?.zoom() ?: 15.0, 15.5)); lastCentre = f.geo; locMode = LocMode.CENTERED }
            LocMode.CENTERED -> {
                val h = heading
                if (h == null || !tracker.headingFresh()) {
                    message = if (tracker.hasCompass) "Compass not ready yet. Move the phone in a figure 8" else "This phone has no compass sensor"
                    return
                }
                locMode = LocMode.COMPASS; map?.rotateWith(f.geo, h)
                message = "Compass mode: the map turns with you"
            }
            LocMode.COMPASS -> { locMode = LocMode.CENTERED; map?.resetNorth() }
        }
    }

    // ---------- mode ----------

    fun setAppMode(m: AppMode) {
        if (m == mode) return
        mode = m; prefs.appMode = m
        travelMode = if (m == AppMode.DRIVING) TravelMode.DRIVE else TravelMode.WALK
        if (m == AppMode.DRIVING && locMode == LocMode.COMPASS) { locMode = LocMode.CENTERED; map?.resetNorth() }
        map?.setTraffic(trafficOn, tomtomKey)
    }

    // ---------- navigation between screens ----------

    fun goTab(t: Tab) {
        tab = t
        screen = when (t) { Tab.EXPLORE -> Screen.MAP; Tab.SAVED -> Screen.SAVED; Tab.SETTINGS -> Screen.SETTINGS }
    }

    /** Back button. Returns false when the app should close. */
    fun back(): Boolean {
        when {
            showGpsInfo -> showGpsInfo = false
            showWhatsNew -> showWhatsNew = false
            showUpdate -> showUpdate = false
            pickingArea -> cancelAreaPick()
            showLayers -> showLayers = false
            stepsExpanded && showSteps -> stepsExpanded = false
            showSteps -> showSteps = false
            showItinerary -> showItinerary = false
            screen == Screen.EMERGENCY -> screen = screenBeforeEmergency
            screen == Screen.OFFLINE -> screen = screenBeforeOffline
            screen == Screen.NAVIGATING && navExpanded -> navExpanded = false
            screen == Screen.NAVIGATING -> stopNavigation()
            screen == Screen.SEARCH -> {
                screen = when (pickingFor) { "origin", "destination" -> Screen.DIRECTIONS; "Home", "Work" -> Screen.SAVED; else -> Screen.MAP }
                pickingFor = null
            }
            screen == Screen.DIRECTIONS && directionsExpanded -> directionsExpanded = false
            screen == Screen.DIRECTIONS -> closeDirections()
            screen == Screen.SAVED || screen == Screen.SETTINGS -> goTab(Tab.EXPLORE)
            sheetExpanded -> sheetExpanded = false
            selected != null -> { clearSelection() }
            category != null -> clearCategory()
            else -> return false
        }
        return true
    }

    // ---------- search ----------

    fun openSearch(pickFor: String? = null) {
        pickingFor = pickFor
        query = ""; suggestions = emptyList()
        screen = Screen.SEARCH
    }

    fun onQuery(q: String) {
        query = q
        searchJob?.cancel()
        if (q.isBlank()) { suggestions = emptyList(); searching = false; return }
        searchJob = viewModelScope.launch {
            delay(300)
            searching = true
            val r = searchAnywhere(q)
            // A slow answer for older text must not replace newer results
            if (query != q) return@launch
            suggestions = r
            searching = false
        }
    }

    /** The category a typed search means ("petrol station", "cash machine", "coffee near me"), if any. */
    val queryCategory: Category? get() = if (pickingFor == null) com.rosestudios.derech.data.CategoryWords.match(query) else null

    fun submitQuery() {
        val q = query.trim(); if (q.isBlank()) return
        recentQueries = (listOf(q) + recentQueries.filter { it != q }).take(15); prefs.storeQueries(recentQueries)
        queryCategory?.let { pickCategoryFromSearch(it); return }
        suggestions.firstOrNull()?.let { pickResult(it) } ?: run {
            viewModelScope.launch {
                searching = true
                val r = searchAnywhere(q)
                searching = false
                if (r.isEmpty()) message = "No results for \"$q\"" else pickResult(r.first())
            }
        }
    }

    fun pickResult(p: Place) {
        addRecent(p)
        when (pickingFor) {
            "origin" -> { origin = if (p.name == "Your location") null else p; pickingFor = null; screen = Screen.DIRECTIONS; loadRoutes() }
            "destination" -> { destination = p; pickingFor = null; screen = Screen.DIRECTIONS; loadRoutes() }
            "Home", "Work" -> { setLabel(p, pickingFor!!); pickingFor = null; screen = Screen.SAVED; tab = Tab.SAVED }
            "area" -> { pickingFor = null; screen = Screen.MAP; pickingArea = true; map?.moveTo(p.geo, 12.0) }
            else -> { screen = Screen.MAP; tab = Tab.EXPLORE; select(p) }
        }
    }

    fun pickCategoryFromSearch(c: Category) { screen = Screen.MAP; tab = Tab.EXPLORE; showCategory(c) }

    fun clearRecentQueries() { recentQueries = emptyList(); prefs.storeQueries(emptyList()) }

    private fun addRecent(p: Place) {
        if (p.isPin) return
        recents = (listOf(p) + recents.filter { it.name != p.name || it.geo.distanceTo(p.geo) > 30 }).take(20)
        prefs.storeRecents(recents)
    }

    // ---------- place sheet ----------

    fun select(p: Place, fromList: Boolean = false) {
        selected = p; sheetExpanded = false
        if (isTransitStop(p)) loadDepartures(p) else { departuresJob?.cancel(); departures = null }
        map?.setSelected(p)
        map?.moveTo(p.geo, if (fromList) null else maxOf(map?.zoom() ?: 15.0, 15.5))
        if (!fromList) clearCategoryResultsOnly()
        // Fill in hours, phone, website from OpenStreetMap if we don't have them
        if (!p.isPin && p.openingHours.isBlank() && p.phone.isBlank() && p.website.isBlank()) {
            viewModelScope.launch {
                placeLoading = true
                val d = runCatching { Search.details(p.name, p.geo) }.getOrNull()
                placeLoading = false
                if (d != null && selected?.name == p.name) selected = p.copy(
                    category = p.category.ifBlank { d.category }, address = p.address.ifBlank { d.address },
                    phone = d.phone, website = d.website, openingHours = d.openingHours, cuisine = d.cuisine, wheelchair = d.wheelchair,
                )
            }
        }
    }

    private fun openPoi(name: String, cls: String, g: Geo) {
        val base = Place(name = name, geo = g, category = com.rosestudios.derech.data.Format.tagLabel(cls), osmValue = cls)
        select(base, fromList = true)
        viewModelScope.launch {
            val addr = runCatching { Search.reverse(g) }.getOrNull()
            if (addr != null && selected?.name == name) selected = selected?.copy(address = selected?.address?.ifBlank { addr.address } ?: addr.address)
        }
    }

    fun dropPin(g: Geo) {
        val pin = Place(name = "Dropped pin", geo = g, address = "%.5f, %.5f".format(g.lat, g.lon), isPin = true)
        selected = pin; map?.setSelected(pin)
        viewModelScope.launch {
            val r = runCatching { Search.reverse(g) }.getOrNull()
            if (r != null && selected?.isPin == true && selected?.geo == g)
                selected = pin.copy(address = r.address.ifBlank { r.name }, category = "Dropped pin")
        }
    }

    fun clearSelection() { selected = null; sheetExpanded = false; map?.setSelected(null); departuresJob?.cancel(); departures = null }

    private val stopTags = setOf("bus_stop", "station", "tram_stop", "halt", "platform", "stop_position", "subway_entrance",
        "stop_area", "ferry_terminal", "bus_station", "bus", "railway", "tram", "subway", "rail", "light_rail")

    fun isTransitStop(p: Place) = !p.isPin && (p.osmValue in stopTags || p.osmKey == "railway" || p.osmKey == "public_transport")

    /** Live departures for a stop, refreshed every 30 seconds while its card is open. */
    private fun loadDepartures(p: Place) {
        departuresJob?.cancel(); departures = null
        departuresJob = viewModelScope.launch {
            var first = true
            while (selected?.geo == p.geo) {
                if (first) departuresLoading = true
                val b = runCatching { Transit.departures(p.geo) }.getOrNull()
                departuresLoading = false; first = false
                if (selected?.geo != p.geo) break
                if (b != null || departures == null) departures = b
                delay(30_000)
            }
        }
    }

    fun isSaved(p: Place) = saved.any { it.place.name == p.name && it.place.geo.distanceTo(p.geo) < 30 }

    fun toggleSave(p: Place) {
        saved = if (isSaved(p)) saved.filterNot { it.place.name == p.name && it.place.geo.distanceTo(p.geo) < 30 }
        else saved + SavedPlace(p)
        prefs.storeSaved(saved)
        message = if (isSaved(p)) "Saved to your places" else "Removed from saved"
    }

    fun setLabel(p: Place, label: String) {
        saved = saved.map { if (it.label == label) it.copy(label = "") else it }
            .filterNot { it.place.name == p.name && it.place.geo.distanceTo(p.geo) < 30 } + SavedPlace(p, label)
        prefs.storeSaved(saved)
        message = "$label set"
    }

    fun removeSaved(s: SavedPlace) { saved = saved - s; prefs.storeSaved(saved) }

    // ---------- categories ----------

    fun showCategory(c: Category) {
        category = c; clearSelection()
        val around = map?.target() ?: fix?.geo ?: return
        viewModelScope.launch {
            categoryLoading = true; categoryResults = emptyList(); map?.setResults(emptyList())
            val radius = if (c.id in setOf("petrol", "ev", "parking", "carwash", "hotels")) 5000 else 2000
            val r = if (fullyOffline) offline.nearby(c, around, radius).also { if (it.isEmpty() && !offline.hasSearch()) message = "Fully offline is on. Download this area in Offline areas to search it" }
            else try { Search.nearby(c, around, radiusM = radius) }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (e: Exception) { offline.nearby(c, around, radius).ifEmpty { message = "Couldn't load places (${shortError(e)})"; emptyList() } }
            categoryLoading = false
            if (category?.id != c.id) return@launch
            categoryResults = r
            map?.setResults(r)
            if (r.isEmpty()) message = "No ${c.label.lowercase()} found nearby"
            else map?.fit(r.take(15).map { it.geo } + listOfNotNull(fix?.geo), top = 380, bottom = 900)
        }
    }

    private fun clearCategoryResultsOnly() { category = null; categoryResults = emptyList(); map?.setResults(emptyList()) }
    fun clearCategory() = clearCategoryResultsOnly()

    // ---------- directions ----------

    fun directionsTo(p: Place) {
        destination = p; origin = null
        routes = emptyList(); activeRoute = 0; routeError = null; showSteps = false
        itineraries = emptyList(); activeItinerary = 0; showItinerary = false
        avoidingZones = false; zoneHit = null; along = emptyList(); wind = null
        screen = Screen.DIRECTIONS
        loadRoutes()
    }

    fun swapEnds() {
        val o = origin ?: fix?.let { Place("Your location", it.geo) }
        val d = destination
        origin = d; destination = o
        loadRoutes()
    }

    fun setTravel(t: TravelMode) { if (t != travelMode) { travelMode = t; loadRoutes() } }

    private fun originGeo(): Geo? = origin?.geo ?: fix?.geo

    fun loadRoutes() {
        val from = originGeo(); val to = destination?.geo
        if (to == null) return
        if (from == null) { routeError = "Waiting for your location. Or choose a starting point"; return }
        if (travelMode == TravelMode.TRANSIT) { loadTransit(from, to); return }
        itineraries = emptyList()
        viewModelScope.launch {
            routeLoading = true; routeError = null
            val drive = travelMode == TravelMode.DRIVE
            val exclude = if (drive && (avoidingZones || avoidZonesAlways) && zones.isNotEmpty()) Zones.toExclude(zones) else null
            val r = runCatching {
                Routing.route(from, to, travelMode, miles, Routing.Avoid(avoidTolls, avoidMotorways, avoidFerries),
                    vehicle = vehicle(), excludePolygons = exclude)
            }.getOrElse { e ->
                routeError = offlineRouteProblem(from, to, e)
                emptyList()
            }
            routeLoading = false
            routesOffline = r.isNotEmpty() && Routing.lastWasOffline
            if (r.isEmpty() && routeError == null) routeError = "No route found"
            routes = r; activeRoute = 0
            pushRoutes()
            r.firstOrNull()?.let { map?.fit(it.shape, top = 520, bottom = 700) }
            r.getOrNull(0)?.let { routeExtras(it, firstLoad = exclude == null) }
            if (pendingStart) { pendingStart = false; if (r.isNotEmpty()) startNavigation() }
        }
    }

    /** Explains why there's no route, especially when there's no signal. */
    private fun offlineRouteProblem(from: Geo, to: Geo, e: Throwable): String {
        val noSignal = fullyOffline || !offline.online() || e is java.net.UnknownHostException || e is java.net.ConnectException
        if (!noSignal) return "Couldn't find a route (${shortError(e)})"
        if (!engine.installed) return "No signal. Turn on offline directions in Offline areas to plan trips without signal"
        if (offline.routingTarFor(from, to) != null) return "Offline directions couldn't plan this trip (${e.message ?: shortError(e)})"
        // Which downloaded areas have routes, and which end is outside them
        val withRoutes = offline.allRegions().filter { r -> r.parts.any { it.part == "routing" && offline.partState(it).installed } }
        if (withRoutes.isEmpty()) return "No signal, and no area with offline directions is downloaded yet. Pick an area in Offline areas"
        val names = withRoutes.joinToString(", ") { it.name }
        val startIn = withRoutes.any { it.contains(from) }; val endIn = withRoutes.any { it.contains(to) }
        return when {
            !startIn && !endIn -> "No signal. Offline directions only work inside $names, and this trip is outside it"
            !startIn -> "No signal. The start is outside $names: offline directions need both ends inside one area"
            !endIn -> "No signal. The destination is outside $names: offline directions need both ends inside one area"
            else -> "No signal. The start and destination are in different downloaded areas: pick one area that covers both"
        }
    }

    private fun vehicle(): Routing.Vehicle? = if (travelMode == TravelMode.DRIVE && van) Routing.Vehicle(vanHeight, vanWidth) else null

    /** Zones for driving; water, toilets and wind for walks, hikes and rides. */
    private fun routeExtras(r: Route, firstLoad: Boolean) {
        along = emptyList(); wind = null; map?.setAlong(emptyList())
        if (travelMode == TravelMode.DRIVE) {
            if (!zoneWarnings && !avoidZonesAlways) { zoneHit = null; map?.setZones(emptyList()); return }
            viewModelScope.launch {
                val z = runCatching { Zones.around(r.shape) }.getOrDefault(zones)
                zones = z
                map?.setZones(z)
                zoneHit = Zones.firstEntry(r.shape, z)
                // "Always avoid": plan again around the zones the first time we learn about them
                if (avoidZonesAlways && firstLoad && zoneHit != null && z.isNotEmpty()) loadRoutes()
            }
        } else {
            zoneHit = null; map?.setZones(emptyList())
            if (alongAmenities && r.lengthM > 1200) viewModelScope.launch {
                val a = runCatching { AlongRoute.waterAndToilets(r.shape) }.getOrDefault(emptyList())
                along = a; map?.setAlong(a)
            }
            if (travelMode == TravelMode.CYCLE) viewModelScope.launch {
                wind = runCatching { Weather.windAt(r.shape[r.shape.size / 2]) }.getOrNull()
            }
        }
    }

    /** "Avoid zone" button: plan the drive again around low-emission / congestion zones. */
    fun avoidZones() {
        if (zones.isEmpty()) return
        avoidingZones = true
        loadRoutes()
        viewModelScope.launch {
            delay(4000)
            if (zoneHit != null) message = "Your destination is inside the zone, so it can't be avoided completely"
        }
    }

    private fun loadTransit(from: Geo, to: Geo) {
        viewModelScope.launch {
            routeLoading = true; routeError = null; routes = emptyList()
            val r = runCatching { Transit.plan(from, to) }
                .getOrElse { e -> routeError = "Couldn't load public transport (${shortError(e)})"; emptyList() }
            routeLoading = false
            if (r.isEmpty() && routeError == null) routeError = "No public transport found for this trip right now"
            itineraries = r; activeItinerary = 0; showItinerary = false
            pushRoutes()
            r.firstOrNull()?.let { map?.fit(it.legs.flatMap { l -> l.shape }, top = 520, bottom = 900) }
            if (pendingStart) { pendingStart = false; if (r.isNotEmpty()) startNavigation() }
        }
    }

    fun chooseItinerary(i: Int) {
        if (i !in itineraries.indices) return
        activeItinerary = i; showItinerary = true; pushRoutes()
        map?.fit(itineraries[i].legs.flatMap { it.shape }, top = 300, bottom = 900)
    }

    /**
     * Online search (Photon, then Nominatim), falling back to downloaded areas when the servers
     * can't be reached. Only "Fully offline" skips the internet: the phone's own "connected"
     * flag isn't trusted, because some phones report no internet when there is some.
     */
    private suspend fun searchAnywhere(q: String): List<Place> {
        val near = fix?.geo ?: map?.target()
        searchError = null
        if (fullyOffline) {
            val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { offline.search(q, near) }
            if (r.isEmpty() && !offline.hasSearch()) searchError = "Fully offline is on and no area is downloaded. Turn it off to search online."
            return r
        }
        return try {
            Search.search(q, near)
        } catch (e: kotlinx.coroutines.CancellationException) { throw e
        } catch (e: Exception) {
            val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { offline.search(q, near) }
            if (r.isEmpty()) searchError = "Search isn't working right now (${shortError(e)}). Check your internet and try again."
            r
        }
    }

    // ---------- offline areas ----------

    /** Online style, or the downloaded map when offline / inside a downloaded area. */
    private fun styleChoice(): Pair<String, String?> {
        val g = map?.target() ?: fix?.geo ?: mapStartGeo()
        val wantOffline = fullyOffline || useDownloaded || !offline.online()
        // No signal and no downloaded area here: the world map, if it's on the phone
        val r = if (wantOffline) offline.mapRegionAt(g) ?: offline.worldRegion.takeIf { !offline.online() || fullyOffline }?.takeIf { offline.worldInstalled() } else null
        if (r != null) {
            val json = styleJsonCache.getOrPut(r.id) { offline.offlineStyleJson(r) }
            if (json != null) return "offline:${r.id}" to json
        }
        return "online" to null
    }

    fun openOffline() {
        if (screen != Screen.OFFLINE) screenBeforeOffline = screen
        screen = Screen.OFFLINE
        refreshPackStates()
        loadManifest()
    }

    fun loadManifest() {
        if (fullyOffline) { manifestError = "Fully offline mode is on. Turn it off to download areas."; return }
        viewModelScope.launch {
            manifestLoading = true; manifestError = null
            runCatching { offline.fetchManifest() }
                .onSuccess { manifest = it }
                .onFailure { e -> manifestError = "Couldn't load the list of areas (${shortError(e)})" }
            manifestLoading = false
            refreshPackStates()
        }
    }

    /** Called every second while the Offline areas screen is open. */
    fun refreshPackStates() {
        val m = manifest ?: return
        val before = packStates
        packStates = m.regions.flatMap { r -> r.parts }.associate { it.file to offline.partState(it) } + (m.styleFile to offline.state(m.styleFile))
        // Split downloads: join the pieces once they've all arrived
        m.regions.flatMap { it.parts }.filter { packStates[it.file]?.needsJoin == true && it.file !in joining }.forEach { p ->
            joining += p.file
            viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { offline.join(p) }.onFailure { message = "Couldn't finish ${p.file}: not enough space?" }
                joining -= p.file
            }
        }
        offlineUsedBytes = offline.usedBytes() + engine.sizeBytes
        refreshEngine(); refreshWorld()
        // A map just finished: switch the map to it if we're inside that area
        val finished = packStates.any { (f, st) -> st.installed && before[f]?.installed == false }
        if (finished) { styleJsonCache.clear(); map?.refreshStyle() }
    }

    fun downloadRegion(r: PackRegion, parts: Set<String>) {
        val m = manifest ?: return
        if (!offline.styleInstalled() && packStates[m.styleFile]?.downloading != true) offline.download(m.styleFile, "Derech map style")
        val chosen = r.parts.filter { it.part in parts }
        // Split files need room for the pieces and the joined file at the same time
        val need = chosen.sumOf { if (it.chunks.isNotEmpty()) it.size * 2 else it.size } + 50_000_000
        if (offline.freeBytes() < need) {
            message = "Not enough space: needs about ${need / 1_000_000} MB free, the phone has ${offline.freeBytes() / 1_000_000} MB"
            return
        }
        chosen.forEach { p -> if (packStates[p.file]?.downloading != true) offline.download(p, "${r.name} ${p.part}") }
        // Routes without signal also need the directions engine
        if (chosen.any { it.part == "routing" } && !engine.installed) downloadEngine()
        message = "Downloading ${r.name}" + if (!allowMobileData) " (waits for Wi-Fi)" else ""
        refreshPackStates()
    }

    /** Leave Offline areas and let the user frame the area on the map. */
    fun startAreaPick() {
        if (fullyOffline) { message = "Turn off Fully offline to download"; return }
        if (areaJob != null && areaJob?.error == null) { message = "Already downloading an area"; return }
        pickingArea = true
        screen = Screen.MAP
        selected = null
        pickBox = map?.visibleBox()
        downloadedBoxes = downloadedAreaBoxes()
        map?.setDownloadedAreas(downloadedBoxes)
    }

    /** Areas already on the phone (their map), shown greyed out in the area picker. */
    var downloadedBoxes by mutableStateOf<List<Pair<String, DoubleArray>>>(emptyList()); private set

    private fun downloadedAreaBoxes(): List<Pair<String, DoubleArray>> =
        offline.allRegions().filter { r -> r.parts.any { it.part == "map" && offline.partState(it).installed } }.map { it.name to it.bbox }

    /** Put your blue dot in the middle of the picker's box (between the search bar and the bottom card). */
    fun centreAreaPicker(topPx: Int, bottomPx: Int) {
        map?.setInsets(topPx, bottomPx)
        insetTop = -1; insetBottom = -1 // so the normal map's insets are applied again afterwards
        map?.flatten()
        fix?.let { map?.moveTo(it.geo, 12.5) }
    }

    fun cancelAreaPick() { pickingArea = false; map?.setDownloadedAreas(emptyList()); screen = Screen.OFFLINE }

    /** Set by the area picker so the box is measured again whenever the map stops moving. */
    var onAreaCameraIdle: (() -> Unit)? = null

    /** Search for a town or place to download around (from the area picker). */
    fun searchForArea() { openSearch("area") }

    /** The box the user framed on screen (px), measured on the map. */
    fun updatePickBox(left: Float, top: Float, right: Float, bottom: Float) {
        pickBox = map?.boxFromScreen(left, top, right, bottom)
    }

    fun confirmArea(customName: String = "") {
        val box = pickBox ?: map?.visibleBox() ?: return
        val tiles = com.rosestudios.derech.data.AreaDownloader.tileCount(box)
        if (tiles > com.rosestudios.derech.data.AreaDownloader.MAX_TILES) { message = "That's too big. Zoom in a little"; return }
        val need = com.rosestudios.derech.data.AreaDownloader.estimateBytes(box) * 2 + 30_000_000
        if (offline.freeBytes() < need) { message = "Not enough space on the phone"; return }
        pickingArea = false
        map?.setDownloadedAreas(emptyList())
        screen = Screen.OFFLINE
        val m = manifest ?: offline.cachedManifest()
        if (!offline.styleInstalled() && m != null && packStates[m.styleFile]?.downloading != true) offline.download(m.styleFile, "Derech map style")
        val id = "area-" + System.currentTimeMillis()
        if (!engine.installed) downloadEngine()
        areaWork = viewModelScope.launch {
            val center = Geo((box[1] + box[3]) / 2, (box[0] + box[2]) / 2)
            val name = runCatching { Search.reverse(center) }.getOrNull()?.let { p ->
                p.address.split(",").map { it.trim() }.firstOrNull { it.isNotBlank() && !it.first().isDigit() } ?: p.name
            }?.takeIf { it.isNotBlank() }?.let { "Around $it" } ?: "My area ${customAreas.size + 1}"
            val finalName = customName.trim().ifBlank { name }
            areaJob = AreaJob(id, finalName, 0, tiles, 0)
            runCatching {
                com.rosestudios.derech.data.AreaDownloader.download(box, finalName,
                    java.io.File(offline.dir, "$id-map.pmtiles"), java.io.File(offline.dir, "$id-search.db")) { p ->
                    if (p.done % 8 == 0 || p.done == p.total)
                        viewModelScope.launch { areaJob = areaJob?.copy(done = p.done, total = p.total, bytes = p.bytes) }
                }
                offline.addCustomArea(id, finalName, box)
                // Then offline directions for the same area
                addRoutesFor(id, finalName, box)
            }.onSuccess {
                areaJob = null
                customAreas = offline.customAreas()
                styleJsonCache.clear(); map?.refreshStyle()
                offlineUsedBytes = offline.usedBytes()
                message = "$finalName is ready to use offline"
            }.onFailure { e ->
                areaJob = if (e is kotlinx.coroutines.CancellationException) null
                else areaJob?.copy(error = "Download stopped (${shortError(e)})")
            }
        }
    }

    /**
     * Offline directions for your own area: only the routing tiles that touch it are fetched from
     * the region pack around it (see AreaRoutes), so a town needs tens of MB, not all of England.
     */
    private suspend fun addRoutesFor(id: String, name: String, box: DoubleArray) {
        val m = manifest ?: offline.cachedManifest() ?: runCatching { offline.fetchManifest() }.getOrNull()?.also { manifest = it }
        if (m == null) { message = "$name: map ready. Offline directions couldn't be added right now"; return }
        val corners = listOf(Geo(box[1], box[0]), Geo(box[1], box[2]), Geo(box[3], box[0]), Geo(box[3], box[2]))
        val centre = Geo((box[1] + box[3]) / 2, (box[0] + box[2]) / 2)
        fun size(r: com.rosestudios.derech.data.PackRegion) = (r.bbox[2] - r.bbox[0]) * (r.bbox[3] - r.bbox[1])
        val withRoutes = m.regions.filter { r -> r.parts.any { it.part == "routing" } }
        val region = withRoutes.filter { r -> corners.all { r.contains(it) } }.minByOrNull(::size)
            ?: withRoutes.filter { it.contains(centre) }.minByOrNull(::size)
        if (region == null) { message = "$name: map ready. There are no offline directions for this part of the world yet"; return }
        val plan = runCatching { com.rosestudios.derech.data.AreaRoutes.plan(region, box) }.getOrElse { e ->
            if (e is kotlinx.coroutines.CancellationException) throw e
            message = "$name: map ready. Offline directions aren't ready on the server yet (${shortError(e)})"; return
        }
        // Areas in the same region share one routes file: only fetch tiles it doesn't have yet
        val shared = offline.sharedRoutesFile(region.id)
        val todo = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.rosestudios.derech.data.AreaRoutes.missing(plan, shared) }
        if (todo.tiles.isEmpty()) {
            offline.setAreaRoutes(id, region.id)
            message = "$name: directions were already downloaded with another area"
            return
        }
        if (offline.freeBytes() < todo.bytes + 50_000_000) { message = "$name: map ready. Not enough space for offline directions"; return }
        areaJob = areaJob?.copy(done = 0, total = 100, bytes = 0, routes = true)
        com.rosestudios.derech.data.OfflineRouter.close() // the routes file is about to change
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.rosestudios.derech.data.AreaRoutes.download(plan, shared) { done, total ->
                viewModelScope.launch { areaJob = areaJob?.copy(done = (done * 100 / total.coerceAtLeast(1)).toInt(), total = 100, bytes = done, routes = true) }
            }
        }
        offline.setAreaRoutes(id, region.id)
    }

    fun cancelAreaJob() { areaWork?.cancel(); areaWork = null; areaJob = null }

    fun deleteCustomArea(r: PackRegion) = viewModelScope.launch {
        com.rosestudios.derech.data.OfflineRouter.close() // its routes file may be removed
        offline.removeCustomArea(r.id)
        customAreas = offline.customAreas()
        styleJsonCache.remove(r.id); map?.refreshStyle()
        offlineUsedBytes = offline.usedBytes()
        message = "${r.name} deleted"
    }

    fun deleteRegion(r: PackRegion) = viewModelScope.launch {
        com.rosestudios.derech.data.OfflineRouter.close()
        r.parts.forEach { offline.delete(it) }
        styleJsonCache.clear(); refreshPackStates(); map?.refreshStyle()
        message = "${r.name} deleted"
    }

    fun downloadEngine() {
        if (fullyOffline) { message = "Turn off Fully offline to download"; return }
        runCatching { engine.startDownload() }.onFailure { message = "Couldn't start the download" }
        refreshEngine()
    }

    fun removeEngine() {
        engine.remove(); refreshEngine()
        message = "Offline directions removed"
    }

    private var unpacking = false
    private fun refreshEngine() {
        val st = engine.state()
        engineInstalled = engine.installed
        engineProgress = st?.takeIf { it in 0f..0.999f }
        if (st == -1f) message = "Offline directions download failed. Try again"
        if (st == 0.999f && !unpacking) {
            unpacking = true
            viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                val ok = engine.finishIfDownloaded()
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    unpacking = false; engineInstalled = engine.installed; engineProgress = null
                    if (ok) message = "Offline directions are ready"
                }
            }
        }
    }

    fun cancelPart(p: com.rosestudios.derech.data.PackPart) { offline.cancel(p); refreshPackStates() }

    fun setFullyOfflinePref(v: Boolean) {
        fullyOffline = v; prefs.fullyOffline = v; Net.offline = v
        if (v && trafficOn) map?.setTraffic(false, tomtomKey)
        if (!v) map?.setTraffic(trafficOn, tomtomKey)
        map?.refreshStyle()
        message = if (v) "Fully offline: only downloaded areas are used" else "Online again"
    }

    fun setUseDownloadedPref(v: Boolean) { useDownloaded = v; prefs.useDownloaded = v; map?.refreshStyle() }
    fun setAllowMobileDataPref(v: Boolean) { allowMobileData = v; offline.setAllowMobileData(v) }

    private fun shortError(e: Throwable): String = when (e) {
        is java.net.UnknownHostException -> "no internet"
        is java.net.SocketTimeoutException -> "server too slow"
        is java.net.ConnectException -> "can't reach the server"
        is javax.net.ssl.SSLException -> "secure connection failed. Is the phone's date and time right?"
        else -> e.message?.substringBefore(':')?.take(40) ?: "error"
    }

    fun chooseRoute(i: Int) {
        if (i !in routes.indices) return
        activeRoute = i; pushRoutes()
        zoneHit = Zones.firstEntry(routes[i].shape, zones)
    }

    private fun pushRoutes() {
        val show = screen == Screen.DIRECTIONS || screen == Screen.NAVIGATING
        val from = originGeo(); val to = destination?.geo
        if (travelMode == TravelMode.TRANSIT && show) {
            map?.setRoutes(emptyList(), 0, false, null)
            map?.setTransit(itineraries.getOrNull(activeItinerary), if (from != null && to != null) from to to else null)
            return
        }
        map?.setTransit(null, null)
        map?.setRoutes(
            if (show) (if (screen == Screen.NAVIGATING) listOfNotNull(routes.getOrNull(activeRoute)) else routes) else emptyList(),
            if (screen == Screen.NAVIGATING) 0 else activeRoute,
            walking = travelMode == TravelMode.WALK || travelMode == TravelMode.HIKE,
            ends = if (show && from != null && to != null) from to to else null,
        )
    }

    fun closeDirections() {
        screen = Screen.MAP; routes = emptyList(); showSteps = false; directionsExpanded = false
        itineraries = emptyList(); showItinerary = false
        zoneHit = null; along = emptyList(); wind = null; map?.setZones(emptyList()); map?.setAlong(emptyList())
        pushRoutes()
        // Back to the normal flat, north-up map
        map?.flatten(selected?.geo ?: fix?.geo)
    }

    // ---------- turn-by-turn ----------

    fun startNavigation() {
        if (travelMode == TravelMode.TRANSIT) { startTransit(); return }
        val r = routes.getOrNull(activeRoute) ?: return
        if (origin != null) { message = "Navigation starts from your location"; origin = null; loadRoutes(); return }
        if (fix == null) { message = "Waiting for your location"; return }
        routes = listOf(r); activeRoute = 0
        com.rosestudios.derech.nav.NavService.start(getApplication(), destination?.name.orEmpty()); onRoute = true
        screen = Screen.NAVIGATING; following = true; showSteps = false; navExpanded = false; directionsExpanded = false
        navigator.voiceOn = if (travelMode == TravelMode.DRIVE) voice else walkingVoice
        navigator.start(r)
        tracker.start(fast = true)
        map?.setNavArrow(true)
        pushRoutes()
        fix?.let { navStep(it) }
    }

    private fun startTransit() {
        val it = itineraries.getOrNull(activeItinerary) ?: return
        if (origin != null) { message = "Live guidance starts from your location"; origin = null; loadRoutes(); return }
        if (fix == null) { message = "Waiting for your location"; return }
        com.rosestudios.derech.nav.NavService.start(getApplication(), destination?.name.orEmpty()); onRoute = true
        screen = Screen.NAVIGATING; following = true; showSteps = false; showItinerary = false; navExpanded = false; directionsExpanded = false
        navigator.voiceOn = voice || walkingVoice
        transitGuide.start(it)
        tracker.start(fast = true)
        pushRoutes()
        fix?.let { f -> navStep(f) }
    }

    fun stopNavigation() {
        com.rosestudios.derech.nav.NavService.stop(getApplication())
        transitGuide.stop(); transitProgress = null
        navigator.stop(); progress = null
        map?.setNavArrow(false); map?.setRouteProgress(null); navExpanded = false
        screen = Screen.DIRECTIONS
        pushRoutes()
        routes.firstOrNull()?.let { map?.fit(it.shape, top = 520, bottom = 700) }
    }

    fun applyVoice() {
        navigator.voiceOn = when (travelMode) { TravelMode.DRIVE -> voice; TravelMode.TRANSIT -> voice || walkingVoice; else -> walkingVoice }
    }

    fun recentre() { following = true; fix?.let { navStep(it) } }

    /** Navigating and close enough to the route to draw you on it. */
    private var onRoute = true

    private fun navStep(f: Fix) {
        if (travelMode == TravelMode.TRANSIT) {
            val tp = transitGuide.update(f, miles) ?: return
            transitProgress = tp
            if (following) map?.follow(f.geo, null, driving = false, speedMps = f.speedMps)
            if (tp.arrived) viewModelScope.launch { delay(4000); if (screen == Screen.NAVIGATING) stopNavigation() }
            return
        }
        val p = navigator.update(f, miles) ?: return
        progress = p
        tracker.note("nav: along ${p.remainingM.toInt()}m left, off route ${p.offRouteM.toInt()}m, trusted ${p.trusted}, arrived ${p.arrived}")
        // On or off the line, with a margin so the arrow doesn't flick between the road and the raw GPS
        onRoute = if (onRoute) p.offRouteM < 45 else p.offRouteM < 25
        val hit = zoneHit
        val r0 = routes.firstOrNull()
        zoneAheadM = if (hit != null && r0 != null && travelMode == TravelMode.DRIVE && zoneWarnings) {
            val total = r0.shape.zipWithNext().sumOf { (a, b) -> a.distanceTo(b) }
            (hit.distanceAlongM - (total - p.remainingM)).takeIf { it in 0.0..1500.0 }
        } else null
        zoneAheadM?.let { d -> if (d < 900) navigator.speak("In ${com.rosestudios.derech.data.Format.distance(d, miles)}, you enter the ${hit?.zone?.name}. Charges may apply.", "zone") }
        pushLocation()
        // The line behind you disappears as you go, like Google
        if (onRoute) map?.setRouteProgress(p.snapped)
        if (following) map?.follow(if (onRoute) p.snapped else f.geo, if (onRoute) p.courseDeg else f.bearing ?: p.courseDeg, travelMode == TravelMode.DRIVE, f.speedMps)
        if (p.arrived) { message = "You have arrived"; viewModelScope.launch { delay(4000); if (screen == Screen.NAVIGATING) stopNavigation() } }
        // Off route: plan again from here (at most every 15 s)
        val limit = if (travelMode == TravelMode.DRIVE) 60.0 else 40.0
        // Only from a good fix: a rough reading far from the road isn't you leaving the route
        if (p.trusted && f.accuracyM <= 40f && p.offRouteM > limit && System.currentTimeMillis() - lastReroute > 15000) {
            lastReroute = System.currentTimeMillis()
            val to = destination?.geo ?: return
            viewModelScope.launch {
                val ex = if (travelMode == TravelMode.DRIVE && (avoidingZones || avoidZonesAlways) && zones.isNotEmpty()) Zones.toExclude(zones) else null
                val r = runCatching { Routing.route(f.geo, to, travelMode, miles, Routing.Avoid(avoidTolls, avoidMotorways, avoidFerries), alternates = 0,
                    vehicle = vehicle(), excludePolygons = ex) }.getOrNull()
                r?.firstOrNull()?.let { nr ->
                    routes = listOf(nr); navigator.start(nr); map?.setRouteProgress(null); pushRoutes()
                    zoneHit = Zones.firstEntry(nr.shape, zones)
                    navigator.speak("Rerouting")
                }
            }
        }
    }

    // ---------- settings ----------

    fun setTheme(m: ThemeMode) { themeMode = m; prefs.themeMode = m }
    fun setDynamic(v: Boolean) { dynamicColor = v; prefs.dynamicColor = v }
    fun setMapDark(m: MapDarkMode) { mapDarkMode = m; prefs.mapDark = m }
    fun setMilesPref(v: Boolean) { miles = v; prefs.miles = v }
    fun setVoicePref(v: Boolean) { voice = v; prefs.voice = v }
    fun setWalkingVoicePref(v: Boolean) { walkingVoice = v; prefs.walkingVoice = v }
    fun setAvoidTollsPref(v: Boolean) { avoidTolls = v; prefs.avoidTolls = v; if (screen == Screen.DIRECTIONS) loadRoutes() }
    fun setAvoidMotorwaysPref(v: Boolean) { avoidMotorways = v; prefs.avoidMotorways = v; if (screen == Screen.DIRECTIONS) loadRoutes() }
    fun setAvoidFerriesPref(v: Boolean) { avoidFerries = v; prefs.avoidFerries = v; if (screen == Screen.DIRECTIONS) loadRoutes() }
    fun setKeepScreenOnPref(v: Boolean) { keepScreenOn = v; prefs.keepScreenOn = v }

    fun setTraffic(on: Boolean) = setTrafficFor(AppMode.DRIVING, on)

    fun setTrafficFor(m: AppMode, on: Boolean) {
        if (on && tomtomKey.isBlank()) { message = "Add a TomTom key in Settings to see live traffic"; return }
        if (m == AppMode.DRIVING) { trafficDriving = on; prefs.trafficInDriving = on } else { trafficWalking = on; prefs.trafficInWalking = on }
        map?.setTraffic(trafficOn, tomtomKey)
    }

    fun setVanPref(on: Boolean) { van = on; prefs.van = on; if (screen == Screen.DIRECTIONS) loadRoutes() }
    fun setVanSize(heightM: Double, widthM: Double) {
        vanHeight = heightM.coerceIn(1.5, 5.0); vanWidth = widthM.coerceIn(1.5, 3.0)
        prefs.vanHeight = vanHeight; prefs.vanWidth = vanWidth
    }
    fun setZoneWarningsPref(v: Boolean) { zoneWarnings = v; prefs.zoneWarnings = v }
    fun setAvoidZonesPref(v: Boolean) { avoidZonesAlways = v; prefs.avoidZones = v; if (screen == Screen.DIRECTIONS) loadRoutes() }
    fun setAlongPref(v: Boolean) { alongAmenities = v; prefs.alongAmenities = v }

    fun chooseVoiceGender(g: String) {
        voiceGender = g; prefs.voiceGender = g
        voiceName = ""; prefs.voiceName = ""
        navigator.gender = g; navigator.voiceName = ""; navigator.applyVoice(); navigator.test()
    }
    fun chooseVoice(name: String) {
        voiceName = name; prefs.voiceName = name
        navigator.voiceName = name; navigator.applyVoice(); navigator.test()
    }
    fun chooseEngine(pkg: String) {
        ttsEngine = pkg; prefs.ttsEngine = pkg
        voiceName = ""; prefs.voiceName = ""; navigator.voiceName = ""
        voiceOptions = emptyList()
        navigator.initEngine(pkg)
    }
    fun setPauseMusicPref(v: Boolean) { pauseMusic = v; prefs.pauseMusic = v; navigator.pauseMusic = v }
    fun testVoice() { navigator.test() }
    fun previewVoice(name: String) { navigator.preview(name) }
    fun refreshVoices() { voiceOptions = navigator.voices(); engineOptions = navigator.engines() }

    // ---------- emergency ----------

    fun openEmergency() {
        if (screen != Screen.EMERGENCY) screenBeforeEmergency = screen
        screen = Screen.EMERGENCY
        val f = fix
        // Offline first: last saved hospitals and address
        if (f != null) emergencyHospital = Emergency.best(Emergency.fromJson(prefs.hospitalsCache), f.geo)
        if (f == null) return
        viewModelScope.launch {
            emergencyLoading = true
            runCatching { Search.reverse(f.geo) }.getOrNull()?.let { a ->
                val addr = a.address.ifBlank { a.name }
                if (addr.isNotBlank()) { emergencyAddress = addr; prefs.lastAddress = addr }
            }
            runCatching { Emergency.hospitals(f.geo) }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { list ->
                prefs.hospitalsCache = Emergency.toJson(list)
                emergencyHospital = Emergency.best(list, f.geo)
            }
            emergencyLoading = false
        }
    }

    /** Save nearby hospitals while online so the emergency card works later without signal. */
    private var hospitalsPrefetched = false
    private fun prefetchHospitals(g: Geo) {
        if (hospitalsPrefetched) return
        hospitalsPrefetched = true
        viewModelScope.launch {
            delay(8000)
            runCatching { Emergency.hospitals(g) }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { prefs.hospitalsCache = Emergency.toJson(it) }
        }
    }

    fun setHiking(on: Boolean) { hikingTrails = on; prefs.hikingTrails = on; map?.setHikingTrails(on) }

    @Suppress("DEPRECATION")
    private fun vibrate() {
        runCatching {
            val v = getApplication<Application>().getSystemService(android.os.Vibrator::class.java)
            v?.vibrate(android.os.VibrationEffect.createWaveform(longArrayOf(0, 350, 150, 350), -1))
        }
    }

    fun set3d(on: Boolean) { buildings3d = on; prefs.buildings3d = on; map?.set3dBuildings(on) }

    fun setTomtomKey(k: String) {
        userTomtomKey = k.trim(); prefs.tomtomKey = k
        map?.setTraffic(trafficOn, tomtomKey, force = true)
    }

    override fun onCleared() {
        com.rosestudios.derech.nav.NavService.stop(getApplication()); departuresJob?.cancel(); navigator.shutdown(); tracker.stop()
        super.onCleared()
    }
}
