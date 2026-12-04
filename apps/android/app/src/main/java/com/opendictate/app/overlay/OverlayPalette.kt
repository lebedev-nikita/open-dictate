package com.opendictate.app.overlay

import android.content.res.Configuration
import com.opendictate.app.model.AppTheme
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * The colors of the windows drawn over other apps: the button above the keyboard, its actions menu
 * and the banner at the top of the screen. They follow the app's theme, so a dark phone gets dark
 * windows. Colors are ARGB.
 *
 * With Liquid Glass on, [surface] is a tint over a blurred picture of the app underneath, in the
 * same theme. Android blurs only from version 12 and not in battery saver; without the blur, glass
 * keeps the theme's opaque colors, so its text stays readable.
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
    /** Liquid Glass: the menu is one sheet under its lines, where [pressedSurface] marks the pressed one. */
    val glass: Boolean = false,
    /**
     * What makes translucent glass look like glass, all transparent on opaque surfaces: the lit edge,
     * brightest at the top left and lit again at the bottom right; the light lying on its upper
     * half; and the glow at its strongest beside the rim, from where it fades inward.
     */
    val rimTop: Int = 0,
    val rimBottom: Int = 0,
    val sheen: Int = 0,
    val edgeGlow: Int = 0,
) {
    /** Shows the blurred app through itself: it lies over a [GlassBackdrop] and casts no elevation shadow. */
    val translucent: Boolean get() = surface ushr 24 != 0xFF

    /** The same glass when Android refuses its blur: opaque, in the theme's colors. */
    fun withoutBlur(): OverlayPalette = when (this) {
        GLASS_LIGHT -> LIGHT.copy(glass = true)
        GLASS_DARK -> DARK.copy(glass = true)
        else -> this
    }

    /** The contrast of [ink] on [surface] over an app of the [backdrop] color, as WCAG counts it. */
    fun inkContrast(backdrop: Int): Float {
        val under = luminance(blend(backdrop or OPAQUE, surface or OPAQUE, (surface ushr 24) / 255f))
        val glyph = luminance(ink)
        return (max(under, glyph) + 0.05f) / (min(under, glyph) + 0.05f)
    }

    companion object {
        /** The first Android that blurs what lies behind a window. */
        const val MIN_GLASS_SDK = 31
        private const val OPAQUE = 0xFF000000.toInt()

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

        /**
         * Translucent glass: a thin tint, so the app's colors come through, and no hairline, which
         * made a coin of the button. The tints still keep text at 4:1 or better over any app (see
         * OverlayPaletteTest). The pressed line and the stop button are veils of ink, since glass is
         * never laid on glass.
         */
        private val GLASS_LIGHT = LIGHT.copy(
            surface = 0x73FFFFFF,
            pressedSurface = 0x1F080808,
            outline = 0,
            stopSurface = 0x14080808,
            glass = true,
            rimTop = 0xE6FFFFFF.toInt(),
            rimBottom = 0x66FFFFFF,
            sheen = 0x2EFFFFFF,
            edgeGlow = 0x47FFFFFF,
        )

        private val GLASS_DARK = DARK.copy(
            surface = 0x8C080808.toInt(),
            pressedSurface = 0x1FFFFFFF,
            outline = 0,
            stopSurface = 0x2EFFFFFF,
            glass = true,
            rimTop = 0x70FFFFFF,
            rimBottom = 0x2EFFFFFF,
            sheen = 0x12FFFFFF,
            edgeGlow = 0x24FFFFFF,
        )

        /** [glass] is the user's choice; [blurred] is whether Android blurs behind windows now. */
        fun of(dark: Boolean, glass: Boolean = false, blurred: Boolean = false): OverlayPalette = when {
            !glass -> if (dark) DARK else LIGHT
            !blurred -> (if (dark) DARK else LIGHT).copy(glass = true)
            else -> if (dark) GLASS_DARK else GLASS_LIGHT
        }

        fun of(theme: AppTheme, configuration: Configuration, glass: Boolean = false, blurred: Boolean = false): OverlayPalette =
            of(theme.isDark(configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES), glass, blurred)

        /** A color between [from] and [to], alpha included. */
        fun blend(from: Int, to: Int, fraction: Float): Int {
            fun channel(shift: Int): Int {
                val start = from ushr shift and 0xFF
                val end = to ushr shift and 0xFF
                return (start + (end - start) * fraction).roundToInt() shl shift
            }
            return channel(24) or channel(16) or channel(8) or channel(0)
        }

        private fun luminance(color: Int): Float {
            fun channel(shift: Int): Float {
                val value = (color ushr shift and 0xFF) / 255f
                return if (value <= 0.03928f) value / 12.92f else ((value + 0.055f) / 1.055f).pow(2.4f)
            }
            return 0.2126f * channel(16) + 0.7152f * channel(8) + 0.0722f * channel(0)
        }
    }
}
