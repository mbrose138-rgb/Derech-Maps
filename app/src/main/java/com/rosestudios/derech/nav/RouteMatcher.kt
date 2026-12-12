package com.rosestudios.derech.nav

import com.rosestudios.derech.data.Geo
import kotlin.math.cos
import kotlin.math.max

/**
 * Works out where you are along a route from each GPS fix, without jumping around:
 *  - rough fixes (worse than [ROUGH_M]) never move you along the route, and never count as arriving;
 *  - a fix that would move you far ahead (or anywhere behind) is only believed after it repeats,
 *    so one bad reading can't throw the arrow to the end of the route;
 *  - you only "arrive" after two good fixes near the very end.
 * Pure Kotlin (no Android), so it is unit-tested.
 */
class RouteMatcher(val shape: List<Geo>) {
    companion object {
        const val ROUGH_M = 50f
        /** Forward jumps bigger than this along the route need confirming. */
        const val JUMP_M = 250.0
        const val CONFIRM = 3
    }

    data class Match(
        val index: Int,           // segment shape[index] -> shape[index+1]
        val snapped: Geo,
        val offRouteM: Double,    // distance from the fix to the route line
        val alongM: Double,
        val remainingM: Double,
        val arrived: Boolean,
        val trusted: Boolean,     // false: rough fix, position along the route was not moved
    )

    val cumulative = DoubleArray(shape.size).also { c -> for (i in 1 until shape.size) c[i] = c[i - 1] + shape[i - 1].distanceTo(shape[i]) }
    val total: Double get() = cumulative.lastOrNull() ?: 0.0

    var index = 0; private set
    private var along = 0.0
    private var pendingIndex = -1
    private var pendingCount = 0
    private var arrivedCount = 0

    private fun alongAt(i: Int, p: Geo) = cumulative[i] + shape[i].distanceTo(p)

    fun update(fix: Geo, accuracyM: Float): Match {
        if (shape.size < 2) return Match(0, fix, 0.0, 0.0, 0.0, true, false)
        // Nearest point near where we were (a little behind, well ahead)
        var bestI = index; var bestD = Double.MAX_VALUE; var bestP = shape[index]
        for (i in max(0, index - 5)..minOf(shape.size - 2, index + 300)) {
            val (p, d) = project(fix, shape[i], shape[i + 1])
            if (d < bestD) { bestD = d; bestI = i; bestP = p }
        }
        // Not near there: look along the whole route
        if (bestD > 60) {
            for (i in 0 until shape.size - 1) {
                val (p, d) = project(fix, shape[i], shape[i + 1])
                if (d < bestD - 5) { bestD = d; bestI = i; bestP = p }
            }
        }
        val rough = accuracyM > ROUGH_M
        val newAlong = alongAt(bestI, bestP)
        val bigJump = newAlong - along > JUMP_M || newAlong < along - 60
        val accept = when {
            rough -> false
            !bigJump -> true
            // A big jump: believe it once the same place comes up a few fixes running
            pendingIndex >= 0 && kotlin.math.abs(cumulative[pendingIndex] - cumulative[bestI]) < 120 -> ++pendingCount >= CONFIRM
            else -> { pendingIndex = bestI; pendingCount = 1; false }
        }
        if (accept) {
            index = bestI; along = newAlong; pendingIndex = -1; pendingCount = 0
        }
        // Where to draw you: on the line at the accepted position
        val shownI = index
        val snapped = if (accept) bestP else pointAt(along)
        val off = if (accept) bestD else fix.distanceTo(snapped)
        val remaining = (total - along).coerceAtLeast(0.0)
        arrivedCount = if (accept && remaining < 25 && accuracyM <= 40f) arrivedCount + 1 else 0
        return Match(shownI, snapped, off, along, remaining, arrivedCount >= 2, accept)
    }

    /** The point [m] metres along the route. */
    fun pointAt(m: Double): Geo {
        if (shape.size < 2) return shape.firstOrNull() ?: Geo(0.0, 0.0)
        var i = index.coerceIn(0, shape.size - 2)
        while (i < shape.size - 2 && cumulative[i + 1] < m) i++
        while (i > 0 && cumulative[i] > m) i--
        val seg = (cumulative[i + 1] - cumulative[i]).coerceAtLeast(1e-6)
        val t = ((m - cumulative[i]) / seg).coerceIn(0.0, 1.0)
        val a = shape[i]; val b = shape[i + 1]
        return Geo(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t)
    }

    /** Nearest point to [p] on segment a-b, and its distance in metres. */
    private fun project(p: Geo, a: Geo, b: Geo): Pair<Geo, Double> {
        val k = cos(Math.toRadians(p.lat))
        val ax = a.lon * k; val ay = a.lat; val bx = b.lon * k; val by = b.lat; val px = p.lon * k; val py = p.lat
        val dx = bx - ax; val dy = by - ay
        val len2 = dx * dx + dy * dy
        val t = if (len2 == 0.0) 0.0 else (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0.0, 1.0)
        val q = Geo(ay + t * dy, (ax + t * dx) / k)
        return q to p.distanceTo(q)
    }
}
