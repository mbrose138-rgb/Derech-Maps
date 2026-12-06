package com.rosestudios.derech.data

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class Fix(val geo: Geo, val accuracyM: Float, val speedMps: Float, val bearing: Float?, val time: Long)

/**
 * Location from Android's own LocationManager (GPS + network), so the app works without
 * Google Play Services. Compass heading comes from the rotation-vector sensor.
 */
class LocationTracker(ctx: Context) {
    private val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager

    private val _fix = MutableStateFlow<Fix?>(null)
    val fix: StateFlow<Fix?> = _fix
    private val _heading = MutableStateFlow<Float?>(null)
    val heading: StateFlow<Float?> = _heading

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

    private val listener = object : LocationListener {
        override fun onLocationChanged(l: Location) = accept(l)
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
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

    private fun accept(l: Location) {
        runCatching {
            declination = android.hardware.GeomagneticField(l.latitude.toFloat(), l.longitude.toFloat(), l.altitude.toFloat(), System.currentTimeMillis()).declination
        }
        val cur = _fix.value
        // Prefer GPS; ignore a coarse network fix if a recent good GPS fix exists
        if (cur != null && l.provider == LocationManager.NETWORK_PROVIDER && cur.accuracyM < 30 && System.currentTimeMillis() - cur.time < 15000) return
        _fix.value = Fix(
            geo = Geo(l.latitude, l.longitude), accuracyM = l.accuracy, speedMps = if (l.hasSpeed()) l.speed else 0f,
            bearing = if (l.hasBearing() && l.speed > 1.5f) l.bearing else null, time = System.currentTimeMillis(),
        )
    }

    @SuppressLint("MissingPermission")
    fun start(fast: Boolean = true) {
        if (running && fast == fastGps) return
        stopLocation()
        fastGps = fast
        val interval = if (fast) 1000L else 4000L
        runCatching {
            lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let(::accept)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)?.let(::accept)
        }
        runCatching { if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, interval, 0f, listener, Looper.getMainLooper()) }
        runCatching { if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5000L, 0f, listener, Looper.getMainLooper()) }
        // No compass on this phone: nothing is registered, so no heading and no cone ever appear
        compassSensor()?.let { sm.registerListener(sensorListener, it, SensorManager.SENSOR_DELAY_UI) }
        running = true
    }

    private fun stopLocation() {
        runCatching { lm.removeUpdates(listener) }
        runCatching { sm.unregisterListener(sensorListener) }
    }

    fun stop() { stopLocation(); running = false; _heading.value = null; _headingAccuracy.value = null }

    fun gpsEnabled(): Boolean = runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)
}
