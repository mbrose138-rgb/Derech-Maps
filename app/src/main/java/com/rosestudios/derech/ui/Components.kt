package com.rosestudios.derech.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.filled.DirectionsBoat
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.EvStation
import androidx.compose.material.icons.filled.ForkLeft
import androidx.compose.material.icons.filled.ForkRight
import androidx.compose.material.icons.filled.Hotel
import androidx.compose.material.icons.filled.LocalAtm
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.LocalCarWash
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.LocalGroceryStore
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material.icons.filled.LocalPharmacy
import androidx.compose.material.icons.filled.Merge
import androidx.compose.material.icons.filled.Park
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.RampLeft
import androidx.compose.material.icons.filled.RampRight
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.RoundaboutRight
import androidx.compose.material.icons.filled.Straight
import androidx.compose.material.icons.filled.TurnLeft
import androidx.compose.material.icons.filled.TurnRight
import androidx.compose.material.icons.filled.TurnSharpLeft
import androidx.compose.material.icons.filled.TurnSharpRight
import androidx.compose.material.icons.filled.TurnSlightLeft
import androidx.compose.material.icons.filled.TurnSlightRight
import androidx.compose.material.icons.filled.UTurnLeft
import androidx.compose.material.icons.filled.UTurnRight
import androidx.compose.material.icons.filled.Wc
import androidx.compose.material.icons.filled.DirectionsTransit
import androidx.compose.material.icons.filled.Hiking
import androidx.compose.material.icons.filled.Tram
import androidx.compose.material.icons.filled.Subway
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rosestudios.derech.data.AppMode
import com.rosestudios.derech.data.Category
import com.rosestudios.derech.data.OpeningHours
import com.rosestudios.derech.data.Place
import com.rosestudios.derech.ui.theme.GColors

val PillShape = RoundedCornerShape(50)

/** Round white map button with a soft shadow, like Google's layer / location buttons. */
@Composable
fun MapFab(icon: ImageVector, desc: String, modifier: Modifier = Modifier, size: Dp = 44.dp, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
           container: Color = MaterialTheme.colorScheme.surface, iconRotation: Float = 0f, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = CircleShape, color = container, shadowElevation = 3.dp, tonalElevation = 0.dp, modifier = modifier.size(size)) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, desc, tint = tint, modifier = Modifier.size(size * 0.5f).then(if (iconRotation != 0f) Modifier.rotateDeg(iconRotation) else Modifier))
        }
    }
}

fun Modifier.rotateDeg(d: Float): Modifier = this.rotate(d)

/** Google category chip: white, rounded, small shadow, coloured icon. */
@Composable
fun CategoryChip(c: Category, selected: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick, shape = PillShape, shadowElevation = 2.dp,
        color = if (selected) cs.secondaryContainer else cs.surface,
        contentColor = if (selected) cs.onSecondaryContainer else cs.onSurface,
        modifier = Modifier.height(32.dp),
    ) {
        Row(Modifier.padding(start = 10.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(categoryIcon(c.id), null, tint = if (selected) cs.onSecondaryContainer else categoryTint(c.id), modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(c.label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

fun categoryIcon(id: String): ImageVector = when (id) {
    "restaurants" -> Icons.Filled.Restaurant
    "coffee" -> Icons.Filled.LocalCafe
    "groceries" -> Icons.Filled.LocalGroceryStore
    "transit" -> Icons.Filled.DirectionsBus
    "pharmacies" -> Icons.Filled.LocalPharmacy
    "toilets" -> Icons.Filled.Wc
    "atms" -> Icons.Filled.LocalAtm
    "parks" -> Icons.Filled.Park
    "petrol" -> Icons.Filled.LocalGasStation
    "ev" -> Icons.Filled.EvStation
    "parking" -> Icons.Filled.LocalParking
    "carwash" -> Icons.Filled.LocalCarWash
    "hotels" -> Icons.Filled.Hotel
    else -> Icons.Filled.Place
}

fun categoryTint(id: String): Color = when (id) {
    "restaurants", "coffee" -> GColors.Amber
    "parks" -> GColors.Green
    "pharmacies" -> GColors.Red
    "transit", "parking", "groceries", "atms", "ev", "petrol", "carwash", "hotels", "toilets" -> GColors.Blue
    else -> Color(0xFF70757A)
}

/** Icon for a place, from its OpenStreetMap tag. */
fun placeIcon(p: Place): ImageVector = when (p.osmValue) {
    "restaurant", "fast_food" -> Icons.Filled.Restaurant
    "cafe" -> Icons.Filled.LocalCafe
    "supermarket", "convenience" -> Icons.Filled.LocalGroceryStore
    "bus_stop", "station", "tram_stop", "halt" -> Icons.Filled.DirectionsBus
    "pharmacy" -> Icons.Filled.LocalPharmacy
    "fuel" -> Icons.Filled.LocalGasStation
    "parking" -> Icons.Filled.LocalParking
    "charging_station" -> Icons.Filled.EvStation
    "park" -> Icons.Filled.Park
    "hotel" -> Icons.Filled.Hotel
    "atm", "bank" -> Icons.Filled.LocalAtm
    else -> Icons.Filled.Place
}

/** Walking / Driving switch: the two separate app modes. */
@Composable
fun ModeToggle(mode: AppMode, onChange: (AppMode) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(shape = PillShape, color = cs.surface, shadowElevation = 2.dp, modifier = Modifier.height(32.dp)) {
        Row(Modifier.padding(2.dp), verticalAlignment = Alignment.CenterVertically) {
            for ((m, icon) in listOf(AppMode.WALKING to Icons.AutoMirrored.Filled.DirectionsWalk, AppMode.DRIVING to Icons.Filled.DirectionsCar)) {
                val on = m == mode
                val bg by animateColorAsState(if (on) cs.primary else Color.Transparent, label = "mode")
                Box(
                    Modifier.clip(PillShape).background(bg).clickable { onChange(m) }.padding(horizontal = 10.dp).height(28.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, if (m == AppMode.WALKING) "Walking mode" else "Driving mode", tint = if (on) cs.onPrimary else cs.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

/** Google-style action buttons in the place sheet: first one filled blue, the rest outlined. */
@Composable
fun ActionPill(text: String, icon: ImageVector, filled: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick, shape = PillShape,
        color = if (filled) cs.primary else Color.Transparent,
        contentColor = if (filled) cs.onPrimary else cs.primary,
        border = if (filled) null else BorderStroke(1.dp, cs.outlineVariant),
        modifier = Modifier.height(36.dp),
    ) {
        Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

/** "Open · Closes 18:00" in green, or "Closed · Opens 09:00" in red. */
@Composable
fun OpenStatus(hours: String, modifier: Modifier = Modifier) {
    if (hours.isBlank()) return
    val s = OpeningHours.status(hours)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (s == null) {
            Text(hours, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else {
            Text(if (s.open) "Open" else "Closed", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                color = if (s.open) GColors.Green else GColors.TrafficRed)
            Text(" · ${s.detail}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

/** Small grey drag handle at the top of a bottom sheet. */
@Composable
fun SheetHandle(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.width(32.dp).height(4.dp).clip(PillShape).background(MaterialTheme.colorScheme.outlineVariant))
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 6.dp))
}

@Composable
fun DetailRow(icon: ImageVector, text: String, sub: String? = null, onClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(20.dp))
        Column(Modifier.weight(1f)) {
            Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun ThinDivider(start: Dp = 0.dp) = HorizontalDivider(Modifier.padding(start = start), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

/** Round icon badge used in lists (search results, saved places, steps). */
@Composable
fun IconBadge(icon: ImageVector, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant, bg: Color = MaterialTheme.colorScheme.surfaceVariant, size: Dp = 36.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(size * 0.55f))
    }
}

/** Turn arrow for a Valhalla maneuver type. */
fun maneuverIcon(type: Int): ImageVector = when (type) {
    2, 9 -> Icons.Filled.TurnSlightRight
    3, 16 -> Icons.Filled.TurnSlightLeft
    10 -> Icons.Filled.TurnRight
    11 -> Icons.Filled.TurnSharpRight
    12 -> Icons.Filled.UTurnRight
    13 -> Icons.Filled.UTurnLeft
    14 -> Icons.Filled.TurnSharpLeft
    15 -> Icons.Filled.TurnLeft
    18, 20 -> Icons.Filled.RampRight
    19, 21 -> Icons.Filled.RampLeft
    23 -> Icons.Filled.ForkRight
    24 -> Icons.Filled.ForkLeft
    25, 37, 38 -> Icons.Filled.Merge
    26, 27 -> Icons.Filled.RoundaboutRight
    28, 29 -> Icons.Filled.DirectionsBoat
    4, 5, 6 -> Icons.Filled.Place
    else -> Icons.Filled.Straight
}

@Composable
fun travelIcon(m: com.rosestudios.derech.data.TravelMode): ImageVector = when (m) {
    com.rosestudios.derech.data.TravelMode.DRIVE -> Icons.Filled.DirectionsCar
    com.rosestudios.derech.data.TravelMode.TRANSIT -> Icons.Filled.DirectionsTransit
    com.rosestudios.derech.data.TravelMode.WALK -> Icons.AutoMirrored.Filled.DirectionsWalk
    com.rosestudios.derech.data.TravelMode.HIKE -> Icons.Filled.Hiking
    com.rosestudios.derech.data.TravelMode.CYCLE -> Icons.AutoMirrored.Filled.DirectionsBike
}

/** Icon for a public transport mode from Transitous (BUS, TRAM, SUBWAY, RAIL...). */
fun transitIcon(mode: String): ImageVector = when (mode) {
    "WALK" -> Icons.AutoMirrored.Filled.DirectionsWalk
    "BIKE" -> Icons.AutoMirrored.Filled.DirectionsBike
    "BUS", "COACH" -> Icons.Filled.DirectionsBus
    "TRAM" -> Icons.Filled.Tram
    "SUBWAY", "METRO" -> Icons.Filled.Subway
    "FERRY" -> Icons.Filled.DirectionsBoat
    "AIRPLANE" -> Icons.Filled.Flight
    else -> Icons.Filled.Train
}

/** Google-style line badge: the line's own colour with its number, e.g. a red "73" bus chip. */
@Composable
fun LineChip(mode: String, line: String, color: Int?, textColor: Int?, compact: Boolean = false) {
    val bg = color?.let { Color(it) } ?: MaterialTheme.colorScheme.secondaryContainer
    val fg = textColor?.let { Color(it) } ?: if (color != null) readableOn(Color(color)) else MaterialTheme.colorScheme.onSecondaryContainer
    Surface(shape = RoundedCornerShape(6.dp), color = bg, contentColor = fg) {
        Row(Modifier.padding(horizontal = if (compact) 5.dp else 7.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(transitIcon(mode), null, modifier = Modifier.size(if (compact) 13.dp else 15.dp))
            if (line.isNotBlank()) {
                Spacer(Modifier.width(3.dp))
                Text(line, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
    }
}

private fun readableOn(c: Color): Color = if ((0.299 * c.red + 0.587 * c.green + 0.114 * c.blue) > 0.6) Color.Black else Color.White

/** Height profile of a route with total climb and descent, for walks, hikes and bike rides. */
@Composable
fun ElevationChart(heights: List<Double>, stepM: Double, miles: Boolean, modifier: Modifier = Modifier) {
    if (heights.size < 3) return
    val cs = MaterialTheme.colorScheme
    val min = heights.min(); val max = heights.max()
    val climb = heights.zipWithNext().sumOf { (a, b) -> (b - a).coerceAtLeast(0.0) }
    val descent = heights.zipWithNext().sumOf { (a, b) -> (a - b).coerceAtLeast(0.0) }
    fun h(m: Double) = if (miles) "${(m * 3.28084).toInt()} ft" else "${m.toInt()} m"
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Landscape, null, tint = GColors.Green, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("↑ ${h(climb)}   ↓ ${h(descent)}", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.weight(1f))
            Text("${h(min)}–${h(max)}", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
        }
        val line = cs.primary; val fill = cs.primary.copy(alpha = 0.18f)
        androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(56.dp).padding(top = 6.dp)) {
            val range = (max - min).coerceAtLeast(10.0)
            val pts = heights.mapIndexed { i, v ->
                androidx.compose.ui.geometry.Offset(size.width * i / (heights.size - 1), (size.height - (v - min) / range * size.height).toFloat())
            }
            val area = androidx.compose.ui.graphics.Path().apply {
                moveTo(0f, size.height); pts.forEach { lineTo(it.x, it.y) }; lineTo(size.width, size.height); close()
            }
            drawPath(area, fill)
            val stroke = androidx.compose.ui.graphics.Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) } }
            drawPath(stroke, line, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()))
        }
        Text(com.rosestudios.derech.data.Format.distance(stepM * (heights.size - 1), miles), style = MaterialTheme.typography.labelSmall,
            color = cs.onSurfaceVariant, modifier = Modifier.align(Alignment.End))
    }
}

/** "3 min" / "14:05" for a departure time; "Now" when it's leaving. */
fun minutesUntil(ms: Long): String {
    val m = ((ms - System.currentTimeMillis()) / 60000.0).let { kotlin.math.floor(it).toLong() }
    return when {
        m <= 0 -> "Now"
        m < 60 -> "$m min"
        else -> clock(ms)
    }
}

fun clock(ms: Long): String {
    val t = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
    return "%02d:%02d".format(t.hour, t.minute)
}

@Composable
fun Dot(color: Color, size: Dp = 10.dp) {
    Icon(Icons.Filled.Circle, null, tint = color, modifier = Modifier.size(size))
}

val ListPadding = PaddingValues(bottom = 24.dp)
val Spaced = Arrangement.spacedBy(8.dp)

