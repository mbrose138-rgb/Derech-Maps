package com.rosestudios.derech.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import com.rosestudios.derech.data.ThemeMode

/**
 * Same look as Shir Player: Pixel-style Material 3 with the "Pixel" palette (pale-blue accents),
 * optional Material You colours, and type sized for narrow ~267dp screens.
 * Light mode uses Google Maps' own white surfaces and Google blue.
 */

// Shir Player "Pixel" dark palette
private val DarkScheme = darkColorScheme(
    primary = Color(0xFFA9C7FF), onPrimary = Color(0xFF062E6F),
    primaryContainer = Color(0xFF2D4678), onPrimaryContainer = Color(0xFFD8E2FF),
    secondary = Color(0xFFDDE7F8).copy(alpha = 0.85f), onSecondary = Color(0xFF06284D),
    secondaryContainer = Color(0xFF2A3A55), onSecondaryContainer = Color(0xFFD8E2FF),
    tertiary = Color(0xFFA7D3B9), onTertiary = Color(0xFF0E3A24),
    tertiaryContainer = Color(0xFF1F4A33), onTertiaryContainer = Color(0xFFC4F0D4),
    background = Color(0xFF101621), onBackground = Color(0xFFDDE7F8),
    surface = Color(0xFF101621), onSurface = Color(0xFFDDE7F8),
    surfaceVariant = Color(0xFF1C2A42), onSurfaceVariant = Color(0xFFB5C5E2),
    surfaceContainerLowest = Color(0xFF0A0E15), surfaceContainerLow = Color(0xFF141B27),
    surfaceContainer = Color(0xFF182131), surfaceContainerHigh = Color(0xFF1C2A42), surfaceContainerHighest = Color(0xFF26344D),
    outline = Color(0xFFB5C5E2).copy(alpha = 0.6f), outlineVariant = Color(0xFF2A3850),
    error = Color(0xFFF28B82), onError = Color(0xFF5C0B05),
)

// Google Maps light: white cards, Google blue actions, grey text
private val LightScheme = lightColorScheme(
    primary = Color(0xFF1A73E8), onPrimary = Color.White,
    primaryContainer = Color(0xFFD3E3FD), onPrimaryContainer = Color(0xFF041E49),
    secondary = Color(0xFF0B57D0), onSecondary = Color.White,
    secondaryContainer = Color(0xFFC2E7FF), onSecondaryContainer = Color(0xFF001D35),
    tertiary = Color(0xFF188038), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFC4EED0), onTertiaryContainer = Color(0xFF072711),
    background = Color(0xFFF8F9FA), onBackground = Color(0xFF1F1F1F),
    surface = Color.White, onSurface = Color(0xFF1F1F1F),
    surfaceVariant = Color(0xFFE9EEF6), onSurfaceVariant = Color(0xFF444746),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF8F9FA),
    surfaceContainer = Color(0xFFF0F4F9), surfaceContainerHigh = Color(0xFFE9EEF6), surfaceContainerHighest = Color(0xFFDDE3EA),
    outline = Color(0xFF747775), outlineVariant = Color(0xFFC4C7C5),
    error = Color(0xFFD93025), onError = Color.White,
)

/** Sized for ~267dp-wide, 2.4:1 screens (same as Shir Player). */
private val Type = Typography(
    headlineSmall = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Normal),
    titleLarge = TextStyle(fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.Normal),
    titleMedium = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    titleSmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodyMedium = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
    bodySmall = TextStyle(fontSize = 11.sp, lineHeight = 15.sp),
    labelLarge = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 10.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium),
)

private val DerechShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Google colours used for things that should look the same in every theme. */
object GColors {
    val Blue = Color(0xFF1A73E8)
    val NavGreen = Color(0xFF0B7A3E)
    val NavGreenDark = Color(0xFF075A2D)
    val Red = Color(0xFFEA4335)
    val Green = Color(0xFF188038)
    val TrafficRed = Color(0xFFD93025)
    val Amber = Color(0xFFE37400)
}

@Composable
fun isDark(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.LIGHT -> false; ThemeMode.DARK -> true; ThemeMode.SYSTEM -> isSystemInDarkTheme()
}

@Composable
fun DerechTheme(mode: ThemeMode, dynamic: Boolean, content: @Composable () -> Unit) {
    val dark = isDark(mode)
    val ctx = LocalContext.current
    val scheme = when {
        dynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> DarkScheme
        else -> LightScheme
    }
    MaterialTheme(colorScheme = scheme.readable(), typography = Type, shapes = DerechShapes, content = content)
}

/** Contrast guard from Shir Player: hard-to-read text colours are pushed to black or white. */
private fun Color.on(bg: Color, min: Double = 4.5): Color {
    val opaqueBg = if (bg.alpha < 1f) Color(ColorUtils.compositeColors(bg.toArgb(), Color.Black.toArgb())) else bg
    return if (ColorUtils.calculateContrast(toArgb(), opaqueBg.toArgb()) >= min) this
    else if (ColorUtils.calculateContrast(Color.White.toArgb(), opaqueBg.toArgb()) >= ColorUtils.calculateContrast(Color.Black.toArgb(), opaqueBg.toArgb())) Color.White else Color.Black
}

private fun ColorScheme.readable(): ColorScheme = copy(
    onPrimary = onPrimary.on(primary),
    onPrimaryContainer = onPrimaryContainer.on(primaryContainer),
    onSecondaryContainer = onSecondaryContainer.on(secondaryContainer),
    onSurface = onSurface.on(surface), onBackground = onBackground.on(background),
)
