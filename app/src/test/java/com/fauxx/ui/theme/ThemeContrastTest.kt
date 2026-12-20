package com.fauxx.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** The Crowd Favorites theme keeps every text pairing at WCAG AA (4.5:1) in both modes. */
class ThemeContrastTest {

    private fun channel(c: Float): Double =
        if (c <= 0.03928f) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

    private fun luminance(c: Color): Double =
        0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)

    private fun ratio(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    private fun pairs(s: ColorScheme): List<Triple<String, Color, Color>> {
        val list = mutableListOf(
            Triple("onBackground/background", s.onBackground, s.background),
            Triple("onSurface/surface", s.onSurface, s.surface),
            Triple("onSurfaceVariant/surfaceVariant", s.onSurfaceVariant, s.surfaceVariant),
            Triple("onPrimary/primary", s.onPrimary, s.primary),
            Triple("onSecondary/secondary", s.onSecondary, s.secondary),
            Triple("onTertiary/tertiary", s.onTertiary, s.tertiary),
            Triple("onError/error", s.onError, s.error),
            Triple("onPrimaryContainer/primaryContainer", s.onPrimaryContainer, s.primaryContainer),
            Triple("onSecondaryContainer/secondaryContainer", s.onSecondaryContainer, s.secondaryContainer),
            Triple("onTertiaryContainer/tertiaryContainer", s.onTertiaryContainer, s.tertiaryContainer),
            Triple("onErrorContainer/errorContainer", s.onErrorContainer, s.errorContainer),
            Triple("inverseOnSurface/inverseSurface", s.inverseOnSurface, s.inverseSurface)
        )
        val text = mapOf(
            "primary" to s.primary, "secondary" to s.secondary, "tertiary" to s.tertiary,
            "error" to s.error, "onSurfaceVariant" to s.onSurfaceVariant
        )
        val grounds = mapOf(
            "background" to s.background, "surface" to s.surface, "surfaceVariant" to s.surfaceVariant
        )
        for ((t, tc) in text) for ((g, gc) in grounds) list += Triple("$t/$g", tc, gc)
        return list
    }

    private fun assertReadable(name: String, s: ColorScheme) {
        val low = pairs(s).map { (n, a, b) -> n to ratio(a, b) }.filter { it.second < 4.5 }
        assertTrue("$name has text below 4.5:1: $low", low.isEmpty())
    }

    @Test
    fun darkSchemeIsReadable() = assertReadable("dark", IatwaDarkColors)

    @Test
    fun lightSchemeIsReadable() = assertReadable("light", IatwaLightColors)

    @Test
    fun darkSchemeUsesThePalette() {
        assertEquals(CrowdFavorites.AbyssalTeal, IatwaDarkColors.background)
        assertEquals(CrowdFavorites.Ivory, IatwaDarkColors.onBackground)
        assertEquals(CrowdFavorites.DeepTeal, IatwaDarkColors.primaryContainer)
        assertEquals(CrowdFavorites.Ultramarine, IatwaDarkColors.secondaryContainer)
        assertEquals(CrowdFavorites.Gold, IatwaDarkColors.tertiary)
        assertEquals(CrowdFavorites.Crimson, IatwaDarkColors.tertiaryContainer)
    }

    @Test
    fun lightSchemeUsesThePalette() {
        assertEquals(CrowdFavorites.Ivory, IatwaLightColors.background)
        assertEquals(CrowdFavorites.AbyssalTeal, IatwaLightColors.onBackground)
        assertEquals(CrowdFavorites.DeepTeal, IatwaLightColors.primary)
        assertEquals(CrowdFavorites.Ultramarine, IatwaLightColors.secondary)
        assertEquals(CrowdFavorites.Gold, IatwaLightColors.tertiaryContainer)
    }
}
