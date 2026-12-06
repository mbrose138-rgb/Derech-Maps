package com.rosestudios.derech.map

import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.BackgroundLayer
import org.maplibre.android.style.layers.FillExtrusionLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.Layer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer

/**
 * Repaints the free OpenFreeMap "Liberty" style (OpenStreetMap data) in Google Maps colours:
 * pale grey land, soft green parks, light blue water, white streets, yellow motorways, grey labels.
 */
object GoogleStyle {

    /** Free vector map, no key needed. */
    const val STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"

    data class Palette(
        val land: String, val park: String, val wood: String, val water: String, val waterLabel: String,
        val building: String, val buildingOutline: String, val residential: String, val hospital: String, val school: String,
        val road: String, val roadCasing: String, val major: String, val majorCasing: String,
        val motorway: String, val motorwayCasing: String, val path: String, val rail: String, val boundary: String,
        val label: String, val labelStrong: String, val halo: String, val poiDefault: String,
        val poiFood: String, val poiShop: String, val poiPark: String, val poiTransit: String, val poiHealth: String, val poiCulture: String,
    )

    val light = Palette(
        land = "#F5F5F3", park = "#C5E8C5", wood = "#CFE9CF", water = "#9FCBF4", waterLabel = "#2E6FB4",
        building = "#E8E9ED", buildingOutline = "#DADCE0", residential = "#F1F1EF", hospital = "#FBE3E1", school = "#F7F0DC",
        road = "#FFFFFF", roadCasing = "#DCDDE0", major = "#FFFFFF", majorCasing = "#CDD0D4",
        motorway = "#FCD775", motorwayCasing = "#E3B347", path = "#BFC3C8", rail = "#BDC1C6", boundary = "#9AA0A6",
        label = "#5F6368", labelStrong = "#3C4043", halo = "#FFFFFF", poiDefault = "#70757A",
        poiFood = "#E37400", poiShop = "#1A73E8", poiPark = "#188038", poiTransit = "#1967D2", poiHealth = "#D93025", poiCulture = "#12B5CB",
    )

    val dark = Palette(
        land = "#1F2125", park = "#1E3B2C", wood = "#1C3427", water = "#17263C", waterLabel = "#7DA7D9",
        building = "#2B2E33", buildingOutline = "#34373C", residential = "#222428", hospital = "#3A2626", school = "#36301F",
        road = "#3C4043", roadCasing = "#2A2C30", major = "#4A4E53", majorCasing = "#2A2C30",
        motorway = "#7A6A47", motorwayCasing = "#55492F", path = "#4A4E53", rail = "#4A4E53", boundary = "#80868B",
        label = "#9AA0A6", labelStrong = "#C9CCD0", halo = "#1F2125", poiDefault = "#9AA0A6",
        poiFood = "#F29900", poiShop = "#8AB4F8", poiPark = "#81C995", poiTransit = "#8AB4F8", poiHealth = "#F28B82", poiCulture = "#78D9EC",
    )

    private fun sourceLayer(l: Layer): String = when (l) {
        is LineLayer -> l.sourceLayer
        is FillLayer -> l.sourceLayer
        is SymbolLayer -> l.sourceLayer
        is FillExtrusionLayer -> l.sourceLayer
        else -> ""
    } ?: ""

    /** Apply the palette. Errors on single layers are ignored so one odd layer can't blank the map. */
    fun apply(style: Style, p: Palette) {
        for (l in style.layers) runCatching { paint(l, p) }
    }

    private fun paint(l: Layer, p: Palette) {
        val id = l.id
        val src = sourceLayer(l)
        when (l) {
            is BackgroundLayer -> l.setProperties(PropertyFactory.backgroundColor(p.land))
            is FillLayer -> {
                val color = when {
                    src == "water" -> p.water
                    src == "park" -> p.park
                    src == "landcover" && (id.contains("wood") || id.contains("forest")) -> p.wood
                    src == "landcover" && id.contains("ice") -> p.land
                    src == "landcover" -> p.park
                    src == "landuse" && id.contains("hospital") -> p.hospital
                    src == "landuse" && id.contains("school") -> p.school
                    src == "landuse" && (id.contains("cemetery") || id.contains("pitch") || id.contains("track")) -> p.park
                    src == "landuse" -> p.residential
                    src == "building" -> p.building
                    src == "aeroway" -> p.building
                    src == "transportation" -> p.road
                    id.contains("natural_earth") -> null
                    else -> null
                }
                if (color != null) l.setProperties(PropertyFactory.fillColor(color), PropertyFactory.fillOpacity(1f))
                if (src == "building") l.setProperties(PropertyFactory.fillOutlineColor(p.buildingOutline))
                if (id.contains("outline")) l.setProperties(PropertyFactory.fillOpacity(0f))
            }
            is FillExtrusionLayer -> l.setProperties(PropertyFactory.fillExtrusionColor(p.building), PropertyFactory.fillExtrusionOpacity(0.85f))
            is LineLayer -> {
                val casing = id.contains("casing")
                val color = when {
                    src == "waterway" -> p.water
                    src == "boundary" -> p.boundary
                    src == "aeroway" -> p.building
                    src == "transportation" -> when {
                        id.contains("rail") || id.contains("transit") -> p.rail
                        id.contains("path") || id.contains("pedestrian") || id.contains("track") -> p.path
                        id.contains("motorway") || id.contains("trunk") -> if (casing) p.motorwayCasing else p.motorway
                        id.contains("primary") || id.contains("secondary") || id.contains("tertiary") || id.contains("major") ->
                            if (casing) p.majorCasing else p.major
                        else -> if (casing) p.roadCasing else p.road
                    }
                    id.contains("park") -> p.park
                    else -> null
                }
                if (color != null) l.setProperties(PropertyFactory.lineColor(color))
            }
            is SymbolLayer -> {
                val textColor: Expression = when {
                    src == "water_name" || src == "waterway" || id.contains("water") -> Expression.color(android.graphics.Color.parseColor(p.waterLabel))
                    src == "place" -> Expression.color(android.graphics.Color.parseColor(p.labelStrong))
                    src == "poi" -> poiColor(p)
                    else -> Expression.color(android.graphics.Color.parseColor(p.label))
                }
                l.setProperties(
                    PropertyFactory.textColor(textColor),
                    PropertyFactory.textHaloColor(p.halo),
                    PropertyFactory.textHaloWidth(1.4f),
                )
            }
            else -> {}
        }
    }

    /** POI label colours by category, like Google: food orange, shops blue, parks green, health red. */
    private fun poiColor(p: Palette): Expression {
        fun c(hex: String) = Expression.color(android.graphics.Color.parseColor(hex))
        return Expression.match(
            Expression.get("class"), c(p.poiDefault),
            Expression.stop("restaurant", c(p.poiFood)), Expression.stop("fast_food", c(p.poiFood)),
            Expression.stop("cafe", c(p.poiFood)), Expression.stop("bar", c(p.poiFood)), Expression.stop("beer", c(p.poiFood)),
            Expression.stop("ice_cream", c(p.poiFood)), Expression.stop("bakery", c(p.poiFood)),
            Expression.stop("shop", c(p.poiShop)), Expression.stop("grocery", c(p.poiShop)), Expression.stop("clothing_store", c(p.poiShop)),
            Expression.stop("park", c(p.poiPark)), Expression.stop("garden", c(p.poiPark)), Expression.stop("campsite", c(p.poiPark)),
            Expression.stop("playground", c(p.poiPark)), Expression.stop("pitch", c(p.poiPark)),
            Expression.stop("bus", c(p.poiTransit)), Expression.stop("railway", c(p.poiTransit)), Expression.stop("tram", c(p.poiTransit)),
            Expression.stop("hospital", c(p.poiHealth)), Expression.stop("pharmacy", c(p.poiHealth)), Expression.stop("doctors", c(p.poiHealth)),
            Expression.stop("museum", c(p.poiCulture)), Expression.stop("theatre", c(p.poiCulture)), Expression.stop("cinema", c(p.poiCulture)),
            Expression.stop("art_gallery", c(p.poiCulture)), Expression.stop("attraction", c(p.poiCulture)),
        )
    }

    /** Walking mode shows every footpath and shop; driving mode hides paths and small places to cut clutter. */
    fun applyMode(style: Style, driving: Boolean) {
        for (l in style.layers) runCatching {
            val id = l.id
            val src = sourceLayer(l)
            val isPath = src == "transportation" && (id.contains("path") || id.contains("pedestrian"))
            val isMinorPoi = id == "poi_r20" || id == "poi_r7" || id.startsWith("highway-name-path")
            if (isPath || isMinorPoi) l.setProperties(PropertyFactory.visibility(if (driving) Property.NONE else Property.VISIBLE))
            if (isPath && !driving && l is LineLayer) l.setProperties(PropertyFactory.lineOpacity(1f))
        }
    }

    fun set3dBuildings(style: Style, on: Boolean) {
        for (l in style.layers) if (l is FillExtrusionLayer) runCatching {
            l.setProperties(PropertyFactory.visibility(if (on) Property.VISIBLE else Property.NONE))
        }
    }

    /** Ids of the map's own place-label layers, used to make labels tappable. */
    fun poiLayerIds(style: Style): Array<String> =
        style.layers.filter { it is SymbolLayer && (sourceLayer(it) == "poi" || it.id.startsWith("poi")) }.map { it.id }.toTypedArray()

    /** First label layer: traffic and routes go under it so street names stay readable. */
    fun firstLabelLayerId(style: Style): String? = style.layers.firstOrNull { it is SymbolLayer }?.id
}
