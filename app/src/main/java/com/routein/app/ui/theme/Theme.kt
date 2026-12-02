package com.routein.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private fun colorScheme(dark: Boolean, c: RouteInPalette): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = c.accentPrimary,
        onPrimary = c.onAccentPrimary,
        primaryContainer = c.accentPrimarySoft,
        onPrimaryContainer = c.accentPrimaryText,
        inversePrimary = c.accentPrimaryText,
        secondary = c.accentSuccess,
        onSecondary = c.bgBar,
        tertiary = c.accentWarning,
        background = c.bgCanvas,
        onBackground = c.textPrimary,
        surface = c.surfaceCard,
        onSurface = c.textPrimary,
        surfaceVariant = c.surfaceSheet,
        onSurfaceVariant = c.textSecondary,
        surfaceContainer = c.surfaceSheet,
        surfaceContainerHigh = c.surfaceCard,
        surfaceContainerHighest = c.surfaceChip,
        inverseSurface = c.surfaceChip,
        inverseOnSurface = c.textPrimary,
        error = c.accentDanger,
        outline = c.borderStrong,
        outlineVariant = c.borderSubtle,
    )
}

/**
 * Tema RouteIn v2 (oranye hangat) dengan mode terang & gelap.
 * Mode diatur lewat [ThemeState.mode] (Settings → Tampilan); "Ikuti sistem" memakai
 * pengaturan gelap/terang HP.
 */
@Composable
fun RouteInTheme(
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    if (ThemeState.systemDark != systemDark) ThemeState.systemDark = systemDark
    val dark = ThemeState.isDark
    val palette = ThemeState.palette

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = palette.bgBar.toArgb()
            window.navigationBarColor = palette.bgBar.toArgb()
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
        }
    }

    MaterialTheme(
        colorScheme = colorScheme(dark, palette),
        typography = Typography,
        content = content
    )
}
