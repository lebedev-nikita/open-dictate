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
    /** A menu line under the finger; on translucent glass, the veil laid over whatever is pressed. */
    val pressedSurface: Int,
    /** Icons and text on [surface]. */
    val ink: Int,
    /** A hairline around [surface], where a shadow alone does not part it from a dark screen. */
    val outline: Int,
    /** The banner's stop button. */
    val stopSurface: Int,
    /** The button swiped far enough to cancel, and its icon. */
    val cancelSurface: Int,
    val cancelInk: Int,
    /**
     * What makes translucent glass look like glass, all transparent on opaque surfaces: the thin line
     * of light on its edge at its brightest, where the edge faces the light at the top left; the
     * light that pools along its lower edge; and the glow just inside the edge, fading inward.
     */
    val rim: Int = 0,
    val sheen: Int = 0,
    val edgeGlow: Int = 0,
) {
    /** Shows the blurred app through itself: it lies over a [GlassBackdrop] and casts no elevation shadow. */
    val translucent: Boolean get() = surface ushr 24 != 0xFF

    /** The same glass when Android refuses its blur: the theme's opaque colors. */
    fun withoutBlur(): OverlayPalette = when {
        !translucent -> this
        ink == DARK.ink -> DARK
        else -> LIGHT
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
        private const val LIGHT_TINT = 0xFFFFFF
        private const val DARK_TINT = 0x46484C
        private const val DENSEST_GLASS = 0.92f

        val LIGHT = OverlayPalette(
            surface = 0xFFFFFFFF.toInt(),
            pressedSurface = 0xFFE3E3E3.toInt(),
            ink = 0xFF080808.toInt(),
            outline = 0x00000000,
            stopSurface = 0xFFEEEEEE.toInt(),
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
            cancelSurface = 0xFFD9D9D9.toInt(),
            cancelInk = 0xFF080808.toInt(),
        )

        /** The middle of the transparency the user can set, where glass has the tint it was designed with. */
        const val DEFAULT_GLASS_TRANSPARENCY = 50

        /**
         * How much of the glass is its tint, for a transparency from 0 to 100. At the default the
         * tint is the thinnest that keeps text at 3:1 or better over any app (see OverlayPaletteTest);
         * dark glass is denser than light glass, as the phone's dark panels are. Below the default
         * the glass thickens until it is nearly opaque; above it the glass clears further than that
         * promise holds, which is the user's choice to make.
         */
        fun glassAlpha(dark: Boolean, transparency: Int): Float {
            val designed = if (dark) 0.62f else 0.37f
            val clearest = if (dark) 0.28f else 0.1f
            val share = transparency.coerceIn(0, 100) / 100f
            return if (share <= 0.5f) DENSEST_GLASS + (designed - DENSEST_GLASS) * share * 2
            else designed + (clearest - designed) * (share - 0.5f) * 2
        }

        /**
         * Translucent glass, clear as the glass of the phone's own panels: a tint thin enough for the
         * blurred app to give the surface its color, with a lit edge. What is pressed gets a veil
         * of ink, [pressedSurface], and so does the stop button, since glass is never laid on glass.
         * A button swiped to cancel turns into the other theme's glass: an opaque color would end
         * the glass in a flat disc. Dark glass is smoke rather than black, a shade lighter than a
         * dark app around it, and its lit edge is faint: a bright line on dark glass frames it.
         */
        private fun glass(dark: Boolean, transparency: Int): OverlayPalette {
            val light = LIGHT_TINT.withAlpha(glassAlpha(dark = false, transparency))
            val smoke = DARK_TINT.withAlpha(glassAlpha(dark = true, transparency))
            return if (dark) DARK.copy(
                surface = smoke,
                pressedSurface = 0x1FFFFFFF,
                outline = 0,
                stopSurface = 0x2EFFFFFF,
                cancelSurface = light,
                rim = 0x33FFFFFF,
                sheen = 0x12FFFFFF,
                edgeGlow = 0x1FFFFFFF,
            ) else LIGHT.copy(
                surface = light,
                pressedSurface = 0x1F080808,
                outline = 0,
                stopSurface = 0x14080808,
                cancelSurface = smoke,
                rim = 0xD9FFFFFF.toInt(),
                sheen = 0x26FFFFFF,
                edgeGlow = 0x33FFFFFF,
            )
        }

        /**
         * [glass] is the user's choice and [transparency] how clear they want it, from 0 to 100;
         * [blurred] is whether Android blurs behind windows now.
         */
        fun of(dark: Boolean, glass: Boolean = false, blurred: Boolean = false,
               transparency: Int = DEFAULT_GLASS_TRANSPARENCY): OverlayPalette = when {
            glass && blurred -> glass(dark, transparency)
            else -> if (dark) DARK else LIGHT
        }

        fun of(theme: AppTheme, configuration: Configuration, glass: Boolean = false, blurred: Boolean = false,
               transparency: Int = DEFAULT_GLASS_TRANSPARENCY): OverlayPalette =
            of(theme.isDark(configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES), glass,
                blurred, transparency)

        private fun Int.withAlpha(alpha: Float): Int = (this and 0x00FFFFFF) or ((alpha * 255).roundToInt() shl 24)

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
