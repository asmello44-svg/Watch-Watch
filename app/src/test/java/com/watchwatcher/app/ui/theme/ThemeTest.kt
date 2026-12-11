package com.watchwatcher.app.ui.theme

import androidx.compose.ui.graphics.luminance
import com.watchwatcher.app.data.settings.AppPalette
import com.watchwatcher.app.data.settings.ColorStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeTest {

    private fun contrast(a: androidx.compose.ui.graphics.Color, b: androidx.compose.ui.graphics.Color): Double {
        val (hi, lo) = listOf(a.luminance() + 0.05, b.luminance() + 0.05).sortedDescending()
        return (hi / lo).toDouble()
    }

    @Test
    fun `every palette and style gives a distinct, readable color scheme in light and dark`() {
        val palettes = AppPalette.entries.filter { it != AppPalette.WALLPAPER }
        for (dark in listOf(false, true)) for (style in ColorStyle.entries) {
            val primaries = palettes.map { schemeFor(it.seed, style, dark).primary }
            assertEquals("$style dark=$dark palettes look alike", primaries.size, primaries.toSet().size)
            palettes.forEach { p ->
                val s = schemeFor(p.seed, style, dark)
                assertTrue("$p $style dark=$dark text", contrast(s.onSurface, s.surface) >= 4.5)
                assertTrue("$p $style dark=$dark buttons", contrast(s.onPrimary, s.primary) >= 4.5)
                assertTrue("$p $style dark=$dark headers", contrast(s.onPrimaryContainer, s.primaryContainer) >= 4.5)
                assertEquals("$p dark=$dark", dark, s.surface.luminance() < 0.5f)
            }
        }
    }

    @Test
    fun `accent text stays readable on containers in dark mode`() {
        AppPalette.entries.filter { it != AppPalette.WALLPAPER }.forEach { p ->
            ColorStyle.entries.forEach { style ->
                val s = schemeFor(p.seed, style, dark = true)
                for ((name, container) in listOf("primary" to s.primaryContainer, "secondary" to s.secondaryContainer, "tertiary" to s.tertiaryContainer)) {
                    assertTrue("$p $style $name container is dark", container.luminance() < 0.5f)
                }
                assertTrue("$p $style chips", contrast(s.onSecondaryContainer, s.secondaryContainer) >= 4.5)
                for ((name, container) in listOf("primary" to s.primaryContainer, "tertiary" to s.tertiaryContainer)) {
                    assertTrue("$p $style captions on $name cards", contrast(s.onSurfaceVariant, container) >= 3.0)
                }
                assertTrue("$p $style accent on primary container", contrast(s.primary, s.primaryContainer) >= 3.0)
                assertTrue("$p $style accent on tertiary container", contrast(s.tertiary, s.tertiaryContainer) >= 3.0)
            }
        }
    }

    @Test
    fun `styles change how colorful a palette is`() {
        val seed = AppPalette.BURGUNDY.seed
        val calm = schemeFor(seed, ColorStyle.CALM, dark = false)
        val vibrant = schemeFor(seed, ColorStyle.VIBRANT, dark = false)
        val expressive = schemeFor(seed, ColorStyle.EXPRESSIVE, dark = false)
        assertNotEquals(calm.primaryContainer, vibrant.primaryContainer)
        assertNotEquals(vibrant.tertiary, expressive.tertiary)
    }
}
