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

    /** Clear glass gives up contrast for the app's colors: 3:1 at worst, the least that glyphs and bold text need. */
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
