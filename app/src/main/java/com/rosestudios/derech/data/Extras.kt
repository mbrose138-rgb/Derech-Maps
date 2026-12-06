package com.rosestudios.derech.data

import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.cos

/** Drinking water or a toilet near the route. */
data class Amenity(val kind: String, val geo: Geo, val name: String) // kind: "water" or "toilets"

/** Drinking water and toilets within ~150 m of a route, from OpenStreetMap. */
object AlongRoute {
    suspend fun waterAndToilets(shape: List<Geo>): List<Amenity> {
        if (shape.size < 2) return emptyList()
        // Overpass takes a polyline for "around"; sample it to about 60 points
        val step = (shape.size / 60).coerceAtLeast(1)
        val pts = shape.filterIndexed { i, _ -> i % step == 0 } + shape.last()
        val line = pts.joinToString(",") { "%.5f,%.5f".format(it.lat, it.lon) }
        val q = "[out:json][timeout:25];(nwr[\"amenity\"~\"^(drinking_water|water_point|toilets)$\"](around:150,$line);" +
            "nwr[\"drinking_water\"=\"yes\"][\"amenity\"=\"fountain\"](around:150,$line););out tags center 120;"
        val els = JSONObject(Search.overpass(q)).optJSONArray("elements") ?: return emptyList()
        val out = ArrayList<Amenity>()
        for (i in 0 until els.length()) {
            val e = els.getJSONObject(i)
            val tags = e.optJSONObject("tags") ?: continue
            val lat = if (e.has("lat")) e.getDouble("lat") else e.optJSONObject("center")?.optDouble("lat") ?: continue
            val lon = if (e.has("lon")) e.getDouble("lon") else e.optJSONObject("center")?.optDouble("lon") ?: continue
            val kind = if (tags.optString("amenity") == "toilets") "toilets" else "water"
            out += Amenity(kind, Geo(lat, lon), tags.optString("name"))
        }
        return out
    }
}

/** Wind now at a point, and how it feels along a route (head, tail or cross wind). */
data class Wind(val speedKmh: Double, val gustKmh: Double, val fromDeg: Double, val tempC: Double) {
    /** Direction the wind blows towards. */
    val towardsDeg get() = (fromDeg + 180) % 360

    /** Share of the route (by length) with each wind type: Triple(head, tail, cross) in 0..1. */
    fun along(shape: List<Geo>): Triple<Double, Double, Double> {
        var head = 0.0; var tail = 0.0; var cross = 0.0
        for (k in 0 until shape.size - 1) {
            val d = shape[k].distanceTo(shape[k + 1]); if (d < 1) continue
            val travel = shape[k].bearingTo(shape[k + 1])
            // 0 = wind straight in your face, 180 = straight behind you
            var diff = abs(travel - fromDeg) % 360; if (diff > 180) diff = 360 - diff
            when {
                diff < 60 -> head += d
                diff > 120 -> tail += d
                else -> cross += d
            }
        }
        val total = (head + tail + cross).coerceAtLeast(1.0)
        return Triple(head / total, tail / total, cross / total)
    }
}

/** Free weather from Open-Meteo (no key). */
object Weather {
    suspend fun windAt(g: Geo): Wind {
        val json = Net.get("https://api.open-meteo.com/v1/forecast?latitude=${g.lat}&longitude=${g.lon}" +
            "&current=wind_speed_10m,wind_direction_10m,wind_gusts_10m,temperature_2m&wind_speed_unit=kmh")
        val c = JSONObject(json).getJSONObject("current")
        return Wind(c.optDouble("wind_speed_10m"), c.optDouble("wind_gusts_10m"), c.optDouble("wind_direction_10m"), c.optDouble("temperature_2m"))
    }

    fun compass(deg: Double): String = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")[(((deg % 360) + 22.5) / 45).toInt() % 8]
}

/** Emergency details. Works without internet from GPS plus the last hospitals and address saved while online. */
object Emergency {
    data class Hospital(val name: String, val geo: Geo, val phone: String, val emergency: Boolean)

    /** Nearest hospitals with an emergency department first (online). */
    suspend fun hospitals(at: Geo, radiusM: Int = 30000): List<Hospital> {
        val q = "[out:json][timeout:25];(nwr[\"amenity\"=\"hospital\"](around:$radiusM,${at.lat},${at.lon});" +
            "nwr[\"healthcare\"=\"hospital\"](around:$radiusM,${at.lat},${at.lon}););out tags center 60;"
        val els = JSONObject(Search.overpass(q)).optJSONArray("elements") ?: return emptyList()
        val out = ArrayList<Hospital>()
        for (i in 0 until els.length()) {
            val e = els.getJSONObject(i)
            val tags = e.optJSONObject("tags") ?: continue
            val name = tags.optString("name")
            if (name.isBlank()) continue
            val lat = if (e.has("lat")) e.getDouble("lat") else e.optJSONObject("center")?.optDouble("lat") ?: continue
            val lon = if (e.has("lon")) e.getDouble("lon") else e.optJSONObject("center")?.optDouble("lon") ?: continue
            out += Hospital(name, Geo(lat, lon), tags.optString("phone").ifBlank { tags.optString("contact:phone") }, tags.optString("emergency") == "yes")
        }
        return out.distinctBy { it.name }
    }

    /** Best hospital to show: nearest with A&E / emergency, unless a plain one is much closer. */
    fun best(list: List<Hospital>, at: Geo): Hospital? {
        val er = list.filter { it.emergency }.minByOrNull { it.geo.distanceTo(at) }
        val any = list.minByOrNull { it.geo.distanceTo(at) }
        return if (er != null && (any == null || er.geo.distanceTo(at) < any.geo.distanceTo(at) * 3)) er else any
    }

    fun toJson(list: List<Hospital>): String = org.json.JSONArray().also { a ->
        list.forEach { a.put(JSONObject().put("n", it.name).put("a", it.geo.lat).put("o", it.geo.lon).put("p", it.phone).put("e", it.emergency)) }
    }.toString()

    fun fromJson(s: String): List<Hospital> = runCatching {
        val a = org.json.JSONArray(s)
        (0 until a.length()).map { a.getJSONObject(it) }.map { Hospital(it.optString("n"), Geo(it.optDouble("a"), it.optDouble("o")), it.optString("p"), it.optBoolean("e")) }
    }.getOrDefault(emptyList())

    /** Emergency phone number for the country the phone is in. */
    fun number(countryIso: String): String = when (countryIso.lowercase()) {
        "gb", "uk" -> "999"
        "us", "ca" -> "911"
        "il" -> "101"   // Magen David Adom (ambulance)
        "au" -> "000"
        else -> "112"
    }

    /** Degrees, minutes, seconds: 51°30'26.6"N 0°7'40.1"W */
    fun dms(g: Geo): String {
        fun one(v: Double, pos: String, neg: String): String {
            val a = abs(v); val d = a.toInt(); val mf = (a - d) * 60; val m = mf.toInt(); val s = (mf - m) * 60
            return "%d°%d'%.1f\"%s".format(d, m, s, if (v >= 0) pos else neg)
        }
        return "${one(g.lat, "N", "S")} ${one(g.lon, "E", "W")}"
    }

    /** Open Location Code ("plus code"), worked out on the phone, e.g. 9C3XGV4C+VQ. */
    fun plusCode(g: Geo): String {
        val alphabet = "23456789CFGHJMPQRVWX"
        var lat = (g.lat + 90).coerceIn(0.0, 179.9999999)
        var lon = ((g.lon + 180) % 360 + 360) % 360
        val sb = StringBuilder()
        var res = 20.0
        repeat(5) {
            val la = (lat / res).toInt(); val lo = (lon / res).toInt()
            sb.append(alphabet[la]); sb.append(alphabet[lo])
            lat -= la * res; lon -= lo * res
            res /= 20
            if (sb.length == 8) sb.append('+')
        }
        return sb.toString()
    }

    @Suppress("unused")
    private fun cosLat(g: Geo) = cos(Math.toRadians(g.lat))
}
