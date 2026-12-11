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

/** A voice offered by the phone's speech engines. */
data class VoiceOption(
    val name: String, val label: String, val gender: String?, val offline: Boolean, val quality: Int,
    /** Accent, e.g. "United Kingdom"; the phone's own country comes first in the list. */
    val accent: String = "", val natural: Boolean = false,
)

/** Follows a route: snaps your position to the line, picks the next turn and speaks it. */
class Navigator(private val ctx: Context) {
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    var voiceOn = true

    /** "female" / "male", a specific voice name (overrides gender), the engine package, and duck vs pause. */
    var gender = "female"
    var voiceName = ""
    var pauseMusic = false
    var onVoicesReady: () -> Unit = {}

    private var route: Route? = null
    private var cumulative = DoubleArray(0)
    private var lastIndex = 0
    private val spoken = HashSet<String>()

    private val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
    private val attrs = android.media.AudioAttributes.Builder()
        .setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private var focus: android.media.AudioFocusRequest? = null

    init { initEngine("") }

    /** (Re)start the speech engine. Empty = the phone's default engine. */
    fun initEngine(enginePackage: String) {
        runCatching { tts?.shutdown() }
        ttsReady = false
        val listener = TextToSpeech.OnInitListener { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) {
                runCatching { tts?.setLanguage(Locale.getDefault()) }
                runCatching { tts?.setAudioAttributes(attrs) }
                tts?.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) { releaseFocus() }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) { releaseFocus() }
                })
                applyVoice()
                onVoicesReady()
            }
        }
        tts = if (enginePackage.isBlank()) TextToSpeech(ctx.applicationContext, listener)
        else TextToSpeech(ctx.applicationContext, listener, enginePackage)
    }

    /** Speech engines installed on the phone: package to name (e.g. Google, SherpaTTS, RHVoice). */
    fun engines(): List<Pair<String, String>> = runCatching { tts?.engines?.map { it.name to it.label } }.getOrNull() ?: emptyList()

    /**
     * Voices for the phone's language, one entry per real voice: engines often list the same voice
     * several times (installed and online copies, "-language" aliases), so those are merged and the
     * offline copy kept. Grouped by accent (the phone's own country first), then female, male, other.
     */
    fun voices(): List<VoiceOption> {
        val lang = Locale.getDefault().language
        val myCountry = Locale.getDefault().country
        val all = runCatching { tts?.voices?.toList() }.getOrNull() ?: return emptyList()
        val usable = all.filter { v -> v.locale.language == lang && !v.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) }
        val unique = usable.groupBy { voiceKey(it) }.values.map { copies ->
            copies.sortedWith(compareBy<android.speech.tts.Voice> { it.isNetworkConnectionRequired }.thenByDescending { it.quality }).first()
        }
        val sorted = unique.sortedWith(
            compareBy<android.speech.tts.Voice> { if (it.locale.country == myCountry) 0 else 1 }
                .thenBy { it.locale.displayCountry }
                .thenBy { when (guessGender(it.name)) { "female" -> 0; "male" -> 1; else -> 2 } }
                .thenBy { it.isNetworkConnectionRequired }
                .thenByDescending { it.quality }
                .thenBy { it.name },
        )
        // Number them within each accent and gender: "Female 1", "Female 2", "Male 1"...
        val counters = HashMap<String, Int>()
        return sorted.map { v ->
            val g = guessGender(v.name)
            val accent = v.locale.displayCountry.ifBlank { v.locale.displayLanguage }
            val n = counters.merge("$accent|$g", 1, Int::plus) ?: 1
            val who = when (g) { "female" -> "Female"; "male" -> "Male"; else -> "Voice" }
            VoiceOption(
                name = v.name, label = "$who $n", gender = g, offline = !v.isNetworkConnectionRequired, quality = v.quality,
                accent = accent, natural = v.quality >= android.speech.tts.Voice.QUALITY_VERY_HIGH,
            )
        }
    }

    /** Same voice under different names: "en-gb-x-gba-local" and "en-gb-x-gba-network" are one voice. */
    private fun voiceKey(v: android.speech.tts.Voice): String {
        val n = v.name.lowercase()
        val code = Regex("-x-([a-z]{3})").find(n)?.groupValues?.get(1)
        val base = code ?: n.removeSuffix("-local").removeSuffix("-network").removeSuffix("-language").substringBefore('#')
        return "${v.locale.toLanguageTag().lowercase()}|$base"
    }

    /** Say a short sample in a particular voice, without changing the chosen one. */
    fun preview(voiceName: String) {
        val t = tts ?: return
        if (!ttsReady) return
        val all = runCatching { t.voices?.toList() }.getOrNull() ?: return
        val v = all.firstOrNull { it.name == voiceName } ?: return
        val before = runCatching { t.voice }.getOrNull()
        runCatching { t.setVoice(v) }
        t.speak("In 200 metres, turn left.", TextToSpeech.QUEUE_FLUSH, null, "preview")
        // Put the chosen voice back for real directions
        before?.let { b -> runCatching { t.setVoice(b) } }
    }

    /** Pick the chosen voice, or the best voice of the chosen gender. */
    fun applyVoice() {
        val t = tts ?: return
        val all = runCatching { t.voices?.toList() }.getOrNull() ?: return
        val options = voices()
        val pick = all.firstOrNull { it.name == voiceName }
            ?: options.firstOrNull { it.gender == gender && it.offline }?.let { o -> all.firstOrNull { it.name == o.name } }
            ?: options.firstOrNull { it.gender == gender }?.let { o -> all.firstOrNull { it.name == o.name } }
        if (pick != null) runCatching { t.setVoice(pick) }
    }

    private fun prettyName(v: android.speech.tts.Voice): String {
        val g = guessGender(v.name)?.replaceFirstChar { it.uppercase() } ?: "Voice"
        val country = v.locale.displayCountry.ifBlank { v.locale.displayLanguage }
        val net = if (v.isNetworkConnectionRequired) " · online" else ""
        val q = if (v.quality >= android.speech.tts.Voice.QUALITY_VERY_HIGH) " · natural" else ""
        return "$g · $country · ${v.name.substringAfterLast('-').take(12)}$q$net"
    }

    /**
     * Engines don't say a voice's gender, so it's worked out from the name: words like "male"/"female",
     * Google's voice codes, and the names of common Piper AI voices (used by SherpaTTS).
     */
    private fun guessGender(name: String): String? {
        val n = name.lowercase()
        if (n.contains("female") || n.contains("woman")) return "female"
        if (n.contains("male") || n.contains("man#")) return "male"
        val google = mapOf(
            "gba" to "female", "gbb" to "male", "gbc" to "female", "gbd" to "male", "gbg" to "female", "rjs" to "male", "fis" to "female",
            "iob" to "female", "iog" to "female", "iol" to "male", "iom" to "male", "sfg" to "female", "tpc" to "female", "tpd" to "male", "tpf" to "female",
            "auc" to "female", "aub" to "male", "aud" to "male", "aua" to "female",
        )
        google.entries.firstOrNull { (k, _) -> n.contains("-x-$k") }?.let { return it.value }
        val piperMale = listOf("alan", "ryan", "joe", "john", "danny", "bryce", "norman", "kusal", "arctic", "aru", "carl", "thorsten", "pavoque", "gilles", "davefx", "riccardo")
        val piperFemale = listOf("amy", "jenny", "alba", "cori", "kathleen", "kristin", "ljspeech", "lessac", "hfc_fem", "siwis", "eva", "kerstin", "paola", "mls_")
        if (piperFemale.any { n.contains(it) }) return "female"
        if (piperMale.any { n.contains(it) }) return "male"
        return null
    }

    /** Lower (or pause) other audio such as Shir Player while an instruction is spoken. */
    private fun takeFocus() {
        val req = android.media.AudioFocusRequest.Builder(
            if (pauseMusic) android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT else android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
        ).setAudioAttributes(attrs).build()
        focus = req
        runCatching { audio.requestAudioFocus(req) }
    }

    private fun releaseFocus() {
        focus?.let { runCatching { audio.abandonAudioFocusRequest(it) } }
        focus = null
    }

    /** Say a sample sentence with the current voice (Settings). */
    fun test(text: String = "In 200 metres, turn left onto High Street") {
        if (!ttsReady) return
        takeFocus()
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "test")
    }

    fun start(r: Route) {
        route = r; lastIndex = 0; spoken.clear()
        cumulative = DoubleArray(r.shape.size)
        for (i in 1 until r.shape.size) cumulative[i] = cumulative[i - 1] + r.shape[i - 1].distanceTo(r.shape[i])
        r.maneuvers.firstOrNull()?.let { speak(it.verbalPre, "m0") }
    }

    fun stop() { route = null; tts?.stop(); releaseFocus() }

    fun speak(text: String, key: String? = null) {
        if (!voiceOn || !ttsReady || text.isBlank()) return
        if (key != null && !spoken.add(key)) return
        takeFocus()
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, key ?: text.hashCode().toString())
    }

    fun shutdown() { releaseFocus(); runCatching { tts?.shutdown() } }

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
