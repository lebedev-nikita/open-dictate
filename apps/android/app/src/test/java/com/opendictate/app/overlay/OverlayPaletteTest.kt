package com.opendictate.app.overlay

import android.content.res.Configuration
import com.opendictate.app.model.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayPaletteTest {
    private fun configuration(night: Boolean) = Configuration().apply {
        uiMode = (if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO) or
            Configuration.UI_MODE_TYPE_NORMAL
    }

    @Test fun systemThemeFollowsNightMode() {
        assertEquals(OverlayPalette.DARK, OverlayPalette.of(AppTheme.SYSTEM, configuration(night = true)))
        assertEquals(OverlayPalette.LIGHT, OverlayPalette.of(AppTheme.SYSTEM, configuration(night = false)))
    }

    @Test fun glassFollowsTheSameThemeAndIsTranslucentOnlyOverABlur() {
        for (dark in listOf(false, true)) {
            val opaque = OverlayPalette.of(dark)
            val glass = OverlayPalette.of(dark, glass = true, blurred = true)
            assertTrue(glass.translucent)
            assertEquals(opaque.ink, glass.ink)
            assertEquals(glass, OverlayPalette.of(if (dark) AppTheme.DARK else AppTheme.LIGHT, configuration(night = !dark), glass = true, blurred = true))

            // Battery saver turns the blur off: the glass keeps the theme's opaque colors.
            val unblurred = OverlayPalette.of(dark, glass = true, blurred = false)
            assertEquals(opaque, unblurred)
            assertEquals(opaque, glass.withoutBlur())
            assertFalse(opaque.translucent)
            assertEquals(opaque, opaque.withoutBlur())
        }
    }

    /** At the transparency it is designed with, clear glass keeps 3:1 at worst, the least that glyphs and bold text need. */
    @Test fun glassTextStaysReadableOverAnyApp() {
        for (dark in listOf(false, true)) {
            val glass = OverlayPalette.of(dark, glass = true, blurred = true)
            for (backdrop in listOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFF808080.toInt(), 0xFF1565C0.toInt(), 0xFFFFEB3B.toInt())) {
                val contrast = glass.inkContrast(backdrop)
                assertTrue("dark=$dark over ${Integer.toHexString(backdrop)}: $contrast", contrast >= 3f)
            }
        }
    }

    @Test fun glassTurnsIntoTheOtherThemesGlassToCancelAndOpaqueSurfacesIntoAnOpaqueColor() {
        for (dark in listOf(false, true)) {
            val glass = OverlayPalette.of(dark, glass = true, blurred = true)
            assertEquals(OverlayPalette.of(!dark, glass = true, blurred = true).surface, glass.cancelSurface)
            assertEquals(0xFF, OverlayPalette.of(dark).cancelSurface ushr 24)
        }
    }

    @Test fun theUserThickensOrClearsTheGlassAroundTheTintItWasDesignedWith() {
        for (dark in listOf(false, true)) {
            val alphas = (0..100 step 5).map { OverlayPalette.glassAlpha(dark, it) }
            assertEquals("every step clears the glass a little", alphas.sortedDescending(), alphas)
            assertEquals(alphas.distinct(), alphas)
            assertEquals(0.92f, alphas.first(), 0.001f)
            // The default is the tint of the palette asked for without a transparency.
            val designed = OverlayPalette.of(dark, glass = true, blurred = true)
            assertEquals(designed, OverlayPalette.of(dark, glass = true, blurred = true, transparency = OverlayPalette.DEFAULT_GLASS_TRANSPARENCY))
            assertEquals(OverlayPalette.glassAlpha(dark, 50), (designed.surface ushr 24) / 255f, 0.005f)
            // Any glass is translucent and without a blur turns into the theme's opaque palette.
            for (transparency in listOf(0, 100)) {
                val glass = OverlayPalette.of(dark, glass = true, blurred = true, transparency = transparency)
                assertTrue(glass.translucent)
                assertEquals(OverlayPalette.of(dark), glass.withoutBlur())
                assertEquals(OverlayPalette.of(!dark, glass = true, blurred = true, transparency = transparency).surface, glass.cancelSurface)
            }
        }
        assertEquals(OverlayPalette.glassAlpha(false, 0), OverlayPalette.glassAlpha(false, -20), 0f)
        assertEquals(OverlayPalette.glassAlpha(true, 100), OverlayPalette.glassAlpha(true, 250), 0f)
    }

    @Test fun blendMovesEveryChannelIncludingAlpha() {
        assertEquals(0x00000000, OverlayPalette.blend(0x00000000, 0xFFFFFFFF.toInt(), 0f))
        assertEquals(0xFFFFFFFF.toInt(), OverlayPalette.blend(0x00000000, 0xFFFFFFFF.toInt(), 1f))
        assertEquals(0x80808080.toInt(), OverlayPalette.blend(0x00000000, 0xFFFFFFFF.toInt(), 0.5f))
    }

    @Test fun chosenThemeOverridesNightMode() {
        assertEquals(OverlayPalette.LIGHT, OverlayPalette.of(AppTheme.LIGHT, configuration(night = true)))
        assertEquals(OverlayPalette.DARK, OverlayPalette.of(AppTheme.DARK, configuration(night = false)))
    }
}
