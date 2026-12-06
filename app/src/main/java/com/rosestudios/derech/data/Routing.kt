package com.rosestudios.derech.data

import org.json.JSONArray
import org.json.JSONObject

/** Route planning with the free FOSSGIS Valhalla server (OpenStreetMap data). */
object Routing {
    private const val VALHALLA = "https://valhalla1.openstreetmap.de/route"

    data class Avoid(val tolls: Boolean = false, val motorways: Boolean = false, val ferries: Boolean = false)

    /** Van / camper size, so the route avoids low bridges and narrow roads. Null = ordinary car. */
    data class Vehicle(val heightM: Double, val widthM: Double)

    /**
     * Finds a downloaded routing pack covering both ends (set by the app). Null = no pack.
     * [preferOffline] says whether to use it even when online (fully offline / "use downloaded").
     */
    @Volatile var localTar: ((Geo, Geo) -> java.io.File?)? = null
    @Volatile var preferOffline: () -> Boolean = { false }
    /** True when the last route came from the phone rather than the server. */
    @Volatile var lastWasOffline = false; private set

    /** Returns the main route first, then up to two alternatives. */
    suspend fun route(
        from: Geo, to: Geo, mode: TravelMode, miles: Boolean, avoid: Avoid, alternates: Int = 2,
        vehicle: Vehicle? = null, excludePolygons: JSONArray? = null,
    ): List<Route> {
        val req = request(from, to, mode, miles, avoid, alternates, vehicle, excludePolygons)
        val tar = runCatching { localTar?.invoke(from, to) }.getOrNull()
        val text = if (tar != null && (preferOffline() || Net.offline)) {
            lastWasOffline = true
            OfflineRouter.route(tar, offlineRequest(req))
        } else try {
            Net.post(VALHALLA, req.toString(), "application/json").also { lastWasOffline = false }
        } catch (e: Exception) {
            // No signal or server down: fall back to the downloaded routing pack if there is one
            if (tar == null) throw e
            lastWasOffline = true
            OfflineRouter.route(tar, offlineRequest(req))
        }
        return parse(text, miles)
    }

    /** The phone has no elevation tiles, so don't ask for heights. */
    private fun offlineRequest(req: JSONObject): String = JSONObject(req.toString()).apply { remove("elevation_interval") }.toString()

    private fun request(
        from: Geo, to: Geo, mode: TravelMode, miles: Boolean, avoid: Avoid, alternates: Int,
        vehicle: Vehicle?, excludePolygons: JSONArray?,
    ): JSONObject {
        val costingOptions = JSONObject()
        when (mode) {
            TravelMode.DRIVE -> costingOptions.put("auto", JSONObject()
                .put("use_tolls", if (avoid.tolls) 0.0 else 0.5)
                .put("use_highways", if (avoid.motorways) 0.0 else 1.0)
                .put("use_ferry", if (avoid.ferries) 0.0 else 0.5)
                .apply { if (vehicle != null) { put("height", vehicle.heightM); put("width", vehicle.widthM) } })
            TravelMode.WALK -> costingOptions.put("pedestrian", JSONObject().put("use_ferry", if (avoid.ferries) 0.0 else 0.5))
            // Hiking: allow every trail difficulty (SAC scale up to T6), prefer tracks and paths over roads
            TravelMode.HIKE -> costingOptions.put("pedestrian", JSONObject()
                .put("max_hiking_difficulty", 6).put("use_tracks", 1.0).put("walkway_factor", 0.8)
                .put("sidewalk_factor", 1.2).put("use_living_streets", 0.3).put("use_ferry", 0.0))
            TravelMode.CYCLE -> costingOptions.put("bicycle", JSONObject().put("bicycle_type", "Hybrid").put("use_hills", 0.3))
            TravelMode.TRANSIT -> {}
        }
        val lang = java.util.Locale.getDefault().let { if (it.language == "en") "en-GB" else it.toLanguageTag() }
        val req = JSONObject()
            .put("locations", JSONArray()
                .put(JSONObject().put("lat", from.lat).put("lon", from.lon))
                .put(JSONObject().put("lat", to.lat).put("lon", to.lon)))
            .put("costing", mode.costing)
            .put("costing_options", costingOptions)
            .put("alternates", alternates)
            .put("units", if (miles) "miles" else "kilometers")
            .put("language", lang)
            .put("directions_options", JSONObject().put("units", if (miles) "miles" else "kilometers").put("language", lang))
        if (mode != TravelMode.DRIVE) req.put("elevation_interval", Route.ELEVATION_STEP)
        if (excludePolygons != null && excludePolygons.length() > 0) req.put("exclude_polygons", excludePolygons)
        return req
    }

    private fun parse(text: String, miles: Boolean): List<Route> {
        val root = JSONObject(text)
        root.optString("error").takeIf { it.isNotBlank() }?.let { throw java.io.IOException(it) }
        val out = ArrayList<Route>()
        root.optJSONObject("trip")?.let { out += parseTrip(it, miles) }
        root.optJSONArray("alternates")?.let { alts ->
            for (i in 0 until alts.length()) alts.getJSONObject(i).optJSONObject("trip")?.let { out += parseTrip(it, miles) }
        }
        return out
    }

    private fun parseTrip(trip: JSONObject, miles: Boolean): Route {
        val unit = if (miles) 1609.344 else 1000.0
        val legs = trip.getJSONArray("legs")
        val shape = ArrayList<Geo>()
        val maneuvers = ArrayList<Maneuver>()
        val elevation = ArrayList<Double>()
        for (l in 0 until legs.length()) {
            val leg = legs.getJSONObject(l)
            leg.optJSONArray("elevation")?.let { e -> for (i in 0 until e.length()) e.optDouble(i).takeIf { !it.isNaN() }?.let { elevation += it } }
            val offset = shape.size
            shape += decodePolyline6(leg.getString("shape"))
            val ms = leg.optJSONArray("maneuvers") ?: JSONArray()
            for (i in 0 until ms.length()) {
                val m = ms.getJSONObject(i)
                val streets = m.optJSONArray("street_names")
                maneuvers += Maneuver(
                    instruction = m.optString("instruction"),
                    verbalPre = m.optString("verbal_pre_transition_instruction").ifBlank { m.optString("instruction") },
                    type = m.optInt("type"),
                    lengthM = m.optDouble("length", 0.0) * unit,
                    timeS = m.optDouble("time", 0.0),
                    beginShapeIndex = offset + m.optInt("begin_shape_index"),
                    street = streets?.optString(0) ?: "",
                )
            }
        }
        val summary = trip.getJSONObject("summary")
        return Route(
            shape = shape,
            timeS = summary.optDouble("time"),
            lengthM = summary.optDouble("length") * unit,
            maneuvers = maneuvers,
            hasTolls = summary.optBoolean("has_toll"),
            hasHighways = summary.optBoolean("has_highway"),
            hasFerry = summary.optBoolean("has_ferry"),
            elevation = elevation,
        )
    }

    /** Valhalla shapes are Google-style encoded polylines with 6 decimal places. */
    fun decodePolyline6(encoded: String): List<Geo> {
        val out = ArrayList<Geo>()
        var index = 0; var lat = 0L; var lon = 0L
        while (index < encoded.length) {
            var result = 0L; var shift = 0; var b: Int
            do { b = encoded[index++].code - 63; result = result or ((b and 0x1f).toLong() shl shift); shift += 5 } while (b >= 0x20)
            lat += if ((result and 1L) != 0L) (result shr 1).inv() else (result shr 1)
            result = 0L; shift = 0
            do { b = encoded[index++].code - 63; result = result or ((b and 0x1f).toLong() shl shift); shift += 5 } while (b >= 0x20)
            lon += if ((result and 1L) != 0L) (result shr 1).inv() else (result shr 1)
            out += Geo(lat / 1e6, lon / 1e6)
        }
        return out
    }
}
