package com.rosestudios.derech.data

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * One position. [source] is where it came from: "gps", "fused" (the phone mixes GPS, Wi-Fi and
 * mobile masts), "network" (Wi-Fi and mobile masts), "wifi" (nearby Wi-Fi looked up on BeaconDB)
 * or "last" (the phone's last known position from before the app started).
 */
data class Fix(
    val geo: Geo, val accuracyM: Float, val speedMps: Float, val bearing: Float?, val time: Long,
    val source: String = "gps", val altitudeM: Double? = null,
) {
    val ageMs: Long get() = System.currentTimeMillis() - time
}

/** Satellites the GPS chip can see right now. */
data class Satellites(val inView: Int, val used: Int)

/**
 * Location from Android's own LocationManager (GPS, the phone's fused provider and the network
 * provider), so the app works without Google Play Services. Where the phone has no network
 * provider (de-Googled phones), nearby Wi-Fi networks can be looked up on BeaconDB, a free and
 * open Wi-Fi location database. Compass heading comes from the rotation-vector sensor.
 */
class LocationTracker(private val ctx: Context, private val scope: CoroutineScope) {
    private val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager

    private val _fix = MutableStateFlow<Fix?>(null)
    val fix: StateFlow<Fix?> = _fix
    private val _heading = MutableStateFlow<Float?>(null)
    val heading: StateFlow<Float?> = _heading
    private val _satellites = MutableStateFlow<Satellites?>(null)
    val satellites: StateFlow<Satellites?> = _satellites

    /** Last good GPS fix time, to tell "GPS working" from "only Wi-Fi". */
    @Volatile var lastGpsAt = 0L; private set

    /** Look up nearby Wi-Fi on BeaconDB when GPS is weak. Set from Settings. */
    @Volatile var wifiLookup = true

    /** How sure the compass is, in degrees (smaller = more accurate). Null when there's no compass. */
    private val _headingAccuracy = MutableStateFlow<Float?>(null)
    val headingAccuracy: StateFlow<Float?> = _headingAccuracy
    @Volatile private var lastHeadingAt = 0L
    @Volatile private var sensorStatus = SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM
    @Volatile private var declination = 0f   // magnetic -> true north, from your position

    /** True if this phone has a sensor that can tell which way it's facing. */
    val hasCompass: Boolean get() = compassSensor() != null

    /** A heading is only shown while the sensor keeps sending fresh readings. */
    fun headingFresh(): Boolean = System.currentTimeMillis() - lastHeadingAt < 3000

    private fun compassSensor(): Sensor? = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        ?: sm.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)

    private var running = false
    private var fastGps = true
    private var wifiJob: Job? = null
    private val wifi = WifiLocator(ctx)

    private val listener = object : LocationListener {
        override fun onLocationChanged(l: Location) = accept(l, false)
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    }

    private val gnssCallback = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            var used = 0
            for (i in 0 until status.satelliteCount) if (status.usedInFix(i)) used++
            _satellites.value = Satellites(status.satelliteCount, used)
        }
        override fun onStopped() { _satellites.value = null }
    }

    private val sensorListener = object : SensorEventListener {
        private val rot = FloatArray(9); private val rot2 = FloatArray(9); private val orient = FloatArray(3)
        override fun onSensorChanged(e: SensorEvent) {
            // Some phones send 5 values, which older Android versions reject: use the first 4
            val ok = runCatching { SensorManager.getRotationMatrixFromVector(rot, e.values) }.isSuccess ||
                runCatching { SensorManager.getRotationMatrixFromVector(rot, e.values.copyOf(4)) }.isSuccess
            if (!ok) return
            SensorManager.getOrientation(rot, orient)
            // Held upright (like taking a photo): read the direction the back of the phone faces
            if (kotlin.math.abs(Math.toDegrees(orient[1].toDouble())) > 50) {
                SensorManager.remapCoordinateSystem(rot, SensorManager.AXIS_X, SensorManager.AXIS_Z, rot2)
                SensorManager.getOrientation(rot2, orient)
            }
            val deg = ((Math.toDegrees(orient[0].toDouble()) + declination + 720) % 360).toFloat()
            // Accuracy: the sensor's own estimate (radians) when it gives one, otherwise its status
            val est = if (e.values.size > 4 && e.values[4] > 0) Math.toDegrees(e.values[4].toDouble()).toFloat() else null
            _headingAccuracy.value = (est ?: when (sensorStatus) {
                SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> 15f
                SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> 30f
                SensorManager.SENSOR_STATUS_ACCURACY_LOW -> 50f
                else -> 75f
            }).coerceIn(8f, 90f)
            lastHeadingAt = System.currentTimeMillis()
            val prev = _heading.value
            // light smoothing so the cone doesn't jitter
            _heading.value = if (prev == null) deg else {
                var d = deg - prev; if (d > 180) d -= 360; if (d < -180) d += 360
                ((prev + d * 0.2f) + 360) % 360
            }
        }
        override fun onAccuracyChanged(s: Sensor?, a: Int) { sensorStatus = a }
    }

    private fun sourceOf(l: Location, lastKnown: Boolean): String = when {
        lastKnown -> "last"
        l.provider == LocationManager.GPS_PROVIDER -> "gps"
        Build.VERSION.SDK_INT >= 31 && l.provider == LocationManager.FUSED_PROVIDER -> "fused"
        else -> "network"
    }

    private fun accept(l: Location, lastKnown: Boolean) {
        runCatching {
            declination = android.hardware.GeomagneticField(l.latitude.toFloat(), l.longitude.toFloat(), l.altitude.toFloat(), System.currentTimeMillis()).declination
        }
        // How old the reading is. A last-known position can be hours old; a live one is fresh.
        // Some phones (several MediaTek ones) stamp GPS fixes with a wrong clock, which made live
        // GPS look hours old and get ignored, so a live fix is never treated as older than 3 s.
        val byElapsed = (SystemClock.elapsedRealtimeNanos() - l.elapsedRealtimeNanos) / 1_000_000L
        val byWall = System.currentTimeMillis() - l.time
        val ageMs = if (lastKnown) {
            listOf(byElapsed, byWall).filter { it >= 0 }.minOrNull() ?: 0L
        } else {
            (listOf(byElapsed, byWall).filter { it >= 0 }.minOrNull() ?: 0L).coerceAtMost(3000L)
        }
        val f = Fix(
            geo = Geo(l.latitude, l.longitude), accuracyM = l.accuracy, speedMps = if (l.hasSpeed()) l.speed else 0f,
            bearing = if (l.hasBearing() && l.speed > 1.5f) l.bearing else null, time = System.currentTimeMillis() - ageMs,
            source = sourceOf(l, lastKnown), altitudeM = if (l.hasAltitude()) l.altitude else null,
        )
        if (f.source == "gps") lastGpsAt = System.currentTimeMillis()
        offer(f)
    }

    /**
     * Keep the best recent reading: a rough Wi-Fi or network fix doesn't replace a sharp GPS fix from
     * a few seconds ago, and an old "last known" position never replaces a live one. GPS always wins.
     */
    private fun offer(f: Fix) {
        val cur = _fix.value
        if (cur != null && f.source != "gps") {
            val curFresh = cur.source != "last" && cur.ageMs < 10_000
            if (curFresh && cur.source == "gps" && f.accuracyM > cur.accuracyM) { log(f, "skipped: GPS is better"); return }
            if (curFresh && f.accuracyM > cur.accuracyM * 1.5f) { log(f, "skipped: rougher"); return }
            if (f.source == "last" && cur.source != "last") { log(f, "skipped: old"); return }
        }
        log(f, "used")
        _fix.value = f
    }

    // ---------- location log (Hold the blue dot > Share location log) ----------

    private val logLines = ArrayDeque<String>()
    private val timeFmt = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.UK)

    @Synchronized private fun log(f: Fix, what: String) {
        logLines.addLast("${timeFmt.format(java.util.Date())} ${f.source} ±${f.accuracyM.toInt()}m " +
            "%.5f,%.5f".format(f.geo.lat, f.geo.lon) + " age ${f.ageMs / 1000}s speed ${"%.1f".format(f.speedMps)} → $what")
        while (logLines.size > 400) logLines.removeFirst()
    }

    @Synchronized fun note(text: String) {
        logLines.addLast("${timeFmt.format(java.util.Date())} $text")
        while (logLines.size > 400) logLines.removeFirst()
    }

    /** The last few hundred location readings and what was done with them, to send when something goes wrong. */
    @Synchronized fun logText(): String = buildString {
        appendLine("Derech location log · ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} · Android ${android.os.Build.VERSION.RELEASE}")
        appendLine("Providers: ${runCatching { lm.allProviders.joinToString() }.getOrDefault("?")} · precise: ${!approximateOnly()} · location on: ${locationOn()}")
        logLines.forEach { appendLine(it) }
    }

    /** Only "approximate location" was allowed: no GPS, just a rough area (Android's Precise switch is off). */
    fun approximateOnly(): Boolean =
        androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED &&
            androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun start(fast: Boolean = true) {
        if (running && fast == fastGps) return
        stopLocation()
        fastGps = fast
        val interval = if (fast) 1000L else 4000L
        runCatching {
            listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                .mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }
                .maxByOrNull { it.elapsedRealtimeNanos }?.let { accept(it, true) }
        }
        val providers = runCatching { lm.allProviders }.getOrDefault(emptyList())
        runCatching { if (LocationManager.GPS_PROVIDER in providers) lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, interval, 0f, listener, Looper.getMainLooper()) }
        // The phone's own fused provider (Android 12+): GPS mixed with Wi-Fi and masts, quick indoors
        if (Build.VERSION.SDK_INT >= 31) runCatching {
            if (LocationManager.FUSED_PROVIDER in providers) lm.requestLocationUpdates(LocationManager.FUSED_PROVIDER, 2000L, 0f, listener, Looper.getMainLooper())
        }
        runCatching { if (LocationManager.NETWORK_PROVIDER in providers) lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5000L, 0f, listener, Looper.getMainLooper()) }
        runCatching { lm.registerGnssStatusCallback(ctx.mainExecutor, gnssCallback) }
        // No compass on this phone: nothing is registered, so no heading and no cone ever appear
        compassSensor()?.let { sm.registerListener(sensorListener, it, SensorManager.SENSOR_DELAY_UI) }
        startWifiLoop()
        running = true
    }

    /** While GPS is weak or missing, look up nearby Wi-Fi every 20 seconds or so. */
    private fun startWifiLoop() {
        wifiJob?.cancel()
        wifiJob = scope.launch {
            delay(3000)
            while (isActive) {
                val cur = _fix.value
                val gpsWeak = cur == null || cur.ageMs > 10_000 || cur.accuracyM > 40f
                if (wifiLookup && gpsWeak && locationOn()) {
                    runCatching { wifi.locate() }.getOrNull()?.let { offer(it) }
                }
                delay(if (gpsWeak) 20_000 else 30_000)
            }
        }
    }

    private fun stopLocation() {
        runCatching { lm.removeUpdates(listener) }
        runCatching { lm.unregisterGnssStatusCallback(gnssCallback) }
        runCatching { sm.unregisterListener(sensorListener) }
        wifiJob?.cancel(); wifiJob = null
    }

    fun stop() { stopLocation(); running = false; _heading.value = null; _headingAccuracy.value = null; _satellites.value = null }

    /** Location switched on in the phone's settings. */
    fun locationOn(): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= 28) lm.isLocationEnabled
        else lm.isProviderEnabled(LocationManager.GPS_PROVIDER) || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
    }.getOrDefault(false)

    fun gpsEnabled(): Boolean = locationOn()

    /** The phone has its own Wi-Fi / mast location service (not the case on many de-Googled phones). */
    fun hasNetworkProvider(): Boolean = runCatching {
        val all = lm.allProviders
        LocationManager.NETWORK_PROVIDER in all && lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
    }.getOrDefault(false)
}

/**
 * Finds the phone's position from the Wi-Fi networks around it, using BeaconDB
 * (beacondb.net, a free and open replacement for Mozilla Location Service). Only the
 * networks' hardware addresses and signal strengths are sent; networks whose name ends
 * in "_nomap" (the owner's opt-out) are never sent.
 */
class WifiLocator(ctx: Context) {
    private val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
    private var lastScanAsk = 0L

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    suspend fun locate(): Fix? {
        val w = wm ?: return null
        if (!w.isWifiEnabled && !(Build.VERSION.SDK_INT >= 18 && w.isScanAlwaysAvailable)) return null
        // Ask for a fresh scan now and then (Android limits apps to a few scans a minute)
        if (System.currentTimeMillis() - lastScanAsk > 30_000) { lastScanAsk = System.currentTimeMillis(); runCatching { w.startScan() } }
        val nowMs = SystemClock.elapsedRealtime()
        val aps = runCatching { w.scanResults }.getOrNull().orEmpty()
            .filter { (nowMs - it.timestamp / 1000) < 120_000 }
            .filter { r -> val ssid = if (Build.VERSION.SDK_INT >= 33) r.wifiSsid?.toString().orEmpty() else r.SSID.orEmpty()
                !ssid.trim('"').endsWith("_nomap") && r.BSSID != null && r.BSSID != "00:00:00:00:00:00" }
            .sortedByDescending { it.level }.take(20)
        if (aps.size < 2) return null
        val body = org.json.JSONObject().put("considerIp", false).put("wifiAccessPoints", org.json.JSONArray().also { arr ->
            aps.forEach { r -> arr.put(org.json.JSONObject().put("macAddress", r.BSSID).put("signalStrength", r.level).put("frequency", r.frequency)) }
        })
        val text = Net.post("https://api.beacondb.net/v1/geolocate", body.toString(), "application/json", timeoutMs = 8000)
        val o = org.json.JSONObject(text)
        val loc = o.optJSONObject("location") ?: return null
        val acc = o.optDouble("accuracy", 100.0).toFloat()
        return Fix(Geo(loc.getDouble("lat"), loc.getDouble("lng")), acc, 0f, null, System.currentTimeMillis(), source = "wifi")
    }
}
