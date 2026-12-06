package com.rosestudios.derech.data

import org.json.JSONArray
import org.json.JSONObject

/** A clean-air / low-emission / congestion-charge zone (e.g. London's ULEZ). Outer rings only. */
data class Zone(val name: String, val rings: List<List<Geo>>) {
    fun contains(p: Geo): Boolean = rings.any { pointInRing(p, it) }

    companion object {
        fun pointInRing(p: Geo, ring: List<Geo>): Boolean {
            var inside = false
            var j = ring.size - 1
            for (i in ring.indices) {
                val a = ring[i]; val b = ring[j]
                if ((a.lat > p.lat) != (b.lat > p.lat) &&
                    p.lon < (b.lon - a.lon) * (p.lat - a.lat) / (b.lat - a.lat) + a.lon) inside = !inside
                j = i
            }
            return inside
        }
    }
}

/** Where a route first goes into a zone. */
data class ZoneHit(val zone: Zone, val shapeIndex: Int, val distanceAlongM: Double)

/**
 * Low-emission and congestion zones from OpenStreetMap (boundary=low_emission_zone, which covers
 * London's LEZ, ULEZ and Congestion Charge zone, and city clean-air zones elsewhere).
 */
object Zones {
    private val cache = HashMap<String, List<Zone>>()

    /** Zones touching the box around these points. */
    suspend fun around(points: List<Geo>): List<Zone> {
        if (points.isEmpty()) return emptyList()
        val pad = 0.05
        val s = points.minOf { it.lat } - pad; val n = points.maxOf { it.lat } + pad
        val w = points.minOf { it.lon } - pad; val e = points.maxOf { it.lon } + pad
        val key = "%.1f,%.1f,%.1f,%.1f".format(s, w, n, e)
        cache[key]?.let { return it }
        val q = "[out:json][timeout:25];(relation[\"boundary\"=\"low_emission_zone\"]($s,$w,$n,$e);way[\"boundary\"=\"low_emission_zone\"]($s,$w,$n,$e););out geom tags;"
        val zones = parse(Search.overpass(q))
        cache[key] = zones
        return zones
    }

    /** First point where the route enters any zone (null if it never does). Routes starting inside a zone count too. */
    fun firstEntry(route: List<Geo>, zones: List<Zone>): ZoneHit? {
        if (zones.isEmpty() || route.isEmpty()) return null
        var along = 0.0
        // Sample about every 50 m to keep it quick on long routes
        var i = 0
        while (i < route.size) {
            val p = route[i]
            zones.firstOrNull { it.contains(p) }?.let { return ZoneHit(it, i, along) }
            var step = 0.0; var j = i
            while (j < route.size - 1 && step < 50) { step += route[j].distanceTo(route[j + 1]); j++ }
            if (j == i) break
            along += step; i = j
        }
        return null
    }

    /** Polygons for Valhalla's exclude_polygons: [[lon,lat],...] per ring. */
    fun toExclude(zones: List<Zone>): JSONArray {
        val arr = JSONArray()
        for (z in zones) for (r in z.rings) {
            val ring = JSONArray()
            // Valhalla handles big polygons, but thin them to keep the request small
            val stepBy = (r.size / 400).coerceAtLeast(1)
            r.filterIndexed { idx, _ -> idx % stepBy == 0 }.forEach { ring.put(JSONArray().put(it.lon).put(it.lat)) }
            ring.put(JSONArray().put(r[0].lon).put(r[0].lat))
            arr.put(ring)
        }
        return arr
    }

    private fun parse(json: String): List<Zone> {
        val els = JSONObject(json).optJSONArray("elements") ?: return emptyList()
        val out = ArrayList<Zone>()
        val seenNames = HashSet<String>()
        for (i in 0 until els.length()) {
            val e = els.getJSONObject(i)
            val tags = e.optJSONObject("tags") ?: JSONObject()
            val name = tags.optString("short_name").ifBlank { tags.optString("name").ifBlank { "Low emission zone" } }
            val rings: List<List<Geo>> = when (e.optString("type")) {
                "way" -> listOfNotNull(geom(e.optJSONArray("geometry")).takeIf { it.size > 3 && it.first().distanceTo(it.last()) < 50 })
                "relation" -> {
                    val members = e.optJSONArray("members") ?: JSONArray()
                    val parts = (0 until members.length()).map { members.getJSONObject(it) }
                        .filter { it.optString("type") == "way" && it.optString("role", "outer") != "inner" }
                        .map { geom(it.optJSONArray("geometry")) }.filter { it.size >= 2 }
                    joinRings(parts)
                }
                else -> emptyList()
            }
            if (rings.isEmpty()) continue
            // A relation and its own member ways can both match; keep one per name
            if (e.optString("type") == "way" && name in seenNames) continue
            seenNames += name
            out += Zone(name, rings)
        }
        return out
    }

    private fun geom(a: JSONArray?): List<Geo> {
        a ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it) }.map { Geo(it.optDouble("lat"), it.optDouble("lon")) }
    }

    /** Join a relation's outer ways end-to-end into closed rings. */
    private fun joinRings(parts: List<List<Geo>>): List<List<Geo>> {
        val left = parts.map { it.toMutableList() }.toMutableList()
        val rings = ArrayList<List<Geo>>()
        fun same(a: Geo, b: Geo) = a.distanceTo(b) < 1.0
        while (left.isNotEmpty()) {
            val ring = left.removeAt(0)
            var guard = 0
            while (!same(ring.first(), ring.last()) && guard++ < 5000) {
                val end = ring.last()
                val idx = left.indexOfFirst { same(it.first(), end) || same(it.last(), end) }
                if (idx < 0) break
                val next = left.removeAt(idx)
                if (same(next.first(), end)) ring += next.drop(1) else ring += next.reversed().drop(1)
            }
            if (ring.size > 3) rings += ring
        }
        return rings
    }
}
