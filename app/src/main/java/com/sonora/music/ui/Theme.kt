package com.sonora.music.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat
import com.sonora.music.data.Settings

val AccentChoices = listOf(0xFFFFFFFFL, 0xFF000000L)   // White / Black

val LocalAnimations = compositionLocalOf { true }
val LocalShowArt = compositionLocalOf { true }
val LocalDark = compositionLocalOf { true }
/** Fill colour of selected chips / nav pill / switches (white or black) and the colour of text on top of it. */
val LocalAccent = compositionLocalOf { Color.White }
val LocalOnAccent = compositionLocalOf { Color.Black }

@Composable
fun DMusicTheme(settings: Settings, content: @Composable () -> Unit) {
    val dark = when (settings.theme) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    val accentFill = if (Color(settings.accent).luminance() > 0.5f) Color.White else Color.Black
    val onAccent = if (accentFill == Color.White) Color.Black else Color.White
    // foreground "ink" always contrasts with the theme, so text/sliders/icons are never invisible
    val accent = if (dark) Color.White else Color(0xFF14142A)
    val onInk = if (dark) Color(0xFF07070C) else Color.White
    val scheme = if (dark) darkColorScheme(
        primary = accent, onPrimary = onInk,
        primaryContainer = accent.copy(alpha = 0.20f), onPrimaryContainer = Color.White,
        secondaryContainer = accent.copy(alpha = 0.22f), onSecondaryContainer = Color.White,
        background = Color(0xFF07070C), onBackground = Color(0xFFF4F4FA),
        surface = Color(0xFF111118), onSurface = Color(0xFFF4F4FA),
        surfaceVariant = Color(0xFF1B1B26), onSurfaceVariant = Color(0xFFB3B3C6),
        outline = Color(0x55FFFFFF),
        surfaceContainerLow = Color(0xF2101019), surfaceContainer = Color(0xF2141420),
        surfaceContainerHigh = Color(0xF2191926), surfaceContainerHighest = Color(0xF21F1F2D)
    ) else lightColorScheme(
        primary = accent, onPrimary = onInk,
        primaryContainer = accent.copy(alpha = 0.14f), onPrimaryContainer = Color(0xFF14142A),
        secondaryContainer = accent.copy(alpha = 0.20f), onSecondaryContainer = Color(0xFF14142A),
        background = Color(0xFFEDEFFA), onBackground = Color(0xFF14142A),
        surface = Color(0xFFFFFFFF), onSurface = Color(0xFF14142A),
        surfaceVariant = Color(0xFFE4E6F4), onSurfaceVariant = Color(0xFF55566E),
        outline = Color(0x66000000),
        surfaceContainerLow = Color(0xF5FFFFFF), surfaceContainer = Color(0xF5FFFFFF),
        surfaceContainerHigh = Color(0xF5FFFFFF), surfaceContainerHighest = Color(0xF5F4F5FF)
    )

    val view = LocalView.current
    SideEffect {
        (view.context as? Activity)?.window?.let {
            WindowCompat.getInsetsController(it, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }

    val d = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(d.density, d.fontScale * settings.fontScale),
        LocalAnimations provides settings.animations,
        LocalShowArt provides settings.showArt,
        LocalDark provides dark,
        LocalAccent provides accentFill,
        LocalOnAccent provides onAccent
    ) {
        MaterialTheme(colorScheme = scheme, typography = Typography(), content = content)
    }
}
