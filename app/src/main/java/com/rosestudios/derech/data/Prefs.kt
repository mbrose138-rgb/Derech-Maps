package com.rosestudios.derech.data

import android.content.Context
import org.json.JSONArray

enum class ThemeMode(val label: String) { SYSTEM("System default"), LIGHT("Light"), DARK("Dark") }
enum class MapDarkMode(val label: String) { WITH_THEME("Same as app theme"), ALWAYS_LIGHT("Always light"), ALWAYS_DARK("Always dark") }

/** All settings and personal data, stored only on the phone. */
class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("derech", Context.MODE_PRIVATE)

    var themeMode: ThemeMode
        get() = runCatching { ThemeMode.valueOf(sp.getString("theme", "SYSTEM")!!) }.getOrDefault(ThemeMode.SYSTEM)
        set(v) = sp.edit().putString("theme", v.name).apply()
    var dynamicColor: Boolean
        get() = sp.getBoolean("dynamic", false)
        set(v) = sp.edit().putBoolean("dynamic", v).apply()
    var mapDark: MapDarkMode
        get() = runCatching { MapDarkMode.valueOf(sp.getString("mapDark", "WITH_THEME")!!) }.getOrDefault(MapDarkMode.WITH_THEME)
        set(v) = sp.edit().putString("mapDark", v.name).apply()
    var appMode: AppMode
        get() = runCatching { AppMode.valueOf(sp.getString("mode", "WALKING")!!) }.getOrDefault(AppMode.WALKING)
        set(v) = sp.edit().putString("mode", v.name).apply()
    var miles: Boolean
        get() = sp.getBoolean("miles", true)
        set(v) = sp.edit().putBoolean("miles", v).apply()
    var voice: Boolean
        get() = sp.getBoolean("voice", true)
        set(v) = sp.edit().putBoolean("voice", v).apply()
    var walkingVoice: Boolean
        get() = sp.getBoolean("walkVoice", false)
        set(v) = sp.edit().putBoolean("walkVoice", v).apply()
    var avoidTolls: Boolean
        get() = sp.getBoolean("avoidTolls", false)
        set(v) = sp.edit().putBoolean("avoidTolls", v).apply()
    var avoidMotorways: Boolean
        get() = sp.getBoolean("avoidMotorways", false)
        set(v) = sp.edit().putBoolean("avoidMotorways", v).apply()
    var avoidFerries: Boolean
        get() = sp.getBoolean("avoidFerries", false)
        set(v) = sp.edit().putBoolean("avoidFerries", v).apply()
    var trafficInDriving: Boolean
        get() = sp.getBoolean("trafficDriving", true)
        set(v) = sp.edit().putBoolean("trafficDriving", v).apply()
    var trafficInWalking: Boolean
        get() = sp.getBoolean("trafficWalking", false)
        set(v) = sp.edit().putBoolean("trafficWalking", v).apply()
    var buildings3d: Boolean
        get() = sp.getBoolean("buildings3d", true)
        set(v) = sp.edit().putBoolean("buildings3d", v).apply()
    var hikingTrails: Boolean
        get() = sp.getBoolean("hikingTrails2", true)
        set(v) = sp.edit().putBoolean("hikingTrails2", v).apply()
    var van: Boolean
        get() = sp.getBoolean("van", false)
        set(v) = sp.edit().putBoolean("van", v).apply()
    var vanHeight: Double
        get() = sp.getFloat("vanHeight", 2.6f).toDouble()
        set(v) = sp.edit().putFloat("vanHeight", v.toFloat()).apply()
    var vanWidth: Double
        get() = sp.getFloat("vanWidth", 2.1f).toDouble()
        set(v) = sp.edit().putFloat("vanWidth", v.toFloat()).apply()
    var zoneWarnings: Boolean
        get() = sp.getBoolean("zoneWarnings", true)
        set(v) = sp.edit().putBoolean("zoneWarnings", v).apply()
    var avoidZones: Boolean
        get() = sp.getBoolean("avoidZones", false)
        set(v) = sp.edit().putBoolean("avoidZones", v).apply()
    var alongAmenities: Boolean
        get() = sp.getBoolean("alongAmenities", true)
        set(v) = sp.edit().putBoolean("alongAmenities", v).apply()
    var voiceGender: String
        get() = sp.getString("voiceGender", "female") ?: "female"
        set(v) = sp.edit().putString("voiceGender", v).apply()
    var voiceName: String
        get() = sp.getString("voiceName", "") ?: ""
        set(v) = sp.edit().putString("voiceName", v).apply()
    var ttsEngine: String
        get() = sp.getString("ttsEngine", "") ?: ""
        set(v) = sp.edit().putString("ttsEngine", v).apply()
    var pauseMusic: Boolean
        get() = sp.getBoolean("pauseMusic", false)
        set(v) = sp.edit().putBoolean("pauseMusic", v).apply()
    var hospitalsCache: String
        get() = sp.getString("hospitals", "[]") ?: "[]"
        set(v) = sp.edit().putString("hospitals", v).apply()
    var lastAddress: String
        get() = sp.getString("lastAddress", "") ?: ""
        set(v) = sp.edit().putString("lastAddress", v).apply()
    var fullyOffline: Boolean
        get() = sp.getBoolean("fullyOffline", false)
        set(v) = sp.edit().putBoolean("fullyOffline", v).apply()
    var useDownloaded: Boolean
        get() = sp.getBoolean("useDownloaded", true)
        set(v) = sp.edit().putBoolean("useDownloaded", v).apply()
    var tomtomKey: String
        get() = sp.getString("tomtomKey", "") ?: ""
        set(v) = sp.edit().putString("tomtomKey", v.trim()).apply()
    var keepScreenOn: Boolean
        get() = sp.getBoolean("screenOn", true)
        set(v) = sp.edit().putBoolean("screenOn", v).apply()
    /** The "get ready for no signal" offer has been shown. */
    var setupOffered: Boolean
        get() = sp.getBoolean("setupOffered", false)
        set(v) = sp.edit().putBoolean("setupOffered", v).apply()
    /** Look up nearby Wi-Fi on BeaconDB to help when GPS is weak. */
    var wifiLocation: Boolean
        get() = sp.getBoolean("wifiLocation", true)
        set(v) = sp.edit().putBoolean("wifiLocation", v).apply()
    /** Version whose "What's new" has been seen ("" on a fresh install). */
    var lastSeenVersion: String
        get() = sp.getString("lastSeenVersion", "") ?: ""
        set(v) = sp.edit().putString("lastSeenVersion", v).apply()
    /** True once the app has run at least once (so updates can show "What's new"). */
    var hasRunBefore: Boolean
        get() = sp.contains("lastLat") || sp.contains("mode") || sp.getBoolean("hasRun", false)
        set(v) = sp.edit().putBoolean("hasRun", v).apply()

    var lastLat: Double
        get() = sp.getFloat("lastLat", 51.5074f).toDouble()
        set(v) = sp.edit().putFloat("lastLat", v.toFloat()).apply()
    var lastLon: Double
        get() = sp.getFloat("lastLon", -0.1278f).toDouble()
        set(v) = sp.edit().putFloat("lastLon", v.toFloat()).apply()
    var lastZoom: Double
        get() = sp.getFloat("lastZoom", 12f).toDouble()
        set(v) = sp.edit().putFloat("lastZoom", v.toFloat()).apply()

    fun loadSaved(): List<SavedPlace> = runCatching {
        val a = JSONArray(sp.getString("saved", "[]")); (0 until a.length()).map { SavedPlace.fromJson(a.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    fun storeSaved(list: List<SavedPlace>) {
        val a = JSONArray(); list.forEach { a.put(it.toJson()) }
        sp.edit().putString("saved", a.toString()).apply()
    }

    fun loadRecents(): List<Place> = runCatching {
        val a = JSONArray(sp.getString("recents", "[]")); (0 until a.length()).map { Place.fromJson(a.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    fun storeRecents(list: List<Place>) {
        val a = JSONArray(); list.take(20).forEach { a.put(it.toJson()) }
        sp.edit().putString("recents", a.toString()).apply()
    }

    fun loadQueries(): List<String> = runCatching {
        val a = JSONArray(sp.getString("queries", "[]")); (0 until a.length()).map { a.getString(it) }
    }.getOrDefault(emptyList())

    fun storeQueries(list: List<String>) {
        val a = JSONArray(); list.take(15).forEach { a.put(it) }
        sp.edit().putString("queries", a.toString()).apply()
    }
}
