package com.x6837.turbodm.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val BgObsidian = Color(0xFF090C10)
val BgSurface = Color(0xFF11161D)
val BgElevated = Color(0xFF18202A)
val BgNavBar = Color(0xFF0D1117)
val BorderSubtle = Color(0xFF212C38)

val TurboOrange = Color(0xFFF97316)
val TurboAmber = Color(0xFFFBBF24)
val TurboSoft = Color(0xFF2A190C)

val EmeraldAccent = Color(0xFF10B981)
val EmeraldBright = Color(0xFF34D399)
val EmeraldSoft = Color(0xFF0C2A22)

val CyanAccent = Color(0xFF38BDF8)
val RedDanger = Color(0xFFEF4444)

val TextPrimary = Color(0xFFF1F5F9)
val TextSecondary = Color(0xFF94A3B8)
val TextMuted = Color(0xFF64748B)

private val Scheme = darkColorScheme(
    primary = TurboOrange,
    onPrimary = Color(0xFF260D00),
    primaryContainer = TurboSoft,
    onPrimaryContainer = TurboAmber,
    secondary = EmeraldAccent,
    onSecondary = Color(0xFF031F16),
    secondaryContainer = EmeraldSoft,
    onSecondaryContainer = EmeraldBright,
    error = RedDanger,
    background = BgObsidian,
    onBackground = TextPrimary,
    surface = BgSurface,
    onSurface = TextPrimary,
    surfaceVariant = BgElevated,
    onSurfaceVariant = TextSecondary,
    outline = BorderSubtle
)

private val AppType = Typography(
    titleMedium = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary),
    bodyMedium = TextStyle(fontSize = 13.5.sp, lineHeight = 20.sp, color = TextPrimary),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp, color = TextSecondary)
)

@Composable
fun TurboDmTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = AppType, content = content)
}
