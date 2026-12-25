package com.snaptext.ui.theme

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/*
 * The look of the app, in one place:
 * - Neutral colours plus one accent (teal), and the accent only fills the shutter and the one main
 *   button of a screen. Success and errors are told with words and icons, not with colours.
 * - Four text sizes (20/16/14/12) and two weights (normal, bold).
 * - Spacing in multiples of four, corners of 12, thin borders instead of shadows.
 * - Movement of 150-200 ms, without bounce.
 * New screens should use these values and the components in Components.kt.
 */

private val Ink = Color(0xFF1A1A1A)
private val InkSoft = Color(0xFF6B6B6B)
private val Paper = Color(0xFFFFFFFF)
private val PaperSoft = Color(0xFFF5F5F4)
private val Line = Color(0xFFD9D9D6)
private val LineSoft = Color(0xFFE7E7E5)
private val Teal = Color(0xFF0E7C6B)

private val NightInk = Color(0xFFEDEDED)
private val NightInkSoft = Color(0xFFA6A6A6)
private val Night = Color(0xFF121212)
private val NightCard = Color(0xFF1E1E1E)
private val NightRaised = Color(0xFF2A2A2A)
private val NightLine = Color(0xFF3D3D3D)
private val NightLineSoft = Color(0xFF2E2E2E)
private val TealBright = Color(0xFF128573) // a little brighter, still 4.5:1 under white text

// Every role is set, so no default Material purple or red shows up anywhere.
private val LightColors = lightColorScheme(
    primary = Teal, onPrimary = Paper, primaryContainer = LineSoft, onPrimaryContainer = Ink, inversePrimary = TealBright,
    secondary = Ink, onSecondary = Paper, secondaryContainer = LineSoft, onSecondaryContainer = Ink,
    tertiary = Ink, onTertiary = Paper, tertiaryContainer = LineSoft, onTertiaryContainer = Ink,
    background = PaperSoft, onBackground = Ink,
    surface = Paper, onSurface = Ink, surfaceVariant = PaperSoft, onSurfaceVariant = InkSoft, surfaceTint = Paper,
    inverseSurface = Ink, inverseOnSurface = Paper,
    error = Ink, onError = Paper, errorContainer = LineSoft, onErrorContainer = Ink,
    outline = Line, outlineVariant = LineSoft,
    surfaceBright = Paper, surfaceDim = PaperSoft, surfaceContainerLowest = Paper, surfaceContainerLow = Paper,
    surfaceContainer = Paper, surfaceContainerHigh = Paper, surfaceContainerHighest = LineSoft,
)

private val DarkColors = darkColorScheme(
    primary = TealBright, onPrimary = Paper, primaryContainer = NightRaised, onPrimaryContainer = NightInk, inversePrimary = Teal,
    secondary = NightInk, onSecondary = Night, secondaryContainer = NightRaised, onSecondaryContainer = NightInk,
    tertiary = NightInk, onTertiary = Night, tertiaryContainer = NightRaised, onTertiaryContainer = NightInk,
    background = Night, onBackground = NightInk,
    surface = NightCard, onSurface = NightInk, surfaceVariant = NightRaised, onSurfaceVariant = NightInkSoft, surfaceTint = NightCard,
    inverseSurface = NightInk, inverseOnSurface = Night,
    error = NightInk, onError = Night, errorContainer = NightRaised, onErrorContainer = NightInk,
    outline = NightLine, outlineVariant = NightLineSoft,
    surfaceBright = NightRaised, surfaceDim = Night, surfaceContainerLowest = Night, surfaceContainerLow = NightCard,
    surfaceContainer = NightCard, surfaceContainerHigh = NightCard, surfaceContainerHighest = NightRaised,
)

private fun style(size: Int, lineHeight: Float, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = FontFamily.Default, fontWeight = weight, fontSize = size.sp, lineHeight = lineHeight.em, letterSpacing = 0.sp)

private val Title = style(20, 1.4f, FontWeight.Bold)
private val Body = style(16, 1.5f)
private val Support = style(14, 1.45f)
/** Explanations: as large as [Support], since smaller ones are hard to read; the soft ink sets them apart. */
private val Small = Support

private val AppTypography = Typography(
    displayLarge = Title, displayMedium = Title, displaySmall = Title,
    headlineLarge = Title, headlineMedium = Title, headlineSmall = Title,
    titleLarge = Title, titleMedium = Body.copy(fontWeight = FontWeight.Bold), titleSmall = Support.copy(fontWeight = FontWeight.Bold),
    bodyLarge = Body, bodyMedium = Support, bodySmall = Small,
    labelLarge = Support, labelMedium = Small, labelSmall = Small,
)

/** The text read from a photo: body size with generous line spacing. */
val ReadingText = style(16, 1.6f)

/** The one corner shape of the app. */
val AppShape = RoundedCornerShape(12.dp)
private val AppShapes = Shapes(AppShape, AppShape, AppShape, AppShape, AppShape)

/** Distances used on every screen. */
object Space {
    val edge = 20.dp
    val card = 16.dp
    val item = 12.dp
    val small = 8.dp
}

/** Things drawn over the live camera look the same in light and dark mode. */
object OnCamera {
    val shade = Color(0x99000000)
    val ink = Color.White
    val inkSoft = Color(0xCCFFFFFF)
}

/** Short and calm, for screen changes and presses. */
fun <T> appTween(): TweenSpec<T> = tween(durationMillis = 180, easing = FastOutSlowInEasing)

@Composable
fun SnapTextTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}
