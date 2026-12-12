package com.rosestudios.derech.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.Gravity
import com.rosestudios.derech.data.Geo
import com.rosestudios.derech.data.Place
import com.rosestudios.derech.data.Route
import com.rosestudios.derech.data.TransitItinerary
import com.rosestudios.derech.data.Amenity
import com.rosestudios.derech.data.Zone
import org.maplibre.geojson.Polygon
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.RasterLayer
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.style.sources.RasterSource
import org.maplibre.android.style.sources.TileSet
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import kotlin.math.cos
import kotlin.math.pow

/**
 * Everything drawn on the map: the Google-coloured base map, the blue location dot,
 * pins, search results, route lines and the TomTom live-traffic layer.
 */
class MapController(private val ctx: Context, val view: MapView) {

    var map: MapLibreMap? = null; private set
    var style: Style? = null; private set

    private var dark = false
    private var driving = false
    private var trafficKey = ""
    private var trafficOn = false
    private var buildings3d = true

    // Last data drawn, so a style reload (light <-> dark) can redraw it
    private var meGeo: Geo? = null
    private var meAccuracy = 0f
    private var meHeading: Float? = null
    private var meHeadingAccuracy: Float? = null
    private var meStale = false
    /** Where the dot is drawn right now (it glides to each new fix instead of jumping). */
    private var shownGeo: Geo? = null
    private var shownCourse: Float? = null
    private var glide: android.animation.ValueAnimator? = null
    /** Part of the map hidden by the top bar and bottom sheet, in px: centring uses the visible part. */
    private var insetTop = 0
    private var insetBottom = 0
    /** While navigating: how far along the route you are, so the line behind you is hidden. */
    private var routeProgress: Geo? = null
    private var progressIndex = 0
    private var navArrow = false
    private var selected: Place? = null
    private var results: List<Place> = emptyList()
    private var routes: List<Route> = emptyList()
    private var activeRoute = 0
    private var walkingRoute = false
    private var routeEnds: Pair<Geo, Geo>? = null
    private var transit: TransitItinerary? = null
    private var hikingOn = false
    private var lastRotate = 0L
    private var zones: List<Zone> = emptyList()
    private var along: List<Amenity> = emptyList()

    var onMapClick: (Geo) -> Unit = {}
    var onMapLongClick: (Geo) -> Unit = {}
    /** Long press (or tap) on your blue dot. */
    var onMeClick: () -> Unit = {}
    var onPoiClick: (name: String, cls: String, geo: Geo) -> Unit = { _, _, _ -> }
    var onResultClick: (Int) -> Unit = {}
    var onRouteClick: (Int) -> Unit = {}
    var onCameraMoved: (bearing: Double, zoom: Double, target: Geo) -> Unit = { _, _, _ -> }
    var onUserGesture: () -> Unit = {}
    var onReady: () -> Unit = {}
    var onCameraIdle: () -> Unit = {}
    var onTiltChanged: (Double) -> Unit = {}

    /** Which style to load: a key (to notice changes) and the style JSON, or null for the online style. */
    var styleProvider: () -> Pair<String, String?> = { "online" to null }
    private var styleKey = ""
    val usingOfflineStyle get() = styleKey != "online"

    fun init(start: Geo, zoom: Double, darkMap: Boolean, drivingMode: Boolean) {
        dark = darkMap; driving = drivingMode
        view.getMapAsync { m ->
            map = m
            m.uiSettings.apply {
                isCompassEnabled = false
                isLogoEnabled = false
                isAttributionEnabled = true
                attributionGravity = Gravity.BOTTOM or Gravity.START
                setAttributionMargins(8, 0, 0, 8)
                isTiltGesturesEnabled = true
            }
            m.cameraPosition = CameraPosition.Builder().target(LatLng(start.lat, start.lon)).zoom(zoom).build()
            m.addOnMapClickListener { ll -> handleClick(ll); true }
            m.addOnMapLongClickListener { ll ->
                if (hitsMe(ll)) onMeClick() else onMapLongClick(Geo(ll.latitude, ll.longitude)); true
            }
            m.addOnCameraMoveListener {
                val cp = m.cameraPosition
                val t = cp.target
                if (t != null) onCameraMoved(cp.bearing, cp.zoom, Geo(t.latitude, t.longitude))
                onTiltChanged(cp.tilt)
                updateAccuracyRadius()
            }
            m.addOnCameraIdleListener { onCameraIdle() }
            m.addOnCameraMoveStartedListener { reason ->
                if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) onUserGesture()
            }
            loadStyle()
        }
    }

    private fun loadStyle() {
        val m = map ?: return
        val (key, json) = styleProvider()
        styleKey = key
        val builder = if (json != null) Style.Builder().fromJson(json) else Style.Builder().fromUri(GoogleStyle.STYLE_URL)
        m.setStyle(builder) { s ->
            style = s
            GoogleStyle.apply(s, if (dark) GoogleStyle.dark else GoogleStyle.light)
            GoogleStyle.applyMode(s, driving)
            GoogleStyle.set3dBuildings(s, buildings3d)
            addImages(s)
            addOwnLayers(s)
            redrawAll()
            onReady()
        }
    }

    /** Reload the style if the online / offline choice (or the offline region) has changed. */
    fun refreshStyle() {
        if (map == null) return
        if (styleProvider().first != styleKey) loadStyle()
    }

    fun setDark(d: Boolean) {
        if (d == dark) return
        dark = d
        style?.let {
            GoogleStyle.apply(it, if (dark) GoogleStyle.dark else GoogleStyle.light)
            setTraffic(trafficOn, trafficKey, force = true)
        }
    }

    fun setDriving(d: Boolean) {
        driving = d
        style?.let { GoogleStyle.applyMode(it, d) }
    }

    fun set3dBuildings(on: Boolean) {
        buildings3d = on
        style?.let { GoogleStyle.set3dBuildings(it, on) }
    }

    // ---------- images ----------

    private fun dp(v: Float) = v * ctx.resources.displayMetrics.density

    private fun addImages(s: Style) {
        s.addImage("pin-red", pinBitmap(Color.parseColor("#EA4335"), Color.parseColor("#B31412")))
        s.addImage("pin-dest", pinBitmap(Color.parseColor("#EA4335"), Color.parseColor("#B31412")))
        s.addImage("cone-narrow", coneBitmap(40f))
        s.addImage("cone-mid", coneBitmap(64f))
        s.addImage("cone-wide", coneBitmap(100f))
        s.addImage("nav-arrow", navArrowBitmap())
        s.addImage("ic-water", badgeBitmap(Color.parseColor("#1A73E8"), "drop"))
        s.addImage("ic-wc", badgeBitmap(Color.parseColor("#8E24AA"), "WC"))
        s.addImage("nav-arrow-grey", navArrowBitmap(Color.parseColor("#9AA0A6")))
    }

    /** Google's route time bubble: blue with white text for the chosen route, white with dark text for others. */
    private fun bubbleBitmap(text: String, active: Boolean): Bitmap {
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = dp(13f); isFakeBoldText = true
            color = if (active) Color.WHITE else Color.parseColor("#3C4043")
        }
        val w = (tp.measureText(text) + dp(20f)).toInt(); val h = dp(28f).toInt()
        val b = Bitmap.createBitmap(w + dp(4f).toInt(), h + dp(4f).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val r = android.graphics.RectF(dp(2f), dp(2f), dp(2f) + w, dp(2f) + h)
        c.drawRoundRect(android.graphics.RectF(r.left, r.top + dp(1.5f), r.right, r.bottom + dp(1.5f)), dp(8f), dp(8f),
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(60, 0, 0, 0) })
        c.drawRoundRect(r, dp(8f), dp(8f), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (active) Color.parseColor("#1A73E8") else Color.WHITE })
        c.drawText(text, r.left + dp(10f), r.centerY() + tp.textSize * 0.35f, tp)
        return b
    }

    /** Google's red teardrop pin with a dark dot. */
    private fun pinBitmap(fill: Int, stroke: Int): Bitmap {
        val w = dp(30f).toInt(); val h = dp(42f).toInt()
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val r = w / 2f - dp(2f)
        val cx = w / 2f; val cy = r + dp(2f)
        val path = Path().apply {
            addCircle(cx, cy, r, Path.Direction.CW)
            moveTo(cx - r * 0.72f, cy + r * 0.7f)
            quadTo(cx, cy + r * 1.3f, cx, h - dp(1f))
            quadTo(cx, cy + r * 1.3f, cx + r * 0.72f, cy + r * 0.7f)
            close()
        }
        c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fill })
        c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = stroke; setStyle(Paint.Style.STROKE); strokeWidth = dp(1.2f) })
        c.drawCircle(cx, cy, r * 0.36f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#7A0C0B") })
        return b
    }

    /** Small round badge: a water drop or "WC" on a coloured circle with a white ring. */
    private fun badgeBitmap(color: Int, what: String): Bitmap {
        val s = dp(26f).toInt()
        val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val r = s / 2f
        c.drawCircle(r, r, r - dp(1f), Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = Color.WHITE })
        c.drawCircle(r, r, r - dp(3f), Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
        val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = Color.WHITE }
        if (what == "drop") {
            val p = Path().apply {
                moveTo(r, r - dp(7f))
                cubicTo(r + dp(6f), r, r + dp(5f), r + dp(6f), r, r + dp(6f))
                cubicTo(r - dp(5f), r + dp(6f), r - dp(6f), r, r, r - dp(7f))
                close()
            }
            c.drawPath(p, white)
        } else {
            white.textSize = dp(9f); white.isFakeBoldText = true; white.textAlign = Paint.Align.CENTER
            c.drawText(what, r, r + dp(3.2f), white)
        }
        return b
    }

    /** Soft blue beam showing which way the phone faces. */
    private fun coneBitmap(spreadDeg: Float): Bitmap {
        val s = dp(90f).toInt()
        val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val cx = s / 2f; val cy = s / 2f
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(cx, cy, s / 2f, Color.argb(150, 66, 133, 244), Color.argb(0, 66, 133, 244), Shader.TileMode.CLAMP)
        }
        val path = Path().apply {
            moveTo(cx, cy)
            arcTo(0f, 0f, s.toFloat(), s.toFloat(), -90f - spreadDeg / 2, spreadDeg, false)
            close()
        }
        c.drawPath(path, p)
        return b
    }

    /** Blue navigation chevron with white border (driving and walking navigation). */
    private fun navArrowBitmap(fill: Int = Color.parseColor("#1A73E8")): Bitmap {
        val s = dp(44f).toInt()
        val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val path = Path().apply {
            moveTo(s / 2f, dp(4f))
            lineTo(s - dp(7f), s - dp(6f))
            lineTo(s / 2f, s - dp(14f))
            lineTo(dp(7f), s - dp(6f))
            close()
        }
        c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; setStyle(Paint.Style.STROKE); strokeWidth = dp(4f); strokeJoin = Paint.Join.ROUND })
        c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fill })
        return b
    }

    // ---------- own layers ----------

    private fun empty() = FeatureCollection.fromFeatures(emptyList<Feature>())

    private fun addOwnLayers(s: Style) {
        val below = GoogleStyle.firstLabelLayerId(s)
        for (id in listOf("downloaded", "zones", "route-alt", "route-main", "route-ends", "route-bubbles", "transit-lines", "transit-stops", "along", "results", "selected", "me")) s.addSource(GeoJsonSource(id, empty()))

        fun addUnder(layer: org.maplibre.android.style.layers.Layer) {
            if (below != null) s.addLayerBelow(layer, below) else s.addLayer(layer)
        }

        // Low-emission / congestion zones: faint red area with a dashed red edge
        // Areas already downloaded, shown greyed out while picking a new area
        addUnder(FillLayer("downloaded-fill", "downloaded").withProperties(
            PropertyFactory.fillColor("#5F6368"), PropertyFactory.fillOpacity(0.38f)))
        addUnder(LineLayer("downloaded-line", "downloaded").withProperties(
            PropertyFactory.lineColor("#3C4043"), PropertyFactory.lineWidth(2f), PropertyFactory.lineDasharray(arrayOf(2f, 1.5f))))
        s.addLayer(SymbolLayer("downloaded-label", "downloaded").withProperties(
            PropertyFactory.textField(Expression.get("label")), PropertyFactory.textSize(13f),
            PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
            PropertyFactory.textColor("#FFFFFF"), PropertyFactory.textHaloColor("#3C4043"), PropertyFactory.textHaloWidth(2f),
            PropertyFactory.textAllowOverlap(false), PropertyFactory.symbolPlacement(Property.SYMBOL_PLACEMENT_POINT)))
        addUnder(FillLayer("zones-fill", "zones").withProperties(PropertyFactory.fillColor("#D93025"), PropertyFactory.fillOpacity(0.07f)))
        addUnder(LineLayer("zones-edge", "zones").withProperties(
            PropertyFactory.lineColor("#D93025"), PropertyFactory.lineWidth(2f), PropertyFactory.lineOpacity(0.7f),
            PropertyFactory.lineDasharray(arrayOf(3f, 2f))))

        // Routes drawn like Google Maps: lines get thicker as you zoom in.
        // Alternatives: pale blue-grey with a darker edge, under the chosen route.
        addUnder(LineLayer("route-alt-casing", "route-alt").withProperties(
            PropertyFactory.lineColor("#7B95B5"), PropertyFactory.lineWidth(zoomWidth(6f, 9f, 16f)),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)))
        addUnder(LineLayer("route-alt-line", "route-alt").withProperties(
            PropertyFactory.lineColor("#B6C8E0"), PropertyFactory.lineWidth(zoomWidth(4f, 6.5f, 12f)),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)))
        // Chosen route: Google blue with a darker blue edge (solid for driving and cycling, blue dots on foot)
        addUnder(LineLayer("route-main-casing", "route-main").withProperties(
            PropertyFactory.lineColor("#0F53B6"), PropertyFactory.lineWidth(zoomWidth(7f, 10f, 18f)),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)))
        addUnder(LineLayer("route-main-line", "route-main").withProperties(
            PropertyFactory.lineColor("#1A73E8"), PropertyFactory.lineWidth(zoomWidth(4.5f, 7f, 13f)),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)))
        addUnder(LineLayer("route-walk-dots", "route-main").withProperties(
            PropertyFactory.lineColor("#1A73E8"), PropertyFactory.lineWidth(zoomWidth(5f, 7f, 11f)),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineDasharray(arrayOf(0f, 1.6f)),
            PropertyFactory.visibility(Property.NONE)))

        // Public transport: walking parts as grey dots, each ride in its line colour with a white edge
        addUnder(LineLayer("transit-walk", "transit-lines").withProperties(
            PropertyFactory.lineColor("#1A73E8"), PropertyFactory.lineWidth(zoomWidth(4f, 6f, 9f)),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineDasharray(arrayOf(0f, 1.6f))
        ).withFilter(Expression.eq(Expression.get("kind"), "walk")))
        addUnder(LineLayer("transit-ride-casing", "transit-lines").withProperties(
            PropertyFactory.lineColor("#FFFFFF"), PropertyFactory.lineWidth(zoomWidth(7f, 10f, 17f)),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)
        ).withFilter(Expression.eq(Expression.get("kind"), "ride")))
        addUnder(LineLayer("transit-ride", "transit-lines").withProperties(
            PropertyFactory.lineColor(Expression.toColor(Expression.get("color"))), PropertyFactory.lineWidth(zoomWidth(4.5f, 7f, 12f)),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)
        ).withFilter(Expression.eq(Expression.get("kind"), "ride")))
        s.addLayer(CircleLayer("transit-stop-dots", "transit-stops").withProperties(
            PropertyFactory.circleRadius(5f), PropertyFactory.circleColor("#FFFFFF"),
            PropertyFactory.circleStrokeColor(Expression.toColor(Expression.get("color"))), PropertyFactory.circleStrokeWidth(3f)))

        // Start (white dot, dark ring) and destination (red pin)
        s.addLayer(CircleLayer("route-start", "route-ends").withProperties(
            PropertyFactory.circleRadius(6f), PropertyFactory.circleColor("#FFFFFF"),
            PropertyFactory.circleStrokeColor("#3C4043"), PropertyFactory.circleStrokeWidth(3f)
        ).withFilter(Expression.eq(Expression.get("kind"), "start")))
        s.addLayer(SymbolLayer("route-dest", "route-ends").withProperties(
            PropertyFactory.iconImage("pin-dest"), PropertyFactory.iconAnchor(Property.ICON_ANCHOR_BOTTOM),
            PropertyFactory.iconAllowOverlap(true), PropertyFactory.iconIgnorePlacement(true)
        ).withFilter(Expression.eq(Expression.get("kind"), "end")))

        // Journey times on each route, like Google's bubbles
        s.addLayer(SymbolLayer("route-bubbles", "route-bubbles").withProperties(
            PropertyFactory.iconImage(Expression.get("img")), PropertyFactory.iconAnchor(Property.ICON_ANCHOR_BOTTOM_LEFT),
            PropertyFactory.iconAllowOverlap(true), PropertyFactory.iconIgnorePlacement(true),
            PropertyFactory.symbolSortKey(Expression.get("order"))))

        // Drinking water and toilets along a walk, hike or ride
        s.addLayer(SymbolLayer("along-water", "along").withProperties(
            PropertyFactory.iconImage("ic-water"), PropertyFactory.iconAllowOverlap(true), PropertyFactory.iconSize(1f)
        ).withFilter(Expression.eq(Expression.get("kind"), "water")))
        s.addLayer(SymbolLayer("along-wc", "along").withProperties(
            PropertyFactory.iconImage("ic-wc"), PropertyFactory.iconAllowOverlap(true), PropertyFactory.iconSize(1f)
        ).withFilter(Expression.eq(Expression.get("kind"), "toilets")))

        // Category results: small red dots with names (Google's list-result markers)
        s.addLayer(CircleLayer("results-dots", "results").withProperties(
            PropertyFactory.circleRadius(7f), PropertyFactory.circleColor("#EA4335"),
            PropertyFactory.circleStrokeColor("#FFFFFF"), PropertyFactory.circleStrokeWidth(2f)))
        s.addLayer(SymbolLayer("results-labels", "results").withProperties(
            PropertyFactory.textField(Expression.get("name")), PropertyFactory.textSize(12f),
            PropertyFactory.textFont(arrayOf("Noto Sans Regular")), PropertyFactory.textColor("#B31412"),
            PropertyFactory.textHaloColor(if (dark) "#1F2125" else "#FFFFFF"), PropertyFactory.textHaloWidth(1.5f),
            PropertyFactory.textOffset(arrayOf(0f, 1.2f)), PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
            PropertyFactory.textOptional(true), PropertyFactory.textMaxWidth(8f)))

        // Selected place: big red pin
        s.addLayer(SymbolLayer("selected-pin", "selected").withProperties(
            PropertyFactory.iconImage("pin-red"), PropertyFactory.iconAnchor(Property.ICON_ANCHOR_BOTTOM),
            PropertyFactory.iconAllowOverlap(true), PropertyFactory.iconIgnorePlacement(true)))

        // My location: accuracy halo, heading beam, white-ringed blue dot (or nav chevron)
        s.addLayer(CircleLayer("me-accuracy", "me").withProperties(
            PropertyFactory.circleRadius(0f), PropertyFactory.circleColor(staleColor("#4285F4", "#9AA0A6")), PropertyFactory.circleOpacity(0.15f),
            PropertyFactory.circleStrokeColor(staleColor("#4285F4", "#9AA0A6")), PropertyFactory.circleStrokeOpacity(0.3f), PropertyFactory.circleStrokeWidth(1f),
            PropertyFactory.circlePitchAlignment(Property.CIRCLE_PITCH_ALIGNMENT_MAP)))
        s.addLayer(SymbolLayer("me-heading", "me").withProperties(
            PropertyFactory.iconImage(Expression.get("cone")), PropertyFactory.iconRotate(Expression.get("heading")),
            PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
            PropertyFactory.iconPitchAlignment(Property.ICON_PITCH_ALIGNMENT_MAP),
            PropertyFactory.iconAllowOverlap(true), PropertyFactory.iconIgnorePlacement(true)
        ).withFilter(Expression.has("heading")))
        s.addLayer(CircleLayer("me-dot", "me").withProperties(
            PropertyFactory.circleRadius(8f), PropertyFactory.circleColor(staleColor("#1A73E8", "#9AA0A6")),
            PropertyFactory.circleStrokeColor("#FFFFFF"), PropertyFactory.circleStrokeWidth(2.5f)))
        s.addLayer(SymbolLayer("me-nav", "me").withProperties(
            PropertyFactory.iconImage(Expression.switchCase(Expression.get("stale"), Expression.literal("nav-arrow-grey"), Expression.literal("nav-arrow"))),
            PropertyFactory.iconRotate(Expression.get("course")),
            PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
            PropertyFactory.iconPitchAlignment(Property.ICON_PITCH_ALIGNMENT_MAP),
            PropertyFactory.iconAllowOverlap(true), PropertyFactory.iconIgnorePlacement(true),
            PropertyFactory.visibility(Property.NONE)))
    }

    /** Width that grows with zoom: thin when zoomed out, thick close up. */
    private fun zoomWidth(z10: Float, z14: Float, z18: Float): Expression = Expression.interpolate(
        Expression.exponential(1.5f), Expression.zoom(),
        Expression.stop(10, z10), Expression.stop(14, z14), Expression.stop(18, z18))

    /** Blue while your position is live; grey when there's no signal (like Google's grey dot). */
    private fun staleColor(live: String, stale: String): Expression =
        Expression.switchCase(Expression.get("stale"), Expression.color(Color.parseColor(stale)), Expression.color(Color.parseColor(live)))

    private fun redrawAll() {
        setNavArrow(navArrow)
        drawDownloaded()
        drawMe(); drawSelected(); drawResults(); drawRoutes(); drawTransit(); drawZones(); drawAlong()
        setTraffic(trafficOn, trafficKey, force = true)
        setHikingTrails(hikingOn, force = true)
    }

    // ---------- location ----------

    /**
     * Your position. [stale] draws the dot grey (no fresh signal). Each new position glides from
     * the old one over about a second, so the dot moves smoothly instead of jumping.
     */
    fun setMyLocation(geo: Geo?, accuracy: Float, heading: Float?, course: Float?, headingAccuracy: Float? = null, stale: Boolean = false) {
        val newHeading = if (navArrow) course ?: heading else heading
        meAccuracy = accuracy; meHeadingAccuracy = headingAccuracy; meStale = stale
        val from = shownGeo
        val target = meGeo
        meGeo = geo
        if (geo == null || from == null || from.distanceTo(geo) > 500 || from.distanceTo(geo) < 0.3) {
            if (geo == null || target != geo) { glide?.cancel(); shownGeo = geo }
            meHeading = newHeading; shownCourse = newHeading
            drawMe(); return
        }
        if (target == geo) { meHeading = newHeading; if (glide?.isRunning != true) shownCourse = newHeading; drawMe(); return }
        // A new fix: glide there
        glide?.cancel()
        val startCourse = shownCourse
        meHeading = newHeading
        glide = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 950
            interpolator = android.view.animation.LinearInterpolator()
            addUpdateListener { a ->
                val t = a.animatedFraction
                shownGeo = Geo(from.lat + (geo.lat - from.lat) * t, from.lon + (geo.lon - from.lon) * t)
                shownCourse = if (startCourse != null && newHeading != null) {
                    var d = newHeading - startCourse; if (d > 180) d -= 360; if (d < -180) d += 360
                    (startCourse + d * t + 360) % 360
                } else newHeading
                drawMe()
            }
            start()
        }
    }

    /** True if a screen tap at [ll] is on your blue dot. */
    private fun hitsMe(ll: LatLng): Boolean {
        val m = map ?: return false; val g = shownGeo ?: return false
        val a = m.projection.toScreenLocation(ll)
        val b = m.projection.toScreenLocation(LatLng(g.lat, g.lon))
        return kotlin.math.hypot((a.x - b.x).toDouble(), (a.y - b.y).toDouble()) < dp(26f)
    }

    fun setNavArrow(on: Boolean) {
        navArrow = on
        style?.let { s ->
            s.getLayer("me-nav")?.setProperties(PropertyFactory.visibility(if (on) Property.VISIBLE else Property.NONE))
            s.getLayer("me-dot")?.setProperties(PropertyFactory.visibility(if (on) Property.NONE else Property.VISIBLE))
            s.getLayer("me-heading")?.setProperties(PropertyFactory.visibility(if (on) Property.NONE else Property.VISIBLE))
            s.getLayer("me-accuracy")?.setProperties(PropertyFactory.visibility(if (on) Property.NONE else Property.VISIBLE))
        }
    }

    private fun drawMe() {
        val s = style ?: return
        val g = shownGeo ?: meGeo
        val src = s.getSourceAs<GeoJsonSource>("me") ?: return
        if (g == null) { src.setGeoJson(empty()); return }
        val f = Feature.fromGeometry(Point.fromLngLat(g.lon, g.lat))
        f.addBooleanProperty("stale", meStale)
        val h = shownCourse ?: meHeading
        // No compass beam while the position is old: it would point from the wrong place
        if (h != null && !meStale) f.addNumberProperty("heading", h)
        if (h != null) f.addNumberProperty("course", h)
        // Beam width follows compass accuracy, like Google: narrow when sure, wide when not
        val acc = meHeadingAccuracy ?: 30f
        f.addStringProperty("cone", when { acc <= 20f -> "cone-narrow"; acc <= 40f -> "cone-mid"; else -> "cone-wide" })
        if (h == null) f.addNumberProperty("course", 0)
        src.setGeoJson(FeatureCollection.fromFeatures(listOf(f)))
        updateAccuracyRadius()
    }

    /** Accuracy halo in metres -> screen size at the current zoom (MapLibre uses 512px world tiles). */
    private fun updateAccuracyRadius() {
        val m = map ?: return; val s = style ?: return; val g = shownGeo ?: meGeo ?: return
        val mpp = 40075016.686 * cos(Math.toRadians(g.lat)) / (512.0 * 2.0.pow(m.cameraPosition.zoom))
        val r = (meAccuracy / mpp).toFloat().coerceIn(0f, 400f)
        s.getLayer("me-accuracy")?.setProperties(PropertyFactory.circleRadius(if (r < 10f) 0f else r))
    }

    // ---------- pins & results ----------

    fun setSelected(p: Place?) { selected = p; drawSelected() }

    private fun drawSelected() {
        val src = style?.getSourceAs<GeoJsonSource>("selected") ?: return
        val p = selected
        src.setGeoJson(if (p == null) empty() else FeatureCollection.fromFeatures(listOf(Feature.fromGeometry(Point.fromLngLat(p.geo.lon, p.geo.lat)))))
    }

    fun setResults(list: List<Place>) { results = list; drawResults() }

    private fun drawResults() {
        val src = style?.getSourceAs<GeoJsonSource>("results") ?: return
        src.setGeoJson(FeatureCollection.fromFeatures(results.mapIndexed { i, p ->
            Feature.fromGeometry(Point.fromLngLat(p.geo.lon, p.geo.lat)).also { f ->
                f.addStringProperty("name", p.name); f.addNumberProperty("idx", i)
            }
        }))
    }

    // ---------- routes ----------

    fun setRoutes(list: List<Route>, active: Int, walking: Boolean, ends: Pair<Geo, Geo>?) {
        routes = list; activeRoute = active; walkingRoute = walking; routeEnds = ends
        drawRoutes()
    }

    private fun line(r: Route) = LineString.fromLngLats(r.shape.map { Point.fromLngLat(it.lon, it.lat) })

    /** While navigating, only the part of the route still ahead is drawn (it starts at your arrow). */
    fun setRouteProgress(at: Geo?) {
        routeProgress = at
        if (at == null) progressIndex = 0
        drawRoutes()
    }

    private fun remainingLine(r: Route, at: Geo): LineString {
        val pts = r.shape
        if (pts.size < 2) return line(r)
        // Nearest segment, searching forward from last time (you rarely go backwards)
        var best = progressIndex.coerceIn(0, pts.size - 2); var bestD = Double.MAX_VALUE
        val from = (progressIndex - 5).coerceAtLeast(0)
        for (i in from until pts.size - 1) {
            val d = segDist(at, pts[i], pts[i + 1])
            if (d < bestD) { bestD = d; best = i }
            if (i > progressIndex + 400 && bestD < 15) break
        }
        progressIndex = best
        val rest = listOf(at) + pts.subList(best + 1, pts.size)
        return LineString.fromLngLats(rest.map { Point.fromLngLat(it.lon, it.lat) })
    }

    private fun segDist(p: Geo, a: Geo, b: Geo): Double {
        val k = cos(Math.toRadians(p.lat))
        val ax = (a.lon - p.lon) * k; val ay = a.lat - p.lat
        val bx = (b.lon - p.lon) * k; val by = b.lat - p.lat
        val dx = bx - ax; val dy = by - ay
        val len = dx * dx + dy * dy
        val t = if (len == 0.0) 0.0 else (-(ax * dx + ay * dy) / len).coerceIn(0.0, 1.0)
        val x = ax + t * dx; val y = ay + t * dy
        return kotlin.math.sqrt(x * x + y * y) * 111_320.0
    }

    /** A point on route [r] that is far from the other routes, for its time bubble. */
    private fun bubbleSpot(r: Route, others: List<Route>): Geo {
        val pts = r.shape
        if (others.isEmpty() || pts.size < 3) return pts[(pts.size * 0.45).toInt().coerceIn(0, pts.lastIndex)]
        val step = (pts.size / 40).coerceAtLeast(1)
        var best = pts[pts.size / 2]; var bestD = -1.0
        for (i in (pts.size / 6) until (pts.size * 5 / 6) step step) {
            val p = pts[i]
            val d = others.minOf { o -> o.shape.filterIndexed { j, _ -> j % step == 0 }.minOf { it.distanceTo(p) } }
            if (d > bestD) { bestD = d; best = p }
        }
        return best
    }

    private fun drawBubbles(s: Style) {
        val src = s.getSourceAs<GeoJsonSource>("route-bubbles") ?: return
        if (routes.size < 2 || routeProgress != null) { src.setGeoJson(empty()); return }
        val feats = routes.mapIndexed { i, r ->
            val img = "route-bubble-$i"
            s.addImage(img, bubbleBitmap(com.rosestudios.derech.data.Format.duration(r.timeS), i == activeRoute))
            val p = bubbleSpot(r, routes.filterIndexed { j, _ -> j != i })
            Feature.fromGeometry(Point.fromLngLat(p.lon, p.lat)).also {
                it.addStringProperty("img", img); it.addNumberProperty("idx", i)
                it.addNumberProperty("order", if (i == activeRoute) 1 else 0)
            }
        }
        src.setGeoJson(FeatureCollection.fromFeatures(feats))
    }

    private fun drawRoutes() {
        val s = style ?: return
        val main = routes.getOrNull(activeRoute)
        val at = routeProgress
        s.getSourceAs<GeoJsonSource>("route-main")?.setGeoJson(
            if (main == null) empty() else FeatureCollection.fromFeatures(listOf(Feature.fromGeometry(if (at != null) remainingLine(main, at) else line(main)))))
        s.getSourceAs<GeoJsonSource>("route-alt")?.setGeoJson(FeatureCollection.fromFeatures(
            routes.mapIndexedNotNull { i, r -> if (i == activeRoute) null else Feature.fromGeometry(line(r)).also { it.addNumberProperty("idx", i) } }))
        val ends = routeEnds
        s.getSourceAs<GeoJsonSource>("route-ends")?.setGeoJson(if (ends == null || main == null) empty() else FeatureCollection.fromFeatures(listOf(
            Feature.fromGeometry(Point.fromLngLat(ends.first.lon, ends.first.lat)).also { it.addStringProperty("kind", "start") },
            Feature.fromGeometry(Point.fromLngLat(ends.second.lon, ends.second.lat)).also { it.addStringProperty("kind", "end") },
        )))
        val solid = if (walkingRoute) Property.NONE else Property.VISIBLE
        s.getLayer("route-main-casing")?.setProperties(PropertyFactory.visibility(solid))
        s.getLayer("route-main-line")?.setProperties(PropertyFactory.visibility(solid))
        s.getLayer("route-walk-dots")?.setProperties(PropertyFactory.visibility(if (walkingRoute) Property.VISIBLE else Property.NONE))
        drawBubbles(s)
    }

    // ---------- zones and amenities ----------

    fun setZones(z: List<Zone>) { zones = z; drawZones() }

    private var downloadedAreas: List<Pair<String, DoubleArray>> = emptyList()

    /** Grey boxes for areas already on the phone (empty list hides them). */
    fun setDownloadedAreas(a: List<Pair<String, DoubleArray>>) { downloadedAreas = a; drawDownloaded() }

    private fun drawDownloaded() {
        val src = style?.getSourceAs<GeoJsonSource>("downloaded") ?: return
        src.setGeoJson(FeatureCollection.fromFeatures(downloadedAreas.map { (name, b) ->
            Feature.fromGeometry(Polygon.fromLngLats(listOf(listOf(
                Point.fromLngLat(b[0], b[1]), Point.fromLngLat(b[2], b[1]), Point.fromLngLat(b[2], b[3]),
                Point.fromLngLat(b[0], b[3]), Point.fromLngLat(b[0], b[1]))))).also { it.addStringProperty("label", "✓ $name\nDownloaded") }
        }))
    }

    private fun drawZones() {
        val src = style?.getSourceAs<GeoJsonSource>("zones") ?: return
        src.setGeoJson(FeatureCollection.fromFeatures(zones.flatMap { z ->
            z.rings.map { ring -> Feature.fromGeometry(Polygon.fromLngLats(listOf(ring.map { Point.fromLngLat(it.lon, it.lat) }))) }
        }))
    }

    fun setAlong(a: List<Amenity>) { along = a; drawAlong() }

    private fun drawAlong() {
        val src = style?.getSourceAs<GeoJsonSource>("along") ?: return
        src.setGeoJson(FeatureCollection.fromFeatures(along.map { am ->
            Feature.fromGeometry(Point.fromLngLat(am.geo.lon, am.geo.lat)).also { it.addStringProperty("kind", am.kind) }
        }))
    }

    // ---------- public transport ----------

    fun setTransit(it: TransitItinerary?, ends: Pair<Geo, Geo>?) {
        transit = it
        if (it != null) { routes = emptyList(); routeEnds = ends; drawRoutes() }
        drawTransit()
    }

    private fun hex(c: Int?): String = String.format("#%06X", 0xFFFFFF and (c ?: Color.parseColor("#1A73E8")))

    private fun drawTransit() {
        val s = style ?: return
        val it = transit
        val lines = ArrayList<Feature>(); val stops = ArrayList<Feature>()
        it?.legs?.forEach { leg ->
            if (leg.shape.size >= 2) lines += Feature.fromGeometry(LineString.fromLngLats(leg.shape.map { p -> Point.fromLngLat(p.lon, p.lat) })).also { f ->
                f.addStringProperty("kind", if (leg.isWalk) "walk" else "ride")
                f.addStringProperty("color", hex(leg.color))
            }
            if (!leg.isWalk) for (st in listOf(leg.from, leg.to)) stops += Feature.fromGeometry(Point.fromLngLat(st.geo.lon, st.geo.lat)).also { f ->
                f.addStringProperty("color", hex(leg.color))
            }
        }
        s.getSourceAs<GeoJsonSource>("transit-lines")?.setGeoJson(FeatureCollection.fromFeatures(lines))
        s.getSourceAs<GeoJsonSource>("transit-stops")?.setGeoJson(FeatureCollection.fromFeatures(stops))
        if (it != null) {
            val ends = routeEnds
            s.getSourceAs<GeoJsonSource>("route-ends")?.setGeoJson(if (ends == null) empty() else FeatureCollection.fromFeatures(listOf(
                Feature.fromGeometry(Point.fromLngLat(ends.first.lon, ends.first.lat)).also { f -> f.addStringProperty("kind", "start") },
                Feature.fromGeometry(Point.fromLngLat(ends.second.lon, ends.second.lat)).also { f -> f.addStringProperty("kind", "end") },
            )))
        }
    }

    // ---------- hiking trails (Waymarked Trails) ----------

    /** Marked hiking routes from waymarkedtrails.org drawn over the map (OpenStreetMap data, CC BY-SA). */
    fun setHikingTrails(on: Boolean, force: Boolean = false) {
        val s = style ?: run { hikingOn = on; return }
        if (!force && on == hikingOn && (s.getLayer("hiking") != null) == on) return
        hikingOn = on
        s.getLayer("hiking")?.let { s.removeLayer(it) }
        s.getSource("hiking")?.let { s.removeSource(it) }
        if (!on) return
        s.addSource(RasterSource("hiking", TileSet("2.1.0", "https://tile.waymarkedtrails.org/hiking/{z}/{x}/{y}.png"), 256))
        val layer = RasterLayer("hiking", "hiking").withProperties(PropertyFactory.rasterOpacity(0.85f))
        if (s.getLayer("route-alt-casing") != null) s.addLayerBelow(layer, "route-alt-casing")
        else GoogleStyle.firstLabelLayerId(s)?.let { s.addLayerBelow(layer, it) } ?: s.addLayer(layer)
    }

    // ---------- compass mode ----------

    /** Keep you in the middle and turn the map with the phone, like Google's compass mode. */
    fun rotateWith(g: Geo, heading: Float) {
        val m = map ?: return
        val now = System.currentTimeMillis()
        if (now - lastRotate < 90) return
        lastRotate = now
        m.moveCamera(CameraUpdateFactory.newCameraPosition(
            CameraPosition.Builder(m.cameraPosition).target(LatLng(g.lat, g.lon)).bearing(heading.toDouble()).tilt(0.0)
                .padding(0.0, insetTop.toDouble(), 0.0, insetBottom.toDouble()).build()))
    }

    // ---------- live traffic (TomTom) ----------

    /** TomTom raster flow tiles: green / orange / red / dark red by speed relative to free flow. */
    fun setTraffic(on: Boolean, key: String, force: Boolean = false) {
        val s = style ?: run { trafficOn = on; trafficKey = key; return }
        if (!force && on == trafficOn && key == trafficKey && s.getLayer("traffic") != null == on) return
        trafficOn = on; trafficKey = key
        s.getLayer("traffic")?.let { s.removeLayer(it) }
        s.getSource("traffic")?.let { s.removeSource(it) }
        if (!on || key.isBlank()) return
        val flowStyle = if (dark) "relative0-dark" else "relative0"
        val url = "https://api.tomtom.com/traffic/map/4/tile/flow/$flowStyle/{z}/{x}/{y}.png?key=$key&tileSize=256&thickness=6"
        s.addSource(RasterSource("traffic", TileSet("2.1.0", url), 256))
        val layer = RasterLayer("traffic", "traffic").withProperties(PropertyFactory.rasterOpacity(0.9f))
        // Above roads, under routes and labels
        if (s.getLayer("route-alt-casing") != null) s.addLayerBelow(layer, "route-alt-casing")
        else GoogleStyle.firstLabelLayerId(s)?.let { s.addLayerBelow(layer, it) } ?: s.addLayer(layer)
    }

    // ---------- clicks ----------

    private fun handleClick(ll: LatLng) {
        val m = map ?: return; val s = style ?: return
        val pt: PointF = m.projection.toScreenLocation(ll)
        val box = android.graphics.RectF(pt.x - dp(12f), pt.y - dp(12f), pt.x + dp(12f), pt.y + dp(12f))
        m.queryRenderedFeatures(box, "results-dots", "results-labels").firstOrNull()?.let { f ->
            f.getNumberProperty("idx")?.toInt()?.let { onResultClick(it); return }
        }
        if (hitsMe(ll)) { onMeClick(); return }
        m.queryRenderedFeatures(box, "route-bubbles", "route-alt-line", "route-alt-casing").firstOrNull()?.let { f ->
            f.getNumberProperty("idx")?.toInt()?.let { onRouteClick(it); return }
        }
        val poiIds = GoogleStyle.poiLayerIds(s)
        if (poiIds.isNotEmpty()) {
            m.queryRenderedFeatures(box, *poiIds).firstOrNull { it.hasProperty("name") }?.let { f ->
                val name = f.getStringProperty("name") ?: ""
                val cls = (if (f.hasProperty("subclass")) f.getStringProperty("subclass") else null)
                    ?: (if (f.hasProperty("class")) f.getStringProperty("class") else null) ?: ""
                val p = f.geometry() as? Point
                val geo = if (p != null) Geo(p.latitude(), p.longitude()) else Geo(ll.latitude, ll.longitude)
                if (name.isNotBlank()) { onPoiClick(name, cls, geo); return }
            }
        }
        onMapClick(Geo(ll.latitude, ll.longitude))
    }

    // ---------- camera ----------

    /**
     * Tell the map how much of it is covered by the top bar and the bottom sheet (px), so "centre"
     * means the middle of the part you can see.
     */
    fun setInsets(top: Int, bottom: Int) {
        insetTop = top; insetBottom = if (view.height > 0) bottom.coerceAtMost((view.height * 0.6).toInt()) else bottom
    }

    /** Is this point hidden under the bottom sheet or top bar (or off screen)? */
    fun isCovered(g: Geo): Boolean {
        val m = map ?: return false
        val p = m.projection.toScreenLocation(LatLng(g.lat, g.lon))
        return p.y > view.height - insetBottom - dp(24f) || p.y < insetTop + dp(24f) || p.x < 0 || p.x > view.width
    }

    fun moveTo(g: Geo, zoom: Double? = null, animate: Boolean = true) {
        val m = map ?: return
        val builder = CameraPosition.Builder().target(LatLng(g.lat, g.lon))
            .padding(0.0, insetTop.toDouble(), 0.0, insetBottom.toDouble())
        if (zoom != null) builder.zoom(zoom)
        val pos = builder.build()
        if (animate) m.animateCamera(CameraUpdateFactory.newCameraPosition(pos), 700) else m.moveCamera(CameraUpdateFactory.newCameraPosition(pos))
    }

    /** Fit points on screen, leaving room for the top card and bottom sheet (in px). */
    fun fit(points: List<Geo>, top: Int, bottom: Int, side: Int = dp(40f).toInt()) {
        val m = map ?: return
        if (points.isEmpty()) return
        if (points.size == 1 || points.all { it == points[0] }) { moveTo(points[0], 15.0); return }
        runCatching {
            val b = LatLngBounds.Builder().includes(points.map { LatLng(it.lat, it.lon) }).build()
            m.animateCamera(CameraUpdateFactory.newLatLngBounds(b, 0.0, 0.0, side, maxOf(top, insetTop + side), side, maxOf(bottom, insetBottom + side)), 800)
        }
    }

    /** Navigation camera: behind the arrow, tilted for driving, flat for walking. */
    fun follow(g: Geo, bearing: Float?, driving: Boolean, speedMps: Float) {
        val m = map ?: return
        val zoom = if (driving) (if (speedMps > 22) 15.5 else if (speedMps > 12) 16.3 else 17.0) else 17.8
        val pos = CameraPosition.Builder().target(LatLng(g.lat, g.lon)).zoom(zoom)
            .bearing((bearing ?: m.cameraPosition.bearing.toFloat()).toDouble())
            .tilt(if (driving) 50.0 else 20.0)
            .padding(0.0, view.height * (if (driving) 0.45 else 0.3), 0.0, 0.0)
            .build()
        m.animateCamera(CameraUpdateFactory.newCameraPosition(pos), 900)
    }

    /** Back to a flat, north-up map (after directions or navigation), keeping the place in view. */
    fun flatten(target: Geo? = null, zoom: Double? = null) {
        val m = map ?: return
        val b = CameraPosition.Builder(m.cameraPosition).bearing(0.0).tilt(0.0)
            .padding(0.0, insetTop.toDouble(), 0.0, insetBottom.toDouble())
        target?.let { b.target(LatLng(it.lat, it.lon)) }
        zoom?.let { b.zoom(it) }
        m.animateCamera(CameraUpdateFactory.newCameraPosition(b.build()), 600)
    }

    /** The 3D button: tilt the map like Google's 3D view, or back to flat. */
    fun setTilted(tilted: Boolean) {
        val m = map ?: return
        m.animateCamera(CameraUpdateFactory.newCameraPosition(
            CameraPosition.Builder(m.cameraPosition).tilt(if (tilted) 55.0 else 0.0).build()), 500)
    }

    val tilt: Double get() = map?.cameraPosition?.tilt ?: 0.0

    fun resetNorth() {
        val m = map ?: return
        m.animateCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder(m.cameraPosition).bearing(0.0).tilt(0.0).build()), 400)
    }

    /** What's on screen: [west, south, east, north]. */
    fun visibleBox(): DoubleArray? = map?.projection?.visibleRegion?.latLngBounds?.let {
        doubleArrayOf(it.longitudeWest, it.latitudeSouth, it.longitudeEast, it.latitudeNorth)
    }

    /** The map area inside a rectangle on screen (px): [west, south, east, north]. */
    fun boxFromScreen(left: Float, top: Float, right: Float, bottom: Float): DoubleArray? {
        val pr = map?.projection ?: return null
        val corners = listOf(PointF(left, top), PointF(right, top), PointF(left, bottom), PointF(right, bottom)).map { pr.fromScreenLocation(it) }
        return doubleArrayOf(corners.minOf { it.longitude }, corners.minOf { it.latitude }, corners.maxOf { it.longitude }, corners.maxOf { it.latitude })
    }

    fun target(): Geo? = map?.cameraPosition?.target?.let { Geo(it.latitude, it.longitude) }
    fun zoom(): Double = map?.cameraPosition?.zoom ?: 12.0
}
