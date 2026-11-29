package com.project.sentinelsos.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val SentinelDarkColors = darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF082F49),
    secondary = Color(0xFF10B981),
    onSecondary = Color(0xFF022C22),
    error = Color(0xFFEF4444),
    onError = Color(0xFFFFFFFF),
    background = Color(0xFF0B1120),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF131C31),
    onSurface = Color(0xFFE2E8F0),
    surfaceVariant = Color(0xFF1E293B),
    onSurfaceVariant = Color(0xFF94A3B8)
)

@Composable
fun SentinelSOSTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SentinelDarkColors,
        content = content
    )
}
