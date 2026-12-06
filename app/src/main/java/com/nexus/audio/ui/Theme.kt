package com.nexus.audio.ui

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Obsidian = Color.Black
val Panel = Color(0xFF151518)
val Raised = Color(0xFF202026)
val Violet = Color(0xFFA78BFA)
val Muted = Color(0xFFA1A1AA)
val Line = Color(0xFF303038)

private val NexusColors = darkColorScheme(
    primary = Violet, onPrimary = Color(0xFF1C1039),
    primaryContainer = Color(0xFF30234C), onPrimaryContainer = Color(0xFFE8DEFF),
    secondary = Color(0xFFC4B5FD), onSecondary = Color(0xFF26194C),
    secondaryContainer = Color(0xFF29243A), onSecondaryContainer = Color(0xFFE8DEFF),
    background = Obsidian, onBackground = Color(0xFFF4F4F5),
    surface = Panel, onSurface = Color(0xFFF4F4F5),
    surfaceVariant = Raised, onSurfaceVariant = Muted,
    outline = Color(0xFF777780), outlineVariant = Line
)
private val NexusTypography = Typography(
    headlineLarge = TextStyle(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp),
    headlineMedium = TextStyle(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium)
)
@Composable fun NexusTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = NexusColors, typography = NexusTypography, content = content)
}
