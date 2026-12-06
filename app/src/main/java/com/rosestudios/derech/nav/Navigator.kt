package com.rosestudios.derech.nav

import android.content.Context
import android.speech.tts.TextToSpeech
import com.rosestudios.derech.data.Fix
import com.rosestudios.derech.data.Format
import com.rosestudios.derech.data.Geo
import com.rosestudios.derech.data.Maneuver
import com.rosestudios.derech.data.Route
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max

/** Where you are along the route right now. */
data class NavProgress(
    val next: Maneuver?,
    val after: Maneuver?,
    val distanceToNextM: Double,
    val remainingM: Double,
    val remainingS: Double,
    val offRouteM: Double,
    val snapped: Geo,
    val courseDeg: Float?,
    val arrived: Boolean,
)

/** Follows a route: snaps your position to the line, picks the next turn and speaks it. */
class Navigator(ctx: Context) {
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    var voiceOn = true

    private var route: Route? = null
    private var cumulative = DoubleArray(0)
    private var lastIndex = 0
    private val spoken = HashSet<String>()

    init {
        tts = TextToSpeech(ctx.applicationContext) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) runCatching { tts?.setLanguage(Locale.getDefault()) }
        }
    }

    fun start(r: Route) {
        route = r; lastIndex = 0; spoken.clear()
        cumulative = DoubleArray(r.shape.size)
        for (i in 1 until r.shape.size) cumulative[i] = cumulative[i - 1] + r.shape[i - 1].distanceTo(r.shape[i])
        r.maneuvers.firstOrNull()?.let { speak(it.verbalPre, "m0") }
    }

    fun stop() { route = null; tts?.stop() }

    fun speak(text: String, key: String? = null) {
        if (!voiceOn || !ttsReady || text.isBlank()) return
        if (key != null && !spoken.add(key)) return
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, key ?: text.hashCode().toString())
    }

    fun shutdown() { runCatching { tts?.shutdown() } }

    /** Called on every location fix. */
    fun update(fix: Fix, miles: Boolean): NavProgress? {
        val r = route ?: return null
        if (r.shape.size < 2) return null
        // Search for the nearest segment a little behind and well ahead of the last one (keeps it stable)
        var bestI = lastIndex; var bestD = Double.MAX_VALUE; var bestP = r.shape[lastIndex]
        val from = max(0, lastIndex - 5); val to = minOf(r.shape.size - 2, lastIndex + 300)
        for (i in from..to) {
            val (p, d) = project(fix.geo, r.shape[i], r.shape[i + 1])
            if (d < bestD) { bestD = d; bestI = i; bestP = p }
        }
        if (bestD > 80) { // lost: search the whole route
            for (i in 0 until r.shape.size - 1) {
                val (p, d) = project(fix.geo, r.shape[i], r.shape[i + 1])
                if (d < bestD) { bestD = d; bestI = i; bestP = p }
            }
        }
        lastIndex = bestI
        val along = cumulative[bestI] + r.shape[bestI].distanceTo(bestP)
        val total = cumulative.last()
        val remaining = (total - along).coerceAtLeast(0.0)
        val nextIdx = r.maneuvers.indexOfFirst { it.beginShapeIndex > bestI }
        val next = r.maneuvers.getOrNull(nextIdx)
        val after = r.maneuvers.getOrNull(nextIdx + 1)
        val toNext = if (next != null) (cumulative[next.beginShapeIndex.coerceAtMost(cumulative.size - 1)] - along).coerceAtLeast(0.0) else remaining
        val speedFactor = if (total > 0) r.timeS / total else 0.1
        val arrived = remaining < 25

        // Voice: early warning, then at the turn
        if (next != null) {
            val driving = fix.speedMps > 6
            val early = if (driving) 800.0 else 120.0
            if (toNext in (early * 0.6)..early) speak("In ${Format.distance(toNext, miles)}, ${next.verbalPre.replaceFirstChar { it.lowercase() }}", "e$nextIdx")
            if (toNext < (if (driving) 90.0 else 25.0)) speak(next.verbalPre, "n$nextIdx")
        }
        if (arrived) speak("You have arrived", "arrived")

        val course = r.shape[bestI].bearingTo(r.shape[bestI + 1]).toFloat()
        return NavProgress(next, after, toNext, remaining, remaining * speedFactor, bestD, bestP, course, arrived)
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
