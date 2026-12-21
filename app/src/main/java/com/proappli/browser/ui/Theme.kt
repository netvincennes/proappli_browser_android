package com.proappli.browser.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

@Composable
fun BrowserTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val colors = if (dark) {
        darkColorScheme(
            primary = Color(0xFF93C5FD),
            onPrimary = Color(0xFF0B2545),
            secondaryContainer = Color(0xFF1E3A5F),
            onSecondaryContainer = Color(0xFFDBEAFE),
            surface = Color(0xFF111827),
            surfaceVariant = Color(0xFF1F2937),
            background = Color(0xFF0B1220),
            onSurface = Color(0xFFE5E7EB),
            onSurfaceVariant = Color(0xFF9CA3AF),
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF1D4ED8),
            onPrimary = Color.White,
            secondaryContainer = Color(0xFFDBEAFE),
            onSecondaryContainer = Color(0xFF0B2545),
            surface = Color.White,
            surfaceVariant = Color(0xFFEEF2F7),
            background = Color(0xFFF8FAFC),
            onSurface = Color(0xFF0F172A),
            onSurfaceVariant = Color(0xFF475569),
        )
    }
    MaterialTheme(colorScheme = colors, content = content)
}
