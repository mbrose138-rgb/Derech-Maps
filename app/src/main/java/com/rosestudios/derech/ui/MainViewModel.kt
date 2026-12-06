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
import com.rosestudios.derech.data.TravelMode
import com.rosestudios.derech.map.MapController
import com.rosestudios.derech.nav.NavProgress
import com.rosestudios.derech.nav.Navigator
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class Screen { MAP, SEARCH, DIRECTIONS, NAVIGATING, SAVED, SETTINGS }
enum class Tab { EXPLORE, SAVED, SETTINGS }

class MainViewModel(app: Application) : AndroidViewModel(app) {
    val prefs = Prefs(app)
    val tracker = LocationTracker(app)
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

    // ----- app state -----
    var mode by mutableStateOf(prefs.appMode); private set
    var screen by mutableStateOf(Screen.MAP); private set
    var tab by mutableStateOf(Tab.EXPLORE); private set
    var fix by mutableStateOf<Fix?>(null); private set
    var heading by mutableStateOf<Float?>(null); private set
    var mapBearing by mutableStateOf(0.0); private set
    var mapReady by mutableStateOf(false); private set
    var hasLocationPermission by mutableStateOf(false)
    var showLayers by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)

    // search
    var query by mutableStateOf(""); private set
    var suggestions by mutableStateOf<List<Place>>(emptyList()); private set
    var searching by mutableStateOf(false); private set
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
    var showSteps by mutableStateOf(false)
    var pickingFor by mutableStateOf<String?>(null) // "origin" / "destination" / "Home" / "Work" while search is used to pick
    var pendingStart = false // "Start" on the place card: start navigating as soon as the route is ready

    // navigation
    var progress by mutableStateOf<NavProgress?>(null); private set
    var following by mutableStateOf(true); private set
    private var lastReroute = 0L
    private var centredOnce = false

    val tomtomKey: String get() = userTomtomKey.ifBlank { BuildConfig.TOMTOM_API_KEY }
    val trafficOn: Boolean get() = if (mode == AppMode.DRIVING) trafficDriving else trafficWalking
    val categories: List<Category> get() = if (mode == AppMode.DRIVING) Categories.driving else Categories.walking
    val home: SavedPlace? get() = saved.firstOrNull { it.label == "Home" }
    val work: SavedPlace? get() = saved.firstOrNull { it.label == "Work" }

    init {
        viewModelScope.launch { tracker.fix.collect { f -> fix = f; onFix(f) } }
        viewModelScope.launch { tracker.heading.collect { h -> heading = h; pushLocation() } }
    }

    // ---------- map ----------

    fun attachMap(c: MapController, systemDark: Boolean) {
        map = c
        c.onReady = {
            mapReady = true
            c.setTraffic(trafficOn, tomtomKey, force = true)
            c.set3dBuildings(buildings3d)
            c.setSelected(selected); c.setResults(categoryResults)
            pushRoutes(); pushLocation()
            selected?.let { c.moveTo(it.geo, 16.0, animate = false) }
        }
        c.onCameraMoved = { b, _, _ -> mapBearing = b }
        c.onMapClick = { onMapTap() }
        c.onMapLongClick = { g -> dropPin(g) }
        c.onPoiClick = { name, cls, g -> openPoi(name, cls, g) }
        c.onResultClick = { i -> categoryResults.getOrNull(i)?.let { select(it, fromList = true) } }
        c.onRouteClick = { i -> chooseRoute(i) }
        c.onUserGesture = { if (screen == Screen.NAVIGATING) following = false }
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

    // ---------- location ----------

    fun onPermission(granted: Boolean) {
        hasLocationPermission = granted
        if (granted) tracker.start(fast = true)
    }

    private fun onFix(f: Fix?) {
        pushLocation()
        if (f == null) return
        if (!centredOnce && screen == Screen.MAP && selected == null) { centredOnce = true; map?.moveTo(f.geo, 15.5) }
        if (screen == Screen.NAVIGATING) navStep(f)
    }

    private fun pushLocation() {
        val f = fix
        val course = progress?.courseDeg ?: f?.bearing
        map?.setMyLocation(f?.geo, f?.accuracyM ?: 0f, heading, course)
    }

    fun myLocation() {
        if (!hasLocationPermission) { message = "Allow location access to see where you are"; return }
        val f = fix
        if (f == null) { message = if (tracker.gpsEnabled()) "Finding your location…" else "Turn on location in your phone's settings"; return }
        if (screen == Screen.NAVIGATING) { following = true; return }
        map?.moveTo(f.geo, maxOf(map?.zoom() ?: 15.0, 15.5))
    }

    // ---------- mode ----------

    fun setAppMode(m: AppMode) {
        if (m == mode) return
        mode = m; prefs.appMode = m
        travelMode = if (m == AppMode.DRIVING) TravelMode.DRIVE else TravelMode.WALK
        map?.setDriving(m == AppMode.DRIVING)
        map?.setTraffic(trafficOn, tomtomKey)
        if (category != null) clearCategory()
    }

    // ---------- navigation between screens ----------

    fun goTab(t: Tab) {
        tab = t
        screen = when (t) { Tab.EXPLORE -> Screen.MAP; Tab.SAVED -> Screen.SAVED; Tab.SETTINGS -> Screen.SETTINGS }
    }

    /** Back button. Returns false when the app should close. */
    fun back(): Boolean {
        when {
            showLayers -> showLayers = false
            showSteps -> showSteps = false
            screen == Screen.NAVIGATING -> stopNavigation()
            screen == Screen.SEARCH -> {
                screen = when (pickingFor) { "origin", "destination" -> Screen.DIRECTIONS; "Home", "Work" -> Screen.SAVED; else -> Screen.MAP }
                pickingFor = null
            }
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
            suggestions = runCatching { Search.search(q, fix?.geo ?: map?.target()) }.getOrElse { message = "Search isn't available right now"; emptyList() }
            searching = false
        }
    }

    fun submitQuery() {
        val q = query.trim(); if (q.isBlank()) return
        recentQueries = (listOf(q) + recentQueries.filter { it != q }).take(15); prefs.storeQueries(recentQueries)
        suggestions.firstOrNull()?.let { pickResult(it) } ?: run {
            viewModelScope.launch {
                searching = true
                val r = runCatching { Search.search(q, fix?.geo ?: map?.target()) }.getOrDefault(emptyList())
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
        val base = Place(name = name, geo = g, category = com.rosestudios.derech.data.Format.tagLabel(cls))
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

    fun clearSelection() { selected = null; sheetExpanded = false; map?.setSelected(null) }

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
            val r = runCatching { Search.nearby(c, around, radiusM = if (mode == AppMode.DRIVING) 5000 else 1500) }
                .getOrElse { message = "Couldn't load places. Check your connection"; emptyList() }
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
        viewModelScope.launch {
            routeLoading = true; routeError = null
            val r = runCatching {
                Routing.route(from, to, travelMode, miles, Routing.Avoid(avoidTolls, avoidMotorways, avoidFerries))
            }.getOrElse { routeError = "Couldn't find a route. Check your connection"; emptyList() }
            routeLoading = false
            if (r.isEmpty() && routeError == null) routeError = "No route found"
            routes = r; activeRoute = 0
            pushRoutes()
            r.firstOrNull()?.let { map?.fit(it.shape, top = 520, bottom = 700) }
            if (pendingStart) { pendingStart = false; if (r.isNotEmpty()) startNavigation() }
        }
    }

    fun chooseRoute(i: Int) { if (i in routes.indices) { activeRoute = i; pushRoutes() } }

    private fun pushRoutes() {
        val show = screen == Screen.DIRECTIONS || screen == Screen.NAVIGATING
        val from = originGeo(); val to = destination?.geo
        map?.setRoutes(
            if (show) (if (screen == Screen.NAVIGATING) listOfNotNull(routes.getOrNull(activeRoute)) else routes) else emptyList(),
            if (screen == Screen.NAVIGATING) 0 else activeRoute,
            walking = travelMode == TravelMode.WALK,
            ends = if (show && from != null && to != null) from to to else null,
        )
    }

    fun closeDirections() {
        screen = Screen.MAP; routes = emptyList(); showSteps = false
        pushRoutes()
        selected?.let { map?.moveTo(it.geo) }
    }

    // ---------- turn-by-turn ----------

    fun startNavigation() {
        val r = routes.getOrNull(activeRoute) ?: return
        if (origin != null) { message = "Navigation starts from your location"; origin = null; loadRoutes(); return }
        if (fix == null) { message = "Waiting for your location"; return }
        routes = listOf(r); activeRoute = 0
        screen = Screen.NAVIGATING; following = true; showSteps = false
        navigator.voiceOn = if (travelMode == TravelMode.DRIVE) voice else walkingVoice
        navigator.start(r)
        tracker.start(fast = true)
        map?.setNavArrow(true)
        pushRoutes()
        fix?.let { navStep(it) }
    }

    fun stopNavigation() {
        navigator.stop(); progress = null
        map?.setNavArrow(false)
        screen = Screen.DIRECTIONS
        map?.resetNorth()
        pushRoutes()
        routes.firstOrNull()?.let { map?.fit(it.shape, top = 520, bottom = 700) }
    }

    fun applyVoice() { navigator.voiceOn = if (travelMode == TravelMode.DRIVE) voice else walkingVoice }

    fun recentre() { following = true; fix?.let { navStep(it) } }

    private fun navStep(f: Fix) {
        val p = navigator.update(f, miles) ?: return
        progress = p
        pushLocation()
        if (following) map?.follow(p.snapped.takeIf { p.offRouteM < 30 } ?: f.geo, p.courseDeg ?: f.bearing, travelMode == TravelMode.DRIVE, f.speedMps)
        if (p.arrived) { message = "You have arrived"; viewModelScope.launch { delay(4000); if (screen == Screen.NAVIGATING) stopNavigation() } }
        // Off route: plan again from here (at most every 15 s)
        val limit = if (travelMode == TravelMode.DRIVE) 60.0 else 40.0
        if (p.offRouteM > limit && System.currentTimeMillis() - lastReroute > 15000) {
            lastReroute = System.currentTimeMillis()
            val to = destination?.geo ?: return
            viewModelScope.launch {
                val r = runCatching { Routing.route(f.geo, to, travelMode, miles, Routing.Avoid(avoidTolls, avoidMotorways, avoidFerries), alternates = 0) }.getOrNull()
                r?.firstOrNull()?.let { nr ->
                    routes = listOf(nr); navigator.start(nr); pushRoutes()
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

    fun setTraffic(on: Boolean) = setTrafficFor(mode, on)

    fun setTrafficFor(m: AppMode, on: Boolean) {
        if (on && tomtomKey.isBlank()) { message = "Add a TomTom key in Settings to see live traffic"; return }
        if (m == AppMode.DRIVING) { trafficDriving = on; prefs.trafficInDriving = on } else { trafficWalking = on; prefs.trafficInWalking = on }
        map?.setTraffic(trafficOn, tomtomKey)
    }

    fun set3d(on: Boolean) { buildings3d = on; prefs.buildings3d = on; map?.set3dBuildings(on) }

    fun setTomtomKey(k: String) {
        userTomtomKey = k.trim(); prefs.tomtomKey = k
        map?.setTraffic(trafficOn, tomtomKey, force = true)
    }

    override fun onCleared() {
        navigator.shutdown(); tracker.stop()
        super.onCleared()
    }
}
