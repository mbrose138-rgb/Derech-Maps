package com.rosestudios.derech.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.OffsetDateTime
import kotlin.math.pow

/** A stop or point on a public transport journey. */
data class TransitStop(val name: String, val geo: Geo, val timeMs: Long, val scheduledMs: Long, val track: String)

/** One part of a journey: a walk, or a ride on one bus / train / tram. */
data class TransitLeg(
    val mode: String,                 // WALK, BUS, TRAM, SUBWAY, RAIL, FERRY ...
    val from: TransitStop,
    val to: TransitStop,
    val line: String,                 // "73", "Elizabeth line", "S1"
    val headsign: String,
    val agency: String,
    val color: Int?,
    val textColor: Int?,
    val realTime: Boolean,
    val cancelled: Boolean,
    val distanceM: Double,
    val shape: List<Geo>,
    val stops: List<TransitStop>,     // intermediate stops
    val alerts: List<String>,
) {
    val isWalk get() = mode == "WALK" || mode == "BIKE" || mode == "CAR"
    val delayMin get() = ((from.timeMs - from.scheduledMs) / 60000L).toInt()
}

data class TransitItinerary(val durationS: Long, val startMs: Long, val endMs: Long, val transfers: Int, val legs: List<TransitLeg>) {
    val rides get() = legs.filter { !it.isWalk }
    val walkM get() = legs.filter { it.isWalk }.sumOf { it.distanceM }
}

/** A departure on a stop's live board. */
data class Departure(
    val line: String, val headsign: String, val mode: String, val timeMs: Long, val scheduledMs: Long,
    val realTime: Boolean, val cancelled: Boolean, val color: Int?, val textColor: Int?, val track: String,
)

data class DepartureBoard(val stopName: String, val departures: List<Departure>)

/**
 * Public transport from Transitous (transitous.org), a free, community-run journey planner built on
 * official open timetables (BODS, National Rail, Israel's Ministry of Transport, European national feeds...).
 * Rules: identify the app, keep it light (< 720 journey searches a day), credit transitous.org/sources.
 */
object Transit {
    private const val BASE = "https://api.transitous.org"
    // The API version moves forward over time; try the newest first and remember which one answers.
    private val VERSIONS = listOf("v6", "v5", "v4", "v3", "v2", "v1")
    @Volatile private var planVersion: String? = null
    @Volatile private var stopTimesVersion: String? = null

    private suspend fun getVersioned(path: String, query: String, cached: String?, remember: (String) -> Unit): String {
        val order = if (cached != null) listOf(cached) + VERSIONS.filter { it != cached } else VERSIONS
        var last: Exception? = null
        for (v in order) {
            try {
                val text = Net.get("$BASE/api/$v/$path?$query", timeoutMs = 25000)
                remember(v)
                return text
            } catch (e: java.io.IOException) {
                last = e
                // Only move on to an older version when this one doesn't exist
                if (e.message?.startsWith("HTTP 404") != true) throw e
            }
        }
        throw last ?: java.io.IOException("Transit service unavailable")
    }

    suspend fun plan(from: Geo, to: Geo, departAt: Instant? = null, arriveBy: Boolean = false, wheelchair: Boolean = false): List<TransitItinerary> {
        val q = buildString {
            append("fromPlace=${from.lat},${from.lon}&toPlace=${to.lat},${to.lon}")
            append("&detailedTransfers=true")
            if (departAt != null) append("&time=${Net.enc(departAt.toString())}")
            if (arriveBy) append("&arriveBy=true")
            if (wheelchair) append("&pedestrianProfile=WHEELCHAIR")
            append("&language=${java.util.Locale.getDefault().language}")
        }
        val text = getVersioned("plan", q, planVersion) { planVersion = it }
        val root = JSONObject(text)
        val its = root.optJSONArray("itineraries") ?: JSONArray()
        val out = ArrayList<TransitItinerary>()
        for (i in 0 until its.length()) parseItinerary(its.getJSONObject(i))?.let { out += it }
        // Only keep real public transport journeys; pure walks are shown by the Walk tab
        return out.filter { it.rides.isNotEmpty() }.sortedBy { it.endMs }
    }

    /** Live departures from the stop nearest to [at] (within ~250 m). */
    suspend fun departures(at: Geo, count: Int = 12): DepartureBoard? {
        val rev = Net.get("$BASE/api/v1/reverse-geocode?place=${at.lat},${at.lon}&type=STOP&numResults=3", timeoutMs = 20000)
        val matches = JSONArray(rev)
        var best: JSONObject? = null; var bestD = Double.MAX_VALUE
        for (i in 0 until matches.length()) {
            val m = matches.getJSONObject(i)
            val d = Geo(m.optDouble("lat"), m.optDouble("lon")).distanceTo(at)
            if (d < bestD) { bestD = d; best = m }
        }
        val stop = best ?: return null
        if (bestD > 300) return null
        val id = stop.optString("id")
        val text = getVersioned("stoptimes", "stopId=${Net.enc(id)}&n=$count&language=${java.util.Locale.getDefault().language}", stopTimesVersion) { stopTimesVersion = it }
        val root = JSONObject(text)
        val arr = root.optJSONArray("stopTimes") ?: JSONArray()
        val deps = ArrayList<Departure>()
        for (i in 0 until arr.length()) {
            val st = arr.getJSONObject(i)
            val p = st.optJSONObject("place") ?: continue
            val t = time(p.optString("departure").ifBlank { p.optString("arrival") })
            val sched = time(p.optString("scheduledDeparture").ifBlank { p.optString("scheduledArrival") }).takeIf { it > 0 } ?: t
            deps += Departure(
                line = lineName(st), headsign = st.optString("headsign"), mode = st.optString("mode"),
                timeMs = t, scheduledMs = sched, realTime = st.optBoolean("realTime"),
                cancelled = st.optBoolean("cancelled") || st.optBoolean("tripCancelled"),
                color = color(st.optString("routeColor")), textColor = color(st.optString("routeTextColor")),
                track = p.optString("track").ifBlank { p.optString("scheduledTrack") },
            )
        }
        val name = root.optJSONObject("place")?.optString("name")?.ifBlank { null } ?: stop.optString("name")
        return DepartureBoard(name, deps.sortedBy { it.timeMs })
    }

    private fun parseItinerary(o: JSONObject): TransitItinerary? {
        val legsArr = o.optJSONArray("legs") ?: return null
        val legs = ArrayList<TransitLeg>()
        for (i in 0 until legsArr.length()) legs += parseLeg(legsArr.getJSONObject(i))
        if (legs.isEmpty()) return null
        return TransitItinerary(
            durationS = o.optLong("duration"),
            startMs = time(o.optString("startTime")).takeIf { it > 0 } ?: legs.first().from.timeMs,
            endMs = time(o.optString("endTime")).takeIf { it > 0 } ?: legs.last().to.timeMs,
            transfers = o.optInt("transfers"),
            legs = legs,
        )
    }

    private fun parseLeg(l: JSONObject): TransitLeg {
        val from = stop(l.optJSONObject("from"), departure = true)
        val to = stop(l.optJSONObject("to"), departure = false)
        val geom = l.optJSONObject("legGeometry")
        val shape = geom?.optString("points")?.takeIf { it.isNotBlank() }?.let { decodePolyline(it, geom.optInt("precision", 6)) }
            ?.takeIf { it.size >= 2 } ?: listOf(from.geo, to.geo)
        val stopsArr = l.optJSONArray("intermediateStops") ?: JSONArray()
        val stops = (0 until stopsArr.length()).map { stop(stopsArr.getJSONObject(it), departure = false) }
        val alertsArr = l.optJSONArray("alerts") ?: JSONArray()
        val alerts = (0 until alertsArr.length()).mapNotNull { alertsArr.optJSONObject(it)?.optString("headerText")?.ifBlank { null } }
        return TransitLeg(
            mode = l.optString("mode", "WALK"), from = from, to = to,
            line = lineName(l), headsign = l.optString("headsign"), agency = l.optString("agencyName"),
            color = color(l.optString("routeColor")), textColor = color(l.optString("routeTextColor")),
            realTime = l.optBoolean("realTime"), cancelled = l.optBoolean("cancelled"),
            distanceM = l.optDouble("distance", 0.0).let { if (it.isNaN()) 0.0 else it }.takeIf { it > 0 } ?: pathLength(shape),
            shape = shape, stops = stops, alerts = alerts,
        )
    }

    private fun stop(p: JSONObject?, departure: Boolean): TransitStop {
        if (p == null) return TransitStop("", Geo(0.0, 0.0), 0, 0, "")
        val t = time(if (departure) p.optString("departure").ifBlank { p.optString("arrival") } else p.optString("arrival").ifBlank { p.optString("departure") })
        val s = time(if (departure) p.optString("scheduledDeparture").ifBlank { p.optString("scheduledArrival") } else p.optString("scheduledArrival").ifBlank { p.optString("scheduledDeparture") })
        return TransitStop(
            name = p.optString("name").let { if (it == "START" || it == "END") "" else it },
            geo = Geo(p.optDouble("lat"), p.optDouble("lon")), timeMs = t, scheduledMs = if (s > 0) s else t,
            track = p.optString("track").ifBlank { p.optString("scheduledTrack") },
        )
    }

    private fun lineName(o: JSONObject): String =
        o.optString("displayName").ifBlank { o.optString("routeShortName").ifBlank { o.optString("tripShortName").ifBlank { o.optString("routeLongName") } } }

    private fun color(hex: String): Int? = runCatching {
        if (hex.isBlank()) null else android.graphics.Color.parseColor(if (hex.startsWith("#")) hex else "#$hex")
    }.getOrNull()

    fun time(s: String): Long = if (s.isBlank()) 0L else runCatching { OffsetDateTime.parse(s).toInstant().toEpochMilli() }
        .getOrElse { runCatching { Instant.parse(s).toEpochMilli() }.getOrDefault(0L) }

    private fun pathLength(p: List<Geo>): Double = p.zipWithNext().sumOf { (a, b) -> a.distanceTo(b) }

    /** Google-style encoded polyline with any precision (Transitous uses 6 or 7). */
    fun decodePolyline(encoded: String, precision: Int): List<Geo> {
        val factor = 10.0.pow(precision)
        val out = ArrayList<Geo>()
        var index = 0; var lat = 0L; var lon = 0L
        while (index < encoded.length) {
            var result = 0L; var shift = 0; var b: Int
            do { b = encoded[index++].code - 63; result = result or ((b and 0x1f).toLong() shl shift); shift += 5 } while (b >= 0x20 && index < encoded.length)
            lat += if ((result and 1L) != 0L) (result shr 1).inv() else (result shr 1)
            if (index >= encoded.length) break
            result = 0L; shift = 0
            do { b = encoded[index++].code - 63; result = result or ((b and 0x1f).toLong() shl shift); shift += 5 } while (b >= 0x20 && index < encoded.length)
            lon += if ((result and 1L) != 0L) (result shr 1).inv() else (result shr 1)
            out += Geo(lat / factor, lon / factor)
        }
        return out
    }

    /** Simple name for a transit mode, used on chips and in voice prompts. */
    fun modeName(mode: String): String = when (mode) {
        "BUS", "COACH" -> "Bus"
        "TRAM" -> "Tram"
        "SUBWAY", "METRO" -> "Metro"
        "FERRY" -> "Ferry"
        "AIRPLANE" -> "Flight"
        "FUNICULAR", "AERIAL_LIFT", "AREAL_LIFT", "CABLE_CAR" -> "Cable car"
        "WALK" -> "Walk"
        else -> "Train"
    }
}
