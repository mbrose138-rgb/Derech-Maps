package com.rosestudios.derech.data

import org.json.JSONObject
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** A latitude/longitude pair, independent of the map library. */
data class Geo(val lat: Double, val lon: Double) {
    fun distanceTo(o: Geo): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(o.lat - lat)
        val dLon = Math.toRadians(o.lon - lon)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat)) * cos(Math.toRadians(o.lat)) * sin(dLon / 2) * sin(dLon / 2)
        return r * 2 * atan2(sqrt(a), sqrt(1 - a))
    }

    fun bearingTo(o: Geo): Double {
        val p1 = Math.toRadians(lat); val p2 = Math.toRadians(o.lat)
        val dl = Math.toRadians(o.lon - lon)
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        return (Math.toDegrees(atan2(y, x)) + 360) % 360
    }
}

/** Walking and driving are two separate modes of the whole app. */
enum class AppMode { WALKING, DRIVING }

enum class TravelMode(val costing: String, val label: String) {
    DRIVE("auto", "Drive"),
    TRANSIT("transit", "Transit"),
    WALK("pedestrian", "Walk"),
    HIKE("pedestrian", "Hike"),
    CYCLE("bicycle", "Cycle");

    /** Modes shown as tabs in each app mode (walking first or driving first). */
    companion object {
        fun forAppMode(m: AppMode) = if (m == AppMode.DRIVING) listOf(DRIVE, TRANSIT, WALK, CYCLE, HIKE) else listOf(WALK, TRANSIT, HIKE, CYCLE, DRIVE)
    }
}

/** A place shown in the place sheet: from search, a tapped map label, a dropped pin or a saved place. */
data class Place(
    val name: String,
    val geo: Geo,
    val category: String = "",
    val address: String = "",
    val phone: String = "",
    val website: String = "",
    val openingHours: String = "",
    val cuisine: String = "",
    val wheelchair: String = "",
    val osmKey: String = "",
    val osmValue: String = "",
    val isPin: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("name", name).put("lat", geo.lat).put("lon", geo.lon)
        .put("category", category).put("address", address)
        .put("phone", phone).put("website", website).put("hours", openingHours)
        .put("osmKey", osmKey).put("osmValue", osmValue)

    companion object {
        fun fromJson(o: JSONObject) = Place(
            name = o.optString("name"), geo = Geo(o.optDouble("lat"), o.optDouble("lon")),
            category = o.optString("category"), address = o.optString("address"),
            phone = o.optString("phone"), website = o.optString("website"),
            openingHours = o.optString("hours"), osmKey = o.optString("osmKey"), osmValue = o.optString("osmValue"),
        )
    }
}

/** A saved place, optionally labelled Home or Work. */
data class SavedPlace(val place: Place, val label: String = "") {
    fun toJson(): JSONObject = place.toJson().put("label", label)
    companion object {
        fun fromJson(o: JSONObject) = SavedPlace(Place.fromJson(o), o.optString("label"))
    }
}

/** One turn instruction from the router. */
data class Maneuver(
    val instruction: String,
    val verbalPre: String,
    val type: Int,
    val lengthM: Double,
    val timeS: Double,
    val beginShapeIndex: Int,
    val street: String,
)

data class Route(
    val shape: List<Geo>,
    val timeS: Double,
    val lengthM: Double,
    val maneuvers: List<Maneuver>,
    val hasTolls: Boolean,
    val hasHighways: Boolean,
    val hasFerry: Boolean,
    /** Height in metres every [ELEVATION_STEP] metres along the route (empty if unknown). */
    val elevation: List<Double> = emptyList(),
) {
    val climbM: Double get() = elevation.zipWithNext().sumOf { (a, b) -> (b - a).coerceAtLeast(0.0) }
    val descentM: Double get() = elevation.zipWithNext().sumOf { (a, b) -> (a - b).coerceAtLeast(0.0) }
    companion object { const val ELEVATION_STEP = 30.0 }
}

/** Category chips shown under the search bar. Each maps to OpenStreetMap tags. */
data class Category(val id: String, val label: String, val tags: List<Pair<String, String>>)

object Categories {
    val walking = listOf(
        Category("restaurants", "Restaurants", listOf("amenity" to "restaurant", "amenity" to "fast_food")),
        Category("coffee", "Coffee", listOf("amenity" to "cafe")),
        Category("groceries", "Groceries", listOf("shop" to "supermarket", "shop" to "convenience")),
        Category("transit", "Transit", listOf("highway" to "bus_stop", "railway" to "station", "railway" to "tram_stop")),
        Category("pharmacies", "Pharmacies", listOf("amenity" to "pharmacy")),
        Category("toilets", "Toilets", listOf("amenity" to "toilets")),
        Category("atms", "ATMs", listOf("amenity" to "atm", "amenity" to "bank")),
        Category("parks", "Parks", listOf("leisure" to "park")),
    )
    /** One set of chips for everyone (the walk / drive switch is gone from the map). */
    val all = listOf(
        Category("restaurants", "Restaurants", listOf("amenity" to "restaurant", "amenity" to "fast_food")),
        Category("coffee", "Coffee", listOf("amenity" to "cafe")),
        Category("groceries", "Groceries", listOf("shop" to "supermarket", "shop" to "convenience")),
        Category("petrol", "Petrol", listOf("amenity" to "fuel")),
        Category("parking", "Parking", listOf("amenity" to "parking")),
        Category("transit", "Transit", listOf("highway" to "bus_stop", "railway" to "station", "railway" to "tram_stop")),
        Category("pharmacies", "Pharmacies", listOf("amenity" to "pharmacy")),
        Category("ev", "EV charging", listOf("amenity" to "charging_station")),
        Category("atms", "ATMs", listOf("amenity" to "atm", "amenity" to "bank")),
        Category("toilets", "Toilets", listOf("amenity" to "toilets")),
        Category("parks", "Parks", listOf("leisure" to "park")),
        Category("hotels", "Hotels", listOf("tourism" to "hotel")),
        Category("carwash", "Car wash", listOf("amenity" to "car_wash")),
    )
    val driving = listOf(
        Category("petrol", "Petrol", listOf("amenity" to "fuel")),
        Category("ev", "EV charging", listOf("amenity" to "charging_station")),
        Category("parking", "Parking", listOf("amenity" to "parking")),
        Category("restaurants", "Restaurants", listOf("amenity" to "restaurant", "amenity" to "fast_food")),
        Category("coffee", "Coffee", listOf("amenity" to "cafe")),
        Category("carwash", "Car wash", listOf("amenity" to "car_wash")),
        Category("hotels", "Hotels", listOf("tourism" to "hotel")),
        Category("groceries", "Groceries", listOf("shop" to "supermarket")),
    )
}

object Format {
    fun distance(m: Double, miles: Boolean): String = if (miles) {
        val mi = m / 1609.344
        when {
            mi < 0.1 -> "${(m * 3.28084 / 10).roundToInt() * 10} ft"
            mi < 10 -> "%.1f mi".format(mi)
            else -> "${mi.roundToInt()} mi"
        }
    } else {
        when {
            m < 1000 -> "${(m / 10).roundToInt() * 10} m"
            m < 10000 -> "%.1f km".format(m / 1000)
            else -> "${(m / 1000).roundToInt()} km"
        }
    }

    fun duration(s: Double): String {
        val mins = (s / 60).roundToInt().coerceAtLeast(1)
        return if (mins < 60) "$mins min" else {
            val h = mins / 60; val m = mins % 60
            if (m == 0) "$h hr" else "$h hr $m min"
        }
    }

    fun arrival(s: Double): String {
        val t = java.time.LocalTime.now().plusSeconds(s.toLong())
        return "%02d:%02d".format(t.hour, t.minute)
    }

    /** "cafe" -> "Cafe", "fast_food" -> "Fast food" */
    fun tagLabel(v: String): String = v.replace('_', ' ').replaceFirstChar { it.uppercase() }
}
