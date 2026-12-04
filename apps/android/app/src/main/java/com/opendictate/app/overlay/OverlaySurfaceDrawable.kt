package com.opendictate.app.overlay

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import androidx.core.graphics.withSave

/**
 * Paints one rounded surface of the overlay: its fill and the palette's hairline. An opaque
 * surface casts its view's elevation shadow. Translucent glass cannot use that shadow, which would
 * show through it, so it gets a faint one drawn around the shape. What makes it glass is drawn on
 * top: light pooled along its lower edge, a glow that fades inward from the edge as light does in
 * the thickness of glass, and a thin line of light on the edge itself. The line and the glow are
 * bright on the upper and lower edges, which face the light and away from it, and faint on the
 * sides: a line of one strength all around reads as an outline. The blur comes from a
 * [GlassBackdrop] under the window; Android offers no way to bend the app's picture at the edge.
 */
internal class OverlaySurfacePainter(private val density: Float) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.TRANSPARENT
        setShadowLayer(SHADOW_RADIUS_DP * density, 0f, SHADOW_OFFSET_DP * density, SHADOW_COLOR)
    }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density
    }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        // Thinner than a hairline: a full line around glass reads as an outline, not as light on it.
        strokeWidth = (RIM_DP * density).coerceAtLeast(1f)
    }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        // Each line overlaps its neighbours, or the gaps between them show as ripples on a curve.
        strokeWidth = 2f
    }
    private val sheen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shape = Path()
    private val inner = RectF()
    private val lit = RectF()
    private var litPalette: OverlayPalette? = null

    /**
     * [fillColor] replaces the palette's surface while the button turns into its cancel color, with
     * the palette's hairline [outlined] off. [veil] is laid over glass that is pressed: glass does
     * not shrink under the finger as an opaque surface does, since its blur would show around it.
     */
    fun draw(canvas: Canvas, bounds: RectF, radius: Float, palette: OverlayPalette,
             fillColor: Int = palette.surface, outlined: Boolean = true, veil: Int = 0) {
        if (palette.translucent) {
            shape.rewind()
            shape.addRoundRect(bounds, radius, radius, Path.Direction.CW)
            // Only the part of the shadow outside the glass: under it, the app would look dirty.
            canvas.withSave {
                clipOutPath(shape)
                drawPath(shape, shadow)
            }
        }
        fill.color = fillColor
        canvas.drawRoundRect(bounds, radius, radius, fill)
        if (Color.alpha(veil) != 0) {
            fill.color = veil
            canvas.drawRoundRect(bounds, radius, radius, fill)
        }
        if (outlined && Color.alpha(palette.outline) != 0) {
            stroke.color = palette.outline
            strokeInside(canvas, bounds, radius, stroke.strokeWidth / 2f, stroke)
        }
        if (!palette.translucent) return
        if (litPalette != palette || lit != bounds) {
            sheen.shader = LinearGradient(0f, bounds.top + bounds.height() * SHEEN_START, 0f, bounds.bottom,
                palette.sheen and 0x00FFFFFF, palette.sheen, Shader.TileMode.CLAMP)
            rim.shader = edgeLight(bounds, palette.rim)
            glow.shader = edgeLight(bounds, palette.edgeGlow or OPAQUE)
            litPalette = palette
            lit.set(bounds)
        }
        canvas.drawRoundRect(bounds, radius, radius, sheen)
        val edge = (if (outlined && Color.alpha(palette.outline) != 0) stroke.strokeWidth else 0f) + rim.strokeWidth
        // One pixel at a time, so the glow has no step: a band of one strength reads as a second border.
        val steps = (GLOW_DP * density).toInt()
        val peak = Color.alpha(palette.edgeGlow)
        for (step in 0 until steps) {
            val fade = 1f - step / steps.toFloat()
            // The shader gives the glow its place on the edge; the paint's alpha, its strength at this depth.
            glow.alpha = (peak * fade * fade / 2f).toInt()
            strokeInside(canvas, bounds, radius, edge + step + 0.5f, glow)
        }
        strokeInside(canvas, bounds, radius, edge - rim.strokeWidth / 2f, rim)
    }

    /**
     * [color] where the edge faces up, most of it where the edge faces down and little of it on the
     * sides, along an axis leaning a little from the top left, where the light comes from.
     */
    private fun edgeLight(bounds: RectF, color: Int): Shader {
        val lean = bounds.height() * EDGE_LEAN
        val sides = scaled(color, EDGE_SIDES)
        return LinearGradient(bounds.centerX() - lean, bounds.top, bounds.centerX() + lean, bounds.bottom,
            intArrayOf(color, sides, sides, scaled(color, EDGE_BOTTOM)), floatArrayOf(0f, 0.3f, 0.7f, 1f), Shader.TileMode.CLAMP)
    }

    private fun scaled(color: Int, alpha: Float): Int = color and 0x00FFFFFF or ((Color.alpha(color) * alpha).toInt() shl 24)

    private fun strokeInside(canvas: Canvas, bounds: RectF, radius: Float, inset: Float, paint: Paint) {
        inner.set(bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset)
        canvas.drawRoundRect(inner, radius - inset, radius - inset, paint)
    }

    private companion object {
        // Wide, so it does not ring the glass like the edge of a coin, and dense enough to lift light
        // glass off a light app, where its white glow does not show.
        const val SHADOW_RADIUS_DP = 8f
        const val SHADOW_OFFSET_DP = 2f
        val SHADOW_COLOR = Color.argb(60, 0, 0, 0)
        // Narrow: a wide glow inside dark glass reads as a shadow cast inward.
        const val GLOW_DP = 2.5f
        /** How far down the glass the light along its lower edge begins. */
        const val SHEEN_START = 0.4f
        const val RIM_DP = 0.75f
        /** The edge light's strength on the sides and on the lower edge, as shares of its strength on the upper edge. */
        const val EDGE_SIDES = 0.1f
        const val EDGE_BOTTOM = 0.75f
        const val EDGE_LEAN = 0.25f
        const val OPAQUE = 0xFF000000.toInt()
    }
}

/** A view background that is one overlay surface, inset from the view by the room left for its shadow. */
internal class OverlaySurfaceDrawable(
    density: Float,
    private val cornerRadiusPx: Float,
    private val insetLeft: Int = 0,
    private val insetTop: Int = 0,
    private val insetRight: Int = 0,
    private val insetBottom: Int = 0,
) : Drawable() {
    private val painter = OverlaySurfacePainter(density)
    private val surfaceBounds = RectF()

    var palette: OverlayPalette = OverlayPalette.LIGHT
        set(value) {
            if (field == value) return
            field = value
            invalidateSelf()
        }

    /** Laid over the surface while it is pressed; transparent otherwise. */
    var veil: Int = 0
        set(value) {
            if (field == value) return
            field = value
            invalidateSelf()
        }

    override fun onBoundsChange(bounds: Rect) {
        surfaceBounds.set(
            (bounds.left + insetLeft).toFloat(),
            (bounds.top + insetTop).toFloat(),
            (bounds.right - insetRight).toFloat(),
            (bounds.bottom - insetBottom).toFloat(),
        )
    }

    override fun draw(canvas: Canvas) {
        painter.draw(canvas, surfaceBounds, cornerRadiusPx, palette, veil = veil)
    }

    /** The shape whose elevation shadow an opaque surface casts. */
    override fun getOutline(outline: Outline) {
        outline.setRoundRect(
            surfaceBounds.left.toInt(), surfaceBounds.top.toInt(), surfaceBounds.right.toInt(), surfaceBounds.bottom.toInt(),
            cornerRadiusPx,
        )
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
