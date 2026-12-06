package com.rosestudios.derech.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Place search and place details from free OpenStreetMap services:
 *  - Photon (photon.komoot.io): search-as-you-type and reverse geocoding
 *  - Overpass (overpass-api.de): places by category near you, and full details for a tapped place
 */
object Search {
    private const val PHOTON = "https://photon.komoot.io"
    private const val OVERPASS = "https://overpass-api.de/api/interpreter"

    suspend fun search(query: String, near: Geo?, limit: Int = 12): List<Place> {
        if (query.isBlank()) return emptyList()
        val bias = near?.let { "&lat=${it.lat}&lon=${it.lon}" } ?: ""
        val lang = when (java.util.Locale.getDefault().language) { "de", "fr", "it" -> java.util.Locale.getDefault().language; else -> "en" }
        val json = Net.get("$PHOTON/api/?q=${Net.enc(query)}&limit=$limit&lang=$lang$bias")
        return parsePhoton(json)
    }

    suspend fun reverse(geo: Geo): Place? {
        val json = Net.get("$PHOTON/reverse?lat=${geo.lat}&lon=${geo.lon}&limit=1")
        return parsePhoton(json).firstOrNull()
    }

    private fun parsePhoton(json: String): List<Place> {
        val features = JSONObject(json).optJSONArray("features") ?: return emptyList()
        val out = ArrayList<Place>()
        for (i in 0 until features.length()) {
            val f = features.getJSONObject(i)
            val c = f.getJSONObject("geometry").getJSONArray("coordinates")
            val p = f.getJSONObject("properties")
            val street = listOf(p.optString("housenumber"), p.optString("street")).filter { it.isNotBlank() }.joinToString(" ")
            val address = listOf(street, p.optString("district"), p.optString("city"), p.optString("postcode"), p.optString("country"))
                .filter { it.isNotBlank() }.distinct().joinToString(", ")
            val key = p.optString("osm_key"); val value = p.optString("osm_value")
            val name = p.optString("name").ifBlank { street.ifBlank { p.optString("city").ifBlank { "Dropped pin" } } }
            out += Place(
                name = name, geo = Geo(c.getDouble(1), c.getDouble(0)),
                category = if (key == "place" || key == "building" || key == "highway") Format.tagLabel(value) else Format.tagLabel(value),
                address = address, osmKey = key, osmValue = value,
            )
        }
        return out
    }

    /** Public Overpass servers, tried in order (the main one is often busy). */
    private val OVERPASS_SERVERS = listOf(
        OVERPASS,
        "https://overpass.private.coffee/api/interpreter",
        "https://maps.mail.ru/osm/tools/overpass/api/interpreter",
    )

    private suspend fun overpass(q: String): String {
        var last: Exception? = null
        for (url in OVERPASS_SERVERS) {
            try {
                val text = Net.post(url, "data=" + Net.enc(q), "application/x-www-form-urlencoded", timeoutMs = 25000)
                if (text.trimStart().startsWith("{")) return text
                last = java.io.IOException("Busy")
            } catch (e: Exception) { last = e }
        }
        throw last ?: java.io.IOException("No server")
    }

    /** Places of a category around a point, nearest first. Falls back to Photon if every Overpass server fails. */
    suspend fun nearby(cat: Category, around: Geo, radiusM: Int = 2000, limit: Int = 40): List<Place> {
        val filters = cat.tags.joinToString("") { (k, v) -> "nwr[\"$k\"=\"$v\"](around:$radiusM,${around.lat},${around.lon});" }
        val q = "[out:json][timeout:25];($filters);out tags center $limit;"
        return try {
            parseOverpass(overpass(q)).sortedBy { it.geo.distanceTo(around) }
        } catch (e: Exception) {
            val fallback = runCatching { nearbyPhoton(cat, around, radiusM) }.getOrDefault(emptyList())
            if (fallback.isEmpty()) throw e
            fallback
        }
    }

    /** Backup category search: Photon with an OpenStreetMap tag filter, kept to places near you. */
    private suspend fun nearbyPhoton(cat: Category, around: Geo, radiusM: Int): List<Place> {
        val out = ArrayList<Place>()
        for ((k, v) in cat.tags) {
            val json = Net.get("$PHOTON/api/?q=${Net.enc(v.replace('_', ' '))}&osm_tag=${Net.enc("$k:$v")}&lat=${around.lat}&lon=${around.lon}&limit=30&location_bias_scale=0.1&zoom=16")
            out += parsePhoton(json).filter { it.geo.distanceTo(around) < radiusM * 2.5 }
        }
        return out.distinctBy { "${it.name}${it.geo.lat}" }.sortedBy { it.geo.distanceTo(around) }
    }

    /** Full details (hours, phone, website...) for a place we only know by name and position. */
    suspend fun details(name: String, at: Geo): Place? {
        val safe = name.replace("\\", "").replace("\"", "\\\"")
        val q = "[out:json][timeout:15];nwr(around:60,${at.lat},${at.lon})[\"name\"=\"$safe\"];out tags center 3;"
        return parseOverpass(overpass(q)).minByOrNull { it.geo.distanceTo(at) }
    }

    private fun parseOverpass(json: String): List<Place> {
        val els: JSONArray = JSONObject(json).optJSONArray("elements") ?: return emptyList()
        val out = ArrayList<Place>()
        for (i in 0 until els.length()) {
            val e = els.getJSONObject(i)
            val tags = e.optJSONObject("tags") ?: continue
            val lat = if (e.has("lat")) e.getDouble("lat") else e.optJSONObject("center")?.optDouble("lat") ?: continue
            val lon = if (e.has("lon")) e.getDouble("lon") else e.optJSONObject("center")?.optDouble("lon") ?: continue
            val (key, value) = listOf("amenity", "shop", "tourism", "leisure", "railway", "highway", "public_transport", "office", "craft")
                .firstNotNullOfOrNull { k -> tags.optString(k).takeIf { it.isNotBlank() }?.let { k to it } } ?: ("" to "")
            val name = tags.optString("name").ifBlank { tags.optString("brand").ifBlank { Format.tagLabel(value.ifBlank { "Place" }) } }
            val street = listOf(tags.optString("addr:housenumber"), tags.optString("addr:street")).filter { it.isNotBlank() }.joinToString(" ")
            val address = listOf(street, tags.optString("addr:city"), tags.optString("addr:postcode")).filter { it.isNotBlank() }.joinToString(", ")
            out += Place(
                name = name, geo = Geo(lat, lon), category = Format.tagLabel(value), address = address,
                phone = tags.optString("phone").ifBlank { tags.optString("contact:phone") },
                website = tags.optString("website").ifBlank { tags.optString("contact:website") },
                openingHours = tags.optString("opening_hours"),
                cuisine = tags.optString("cuisine").split(';').filter { it.isNotBlank() }.joinToString(", ") { Format.tagLabel(it.trim()) },
                wheelchair = tags.optString("wheelchair"),
                osmKey = key, osmValue = value,
            )
        }
        return out
    }
}

/**
 * Reads the common OpenStreetMap opening_hours formats ("Mo-Fr 08:00-18:00; Sa 09:00-13:00", "24/7")
 * and says whether a place is open now, Google-style: "Open · Closes 18:00" / "Closed · Opens 09:00".
 * Unusual formats return null and the raw text is shown instead.
 */
object OpeningHours {
    data class Status(val open: Boolean, val detail: String)

    private val days = listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su")

    fun status(raw: String, now: java.time.LocalDateTime = java.time.LocalDateTime.now()): Status? = runCatching {
        val s = raw.trim()
        if (s.isBlank()) return null
        if (s == "24/7") return Status(true, "Open 24 hours")
        val today = now.dayOfWeek.value - 1 // Monday = 0
        val minutes = now.hour * 60 + now.minute
        // ranges[day] = list of (start, end) minutes
        val ranges = Array(7) { mutableListOf<Pair<Int, Int>>() }
        for (rule in s.split(';').map { it.trim() }.filter { it.isNotEmpty() }) {
            val parts = rule.split(Regex("\\s+"), limit = 2)
            val (daySpec, timeSpec) = if (parts[0].first().isLetter()) parts[0] to (parts.getOrNull(1) ?: "") else "Mo-Su" to rule
            if (daySpec.contains("PH") || daySpec.contains("SH")) continue
            val dayIdx = mutableSetOf<Int>()
            for (d in daySpec.split(',')) {
                if (d.contains('-')) {
                    val (a, b) = d.split('-'); val ia = days.indexOf(a); val ib = days.indexOf(b)
                    if (ia < 0 || ib < 0) return null
                    var i = ia; while (true) { dayIdx += i; if (i == ib) break; i = (i + 1) % 7 }
                } else { val i = days.indexOf(d); if (i < 0) return null; dayIdx += i }
            }
            dayIdx.forEach { ranges[it].clear() }
            if (timeSpec.trim() == "off" || timeSpec.trim() == "closed") continue
            for (t in timeSpec.split(',')) {
                val (a, b) = t.trim().split('-')
                val start = a.split(':').let { it[0].toInt() * 60 + it[1].toInt() }
                var end = b.split(':').let { it[0].toInt() * 60 + it[1].toInt() }
                if (end <= start) end += 24 * 60
                dayIdx.forEach { ranges[it] += start to end }
            }
        }
        fun hhmm(m: Int) = "%02d:%02d".format((m / 60) % 24, m % 60)
        // Open now? (also checks yesterday's ranges that run past midnight)
        ranges[today].firstOrNull { minutes in it.first until it.second }?.let { return Status(true, "Closes ${hhmm(it.second)}") }
        ranges[(today + 6) % 7].firstOrNull { it.second > 24 * 60 && minutes < it.second - 24 * 60 }?.let { return Status(true, "Closes ${hhmm(it.second)}") }
        ranges[today].filter { it.first > minutes }.minByOrNull { it.first }?.let { return Status(false, "Opens ${hhmm(it.first)}") }
        for (k in 1..7) {
            val d = (today + k) % 7
            ranges[d].minByOrNull { it.first }?.let {
                val name = java.time.DayOfWeek.of(d + 1).getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault())
                return Status(false, "Opens ${hhmm(it.first)} ${if (k == 1) "tomorrow" else name}")
            }
        }
        Status(false, "Closed")
    }.getOrNull()
}
