package com.opendictate.app.overlay

import android.content.res.Configuration
import com.opendictate.app.model.AppTheme

/**
 * The colors of the windows drawn over other apps: the button above the keyboard, its actions menu
 * and the banner at the top of the screen. They follow the app's theme, so a dark phone gets dark
 * windows. Colors are ARGB.
 */
data class OverlayPalette(
    /** The button, the menu's lines and the banner's card. */
    val surface: Int,
    /** A menu line under the finger. */
    val pressedSurface: Int,
    /** Icons and text on [surface]. */
    val ink: Int,
    /** A hairline around [surface], where a shadow alone does not part it from a dark screen. */
    val outline: Int,
    /** The banner's stop button. */
    val stopSurface: Int,
    /** The banner's badge: an inverted disc with its icon and spinner. */
    val badge: Int,
    val badgeInk: Int,
    /** The button swiped far enough to cancel, and its icon. */
    val cancelSurface: Int,
    val cancelInk: Int,
) {
    companion object {
        val LIGHT = OverlayPalette(
            surface = 0xFFFFFFFF.toInt(),
            pressedSurface = 0xFFE3E3E3.toInt(),
            ink = 0xFF080808.toInt(),
            outline = 0x00000000,
            stopSurface = 0xFFEEEEEE.toInt(),
            badge = 0xFF080808.toInt(),
            badgeInk = 0xFFFFFFFF.toInt(),
            cancelSurface = 0xFF262626.toInt(),
            cancelInk = 0xFFFFFFFF.toInt(),
        )

        /**
         * [LIGHT] inverted: the app's white microphone on black. A hairline parts the black surface
         * from dark apps and keyboards, where a shadow does not show.
         */
        val DARK = OverlayPalette(
            surface = 0xFF080808.toInt(),
            pressedSurface = 0xFF1C1C1C.toInt(),
            ink = 0xFFFFFFFF.toInt(),
            outline = 0x29FFFFFF,
            stopSurface = 0xFF1F1F1F.toInt(),
            badge = 0xFFFFFFFF.toInt(),
            badgeInk = 0xFF080808.toInt(),
            cancelSurface = 0xFFD9D9D9.toInt(),
            cancelInk = 0xFF080808.toInt(),
        )

        fun of(dark: Boolean): OverlayPalette = if (dark) DARK else LIGHT

        fun of(theme: AppTheme, configuration: Configuration): OverlayPalette =
            of(theme.isDark(configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES))
    }
}
