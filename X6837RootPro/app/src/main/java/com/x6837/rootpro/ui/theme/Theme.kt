package com.x6837.rootpro.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val BgObsidian = Color(0xFF0A0E12)
val BgSurface = Color(0xFF121920)
val BgSurfaceElevated = Color(0xFF18222C)
val BgNavBar = Color(0xFF0E141A)
val BorderSubtle = Color(0xFF1F2B37)

val EmeraldPrimary = Color(0xFF10B981)
val EmeraldSoft = Color(0xFF0D2E25)
val EmeraldBright = Color(0xFF34D399)

val CyanAccent = Color(0xFF38BDF8)
val CyanSoft = Color(0xFF0F2636)

val AmberWarn = Color(0xFFF59E0B)
val AmberSoft = Color(0xFF2E220B)

val RedDanger = Color(0xFFEF4444)
val RedSoft = Color(0xFF2F1215)

val TextPrimary = Color(0xFFF1F5F9)
val TextSecondary = Color(0xFF94A3B8)
val TextMuted = Color(0xFF64748B)

private val DarkColors = darkColorScheme(
    primary = EmeraldPrimary,
    onPrimary = Color(0xFF031F16),
    primaryContainer = EmeraldSoft,
    onPrimaryContainer = EmeraldBright,
    secondary = CyanAccent,
    onSecondary = Color(0xFF042232),
    secondaryContainer = CyanSoft,
    onSecondaryContainer = CyanAccent,
    tertiary = AmberWarn,
    error = RedDanger,
    background = BgObsidian,
    onBackground = TextPrimary,
    surface = BgSurface,
    onSurface = TextPrimary,
    surfaceVariant = BgSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    outline = BorderSubtle
)

private val AppTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 21.sp,
        fontWeight = FontWeight.Bold,
        color = TextPrimary,
        letterSpacing = 0.sp
    ),
    titleMedium = TextStyle(
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
        color = TextPrimary
    ),
    titleSmall = TextStyle(
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = TextSecondary
    ),
    bodyMedium = TextStyle(
        fontSize = 13.5.sp,
        lineHeight = 20.sp,
        color = TextPrimary
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 17.sp,
        color = TextSecondary
    ),
    labelMedium = TextStyle(
        fontSize = 11.5.sp,
        fontWeight = FontWeight.Medium,
        fontFamily = FontFamily.SansSerif
    )
)

@Composable
fun RootProTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColors,
        typography = AppTypography,
        content = content
    )
}
