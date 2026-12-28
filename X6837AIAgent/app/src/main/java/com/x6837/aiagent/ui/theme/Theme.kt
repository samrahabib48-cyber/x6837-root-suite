package com.x6837.aiagent.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val BgObsidian = Color(0xFF070B10)
val BgSurface = Color(0xFF0F161F)
val BgElevated = Color(0xFF15202B)
val BgCodeBlock = Color(0xFF0A1017)
val BgNavBar = Color(0xFF0B1118)
val BorderSubtle = Color(0xFF1E2D3D)
val BorderStrong = Color(0xFF2B4157)

val CyanPrimary = Color(0xFF38BDF8)
val CyanBright = Color(0xFF7DD3FC)
val CyanSoft = Color(0xFF0C2636)

val EmeraldAccent = Color(0xFF10B981)
val EmeraldBright = Color(0xFF34D399)
val EmeraldSoft = Color(0xFF0A2920)

val VioletPrimary = Color(0xFFA78BFA)
val VioletSoft = Color(0xFF1E1738)

val AmberWarn = Color(0xFFF59E0B)
val AmberSoft = Color(0xFF2C1E08)

val RedDanger = Color(0xFFF87171)
val RedStrong = Color(0xFFEF4444)
val RedSoft = Color(0xFF2E1216)

val DiffAddBg = Color(0xFF0C2B1E)
val DiffAddText = Color(0xFF6EE7B7)
val DiffDelBg = Color(0xFF331419)
val DiffDelText = Color(0xFFFCA5A5)

val TextPrimary = Color(0xFFF1F5F9)
val TextSecondary = Color(0xFF94A3B8)
val TextMuted = Color(0xFF64748B)

private val Scheme = darkColorScheme(
    primary = CyanPrimary,
    onPrimary = Color(0xFF042231),
    primaryContainer = CyanSoft,
    onPrimaryContainer = CyanBright,
    secondary = EmeraldAccent,
    onSecondary = Color(0xFF031F16),
    secondaryContainer = EmeraldSoft,
    onSecondaryContainer = EmeraldBright,
    tertiary = VioletPrimary,
    onTertiary = Color(0xFF1B0F3A),
    tertiaryContainer = VioletSoft,
    onTertiaryContainer = VioletPrimary,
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
    titleLarge = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextPrimary),
    titleMedium = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary),
    titleSmall = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary),
    bodyMedium = TextStyle(fontSize = 13.5.sp, lineHeight = 21.sp, color = TextPrimary),
    bodySmall = TextStyle(fontSize = 11.5.sp, lineHeight = 16.sp, color = TextSecondary)
)

@Composable
fun AgentTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = AppType, content = content)
}
