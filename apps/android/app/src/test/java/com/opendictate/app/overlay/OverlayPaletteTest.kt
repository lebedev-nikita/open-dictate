package com.opendictate.app.overlay

import android.content.res.Configuration
import com.opendictate.app.model.AppTheme
import org.junit.Assert.assertEquals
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

    @Test fun chosenThemeOverridesNightMode() {
        assertEquals(OverlayPalette.LIGHT, OverlayPalette.of(AppTheme.LIGHT, configuration(night = true)))
        assertEquals(OverlayPalette.DARK, OverlayPalette.of(AppTheme.DARK, configuration(night = false)))
    }
}
