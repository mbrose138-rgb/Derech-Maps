package com.rosestudios.derech.nav

import com.rosestudios.derech.data.Fix
import com.rosestudios.derech.data.Format
import com.rosestudios.derech.data.Geo
import com.rosestudios.derech.data.Transit
import com.rosestudios.derech.data.TransitItinerary
import com.rosestudios.derech.data.TransitLeg
import kotlin.math.cos

/** Where you are on a public transport journey. */
data class TransitProgress(
    val legIndex: Int,
    val leg: TransitLeg,
    val next: TransitLeg?,
    val toLegEndM: Double,
    val stopsLeft: Int,          // stops until you get off (ride legs)
    val arrivalMs: Long,
    val getOffNow: Boolean,      // "Get off at the next stop"
    val arrived: Boolean,
)

/**
 * Follows a public transport journey. Works out which part you're on from your position
 * (never going backwards), counts the stops left, and says when to get off.
 * [say] speaks a message, [buzz] vibrates; each alert is given once.
 */
class TransitGuide(private val say: (String) -> Unit, private val buzz: () -> Unit) {
    private var trip: TransitItinerary? = null
    private var current = 0
    private val given = HashSet<String>()

    fun start(i: TransitItinerary) {
        trip = i; current = 0; given.clear()
        i.legs.firstOrNull()?.let { first ->
            if (first.isWalk) i.legs.getOrNull(1)?.let { ride -> say("Walk to ${ride.from.name}. ${rideIntro(ride)}") }
            else say(rideIntro(first))
        }
    }

    fun stop() { trip = null }

    private fun rideIntro(l: TransitLeg): String =
        "Take the ${Transit.modeName(l.mode).lowercase()} ${l.line}${if (l.headsign.isNotBlank()) " towards ${l.headsign}" else ""}, leaving at ${clock(l.from.timeMs)}"

    private fun clock(ms: Long): String {
        val t = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
        return "%02d:%02d".format(t.hour, t.minute)
    }

    fun update(fix: Fix, miles: Boolean): TransitProgress? {
        val i = trip ?: return null
        val legs = i.legs
        // Move forward to a later leg if you're clearly on it
        for (k in current until legs.size) {
            val d = distToShape(fix.geo, legs[k].shape)
            if (k > current && d < (if (legs[k].isWalk) 40.0 else 120.0) && distToShape(fix.geo, legs[current].shape) > d + 30) { current = k; break }
        }
        val leg = legs[current]
        val toEnd = fix.geo.distanceTo(leg.to.geo)
        // Finished this leg?
        if (toEnd < (if (leg.isWalk) 25.0 else 60.0) && current < legs.lastIndex) {
            current++
            val nl = legs[current]
            if (!nl.isWalk && given.add("board$current")) say(rideIntro(nl))
            else if (nl.isWalk && current == legs.lastIndex && given.add("walk$current")) say("Get off here. Walk ${Format.distance(nl.distanceM, miles)} to your destination")
        }
        val l = legs[current]
        val remaining = l.stops.indexOfFirst { fix.geo.distanceTo(it.geo) < 80 }.let { idx ->
            if (idx >= 0) l.stops.size - idx else l.stops.count { s -> s.geo.distanceTo(l.to.geo) < fix.geo.distanceTo(l.to.geo) } + 1
        }
        val dEnd = fix.geo.distanceTo(l.to.geo)
        val getOff = !l.isWalk && (remaining <= 1 || dEnd < (if (l.mode == "BUS" || l.mode == "TRAM") 450.0 else 1200.0))
        if (getOff && given.add("off$current")) { buzz(); say("Get off at the next stop, ${l.to.name}") }
        val arrived = current == legs.lastIndex && dEnd < 30
        if (arrived && given.add("arrived")) say("You have arrived")
        return TransitProgress(current, l, legs.getOrNull(current + 1), dEnd, if (l.isWalk) 0 else remaining.coerceAtLeast(0), i.endMs, getOff, arrived)
    }

    private fun distToShape(p: Geo, shape: List<Geo>): Double {
        if (shape.size < 2) return shape.firstOrNull()?.distanceTo(p) ?: Double.MAX_VALUE
        var best = Double.MAX_VALUE
        val k = cos(Math.toRadians(p.lat))
        for (j in 0 until shape.size - 1) {
            val a = shape[j]; val b = shape[j + 1]
            val ax = a.lon * k; val ay = a.lat; val bx = b.lon * k; val by = b.lat; val px = p.lon * k; val py = p.lat
            val dx = bx - ax; val dy = by - ay; val len2 = dx * dx + dy * dy
            val t = if (len2 == 0.0) 0.0 else (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0.0, 1.0)
            val d = p.distanceTo(Geo(ay + t * dy, (ax + t * dx) / k))
            if (d < best) best = d
        }
        return best
    }
}
