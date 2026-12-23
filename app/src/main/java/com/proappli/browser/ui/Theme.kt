package com.proappli.browser.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.proappli.browser.data.DesktopTheme
import com.proappli.browser.data.ThemeCatalog

/**
 * Thème de l'application : "auto" suit le clair/sombre du système, sinon applique un thème
 * du bureau (fichiers .theme.json de data/themes, même identifiant dans settings.json → theme_id).
 */
@Composable
fun BrowserTheme(themeId: String, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val desktop: DesktopTheme? = if (themeId == "auto") null else {
        ThemeCatalog.find(context, themeId) ?: ThemeCatalog.find(context, "nordic-frost")
    }

    val colors: ColorScheme
    val darkScheme: Boolean
    if (desktop != null) {
        val bg = hexColor(desktop.bg)
        val surface = hexColor(desktop.surface)
        val surface2 = hexColor(desktop.surface2)
        val text = hexColor(desktop.text)
        val muted = hexColor(desktop.muted)
        val accent = hexColor(desktop.accent)
        val accentText = hexColor(desktop.accentText)
        val border = hexColor(desktop.border)
        val danger = hexColor(desktop.danger)
        darkScheme = bg.luminance() < 0.5f
        val base = if (darkScheme) darkColorScheme() else lightColorScheme()
        colors = base.copy(
            primary = accent,
            onPrimary = accentText,
            primaryContainer = surface2,
            onPrimaryContainer = text,
            secondary = accent,
            onSecondary = accentText,
            secondaryContainer = surface2,
            onSecondaryContainer = text,
            tertiary = accent,
            onTertiary = accentText,
            background = bg,
            onBackground = text,
            surface = surface,
            onSurface = text,
            surfaceVariant = surface2,
            onSurfaceVariant = muted,
            surfaceContainerLowest = bg,
            surfaceContainerLow = surface,
            surfaceContainer = surface,
            surfaceContainerHigh = surface2,
            surfaceContainerHighest = surface2,
            outline = border,
            outlineVariant = border,
            error = danger,
            onError = Color.White,
        )
    } else {
        darkScheme = systemDark
        colors = if (systemDark) {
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
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkScheme
            controller.isAppearanceLightNavigationBars = !darkScheme
            @Suppress("DEPRECATION")
            window.statusBarColor = colors.background.toArgb()
            @Suppress("DEPRECATION")
            window.navigationBarColor = colors.surface.toArgb()
        }
    }

    MaterialTheme(colorScheme = colors, content = content)
}

private fun hexColor(value: String): Color {
    return try {
        Color(android.graphics.Color.parseColor(value.trim()))
    } catch (_: Exception) {
        Color(0xFF1D4ED8)
    }
}
