package com.x6837.aiagent.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val BgObsidian = Color(0xFF090D12)
val BgSurface = Color(0xFF111820)
val BgElevated = Color(0xFF17212C)
val BgNavBar = Color(0xFF0D131A)
val BorderSubtle = Color(0xFF1E2B38)

val CyanPrimary = Color(0xFF38BDF8)
val CyanSoft = Color(0xFF0D2736)
val EmeraldAccent = Color(0xFF10B981)
val EmeraldBright = Color(0xFF34D399)
val EmeraldSoft = Color(0xFF0C2A22)

val AmberWarn = Color(0xFFF59E0B)
val RedDanger = Color(0xFFEF4444)

val TextPrimary = Color(0xFFF1F5F9)
val TextSecondary = Color(0xFF94A3B8)
val TextMuted = Color(0xFF64748B)

private val Scheme = darkColorScheme(
    primary = CyanPrimary,
    onPrimary = Color(0xFF042231),
    primaryContainer = CyanSoft,
    onPrimaryContainer = CyanPrimary,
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
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp, color = TextPrimary),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp, color = TextSecondary)
)

@Composable
fun AgentTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = AppType, content = content)
}
