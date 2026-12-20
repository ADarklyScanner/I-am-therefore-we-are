package com.fauxx.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** User-selectable theme preference. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/**
 * The Crowd Favorites palette. Deep Teal, Ultramarine and Crimson are too dark to read as
 * text on Abyssal Teal, so the dark scheme fills buttons and cards with them (Ivory on top)
 * and uses lighter tints of the same hues where a color has to be read on the background.
 */
internal object CrowdFavorites {
    val AbyssalTeal = Color(0xFF0A3B3F)
    val DeepTeal = Color(0xFF0B6E6E)
    val Ultramarine = Color(0xFF3548C8)
    val Crimson = Color(0xFFDC143C)
    val Gold = Color(0xFFFFD700)
    val Ivory = Color(0xFFFFFFF0)

    // Tints and shades of the same hues, for text and outlines.
    val TealLight = Color(0xFF5FD3CF)
    val UltramarineLight = Color(0xFFBCC4F8)
    val CrimsonLight = Color(0xFFFFAAB7)
    val CrimsonDark = Color(0xFFB00E2E)
    val TealSurface = Color(0xFF0F474B)
    val TealSurfaceVariant = Color(0xFF16575C)
    val IvoryMuted = Color(0xFFCFE5E0)
    val TealOutline = Color(0xFF6E9A98)
    val TealOutlineVariant = Color(0xFF285F63)
    val TealTint = Color(0xFFBDE7E3)
    val UltramarineTint = Color(0xFFDADFFA)
    val UltramarineInk = Color(0xFF1A2670)
    val CrimsonTint = Color(0xFFFFD9DE)
    val CrimsonInk = Color(0xFF5C0618)
    val IvorySurfaceVariant = Color(0xFFE4EEE9)
    val TealInkMuted = Color(0xFF2E5A5C)
    val IvoryOutline = Color(0xFF6E8E8C)
    val IvoryOutlineVariant = Color(0xFFC9D8D3)
}

internal val IatwaDarkColors: ColorScheme = with(CrowdFavorites) {
    darkColorScheme(
        primary = TealLight,
        onPrimary = AbyssalTeal,
        primaryContainer = DeepTeal,
        onPrimaryContainer = Ivory,
        secondary = UltramarineLight,
        onSecondary = AbyssalTeal,
        secondaryContainer = Ultramarine,
        onSecondaryContainer = Ivory,
        tertiary = Gold,
        onTertiary = AbyssalTeal,
        tertiaryContainer = Crimson,
        onTertiaryContainer = Ivory,
        background = AbyssalTeal,
        onBackground = Ivory,
        surface = TealSurface,
        onSurface = Ivory,
        surfaceVariant = TealSurfaceVariant,
        onSurfaceVariant = IvoryMuted,
        surfaceContainerLowest = AbyssalTeal,
        surfaceContainerLow = TealSurface,
        surfaceContainer = TealSurface,
        surfaceContainerHigh = TealSurfaceVariant,
        surfaceContainerHighest = TealSurfaceVariant,
        inverseSurface = Ivory,
        inverseOnSurface = AbyssalTeal,
        inversePrimary = DeepTeal,
        error = CrimsonLight,
        onError = AbyssalTeal,
        errorContainer = Crimson,
        onErrorContainer = Ivory,
        outline = TealOutline,
        outlineVariant = TealOutlineVariant,
        scrim = Color.Black
    )
}

internal val IatwaLightColors: ColorScheme = with(CrowdFavorites) {
    lightColorScheme(
        primary = DeepTeal,
        onPrimary = Ivory,
        primaryContainer = TealTint,
        onPrimaryContainer = AbyssalTeal,
        secondary = Ultramarine,
        onSecondary = Ivory,
        secondaryContainer = UltramarineTint,
        onSecondaryContainer = UltramarineInk,
        tertiary = CrimsonDark,
        onTertiary = Ivory,
        tertiaryContainer = Gold,
        onTertiaryContainer = AbyssalTeal,
        background = Ivory,
        onBackground = AbyssalTeal,
        surface = Ivory,
        onSurface = AbyssalTeal,
        surfaceVariant = IvorySurfaceVariant,
        onSurfaceVariant = TealInkMuted,
        surfaceContainerLowest = Ivory,
        surfaceContainerLow = Ivory,
        surfaceContainer = IvorySurfaceVariant,
        surfaceContainerHigh = IvorySurfaceVariant,
        surfaceContainerHighest = IvorySurfaceVariant,
        inverseSurface = AbyssalTeal,
        inverseOnSurface = Ivory,
        inversePrimary = TealLight,
        error = CrimsonDark,
        onError = Ivory,
        errorContainer = CrimsonTint,
        onErrorContainer = CrimsonInk,
        outline = IvoryOutline,
        outlineVariant = IvoryOutlineVariant,
        scrim = Color.Black
    )
}

@Composable
fun FauxxTheme(
    mode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val useDark = when (mode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (useDark) IatwaDarkColors else IatwaLightColors,
        content = content
    )
}
