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
 * top: light on its upper half, a lit rim, and a glow that fades inward from the rim as light does
 * in the thickness of an edge. The blur itself comes from a [GlassBackdrop] under the window;
 * Android offers no way to bend the app's picture at the edge.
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
        strokeWidth = density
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

    /** [fillColor] replaces the palette's surface while the button turns into its cancel color, [outlined] off. */
    fun draw(canvas: Canvas, bounds: RectF, radius: Float, palette: OverlayPalette,
             fillColor: Int = palette.surface, outlined: Boolean = true) {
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
        if (!outlined) return
        if (Color.alpha(palette.outline) != 0) {
            stroke.color = palette.outline
            strokeInside(canvas, bounds, radius, stroke.strokeWidth / 2f, stroke)
        }
        if (!palette.translucent) return
        if (litPalette != palette || lit != bounds) {
            sheen.shader = LinearGradient(0f, bounds.top, 0f, bounds.top + bounds.height() * SHEEN_HEIGHT,
                palette.sheen, palette.sheen and 0x00FFFFFF, Shader.TileMode.CLAMP)
            // Light falls from the top left; the far edge catches it again.
            rim.shader = LinearGradient(bounds.left, bounds.top, bounds.right, bounds.bottom,
                intArrayOf(palette.rimTop, palette.rimBottom and 0x00FFFFFF or (Color.alpha(palette.rimBottom) / 3 shl 24), palette.rimBottom),
                floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            litPalette = palette
            lit.set(bounds)
        }
        canvas.drawRoundRect(bounds, radius, radius, sheen)
        val rimmed = Color.alpha(palette.rimTop) != 0
        val edge = (if (Color.alpha(palette.outline) != 0) stroke.strokeWidth else 0f) + (if (rimmed) rim.strokeWidth else 0f)
        // One pixel at a time, so the glow has no step: a band of one strength reads as a second border.
        val steps = (GLOW_DP * density).toInt()
        val peak = Color.alpha(palette.edgeGlow)
        for (step in 0 until steps) {
            val fade = 1f - step / steps.toFloat()
            glow.color = palette.edgeGlow and 0x00FFFFFF or ((peak * fade * fade / 2f).toInt() shl 24)
            strokeInside(canvas, bounds, radius, edge + step + 0.5f, glow)
        }
        if (rimmed) strokeInside(canvas, bounds, radius, edge - rim.strokeWidth / 2f, rim)
    }

    private fun strokeInside(canvas: Canvas, bounds: RectF, radius: Float, inset: Float, paint: Paint) {
        inner.set(bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset)
        canvas.drawRoundRect(inner, radius - inset, radius - inset, paint)
    }

    private companion object {
        // Wide, so it does not ring the glass like the edge of a coin, and dense enough to lift light
        // glass off a light app, where its white rim does not show.
        const val SHADOW_RADIUS_DP = 8f
        const val SHADOW_OFFSET_DP = 2f
        val SHADOW_COLOR = Color.argb(60, 0, 0, 0)
        // Narrow: a wide glow inside dark glass reads as a shadow cast inward.
        const val GLOW_DP = 2.5f
        /** How far down the glass the light on its upper half reaches. */
        const val SHEEN_HEIGHT = 0.55f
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

    /** Nothing is drawn while false: without glass, the menu's lines are surfaces of their own. */
    var visible: Boolean = true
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
        if (visible) painter.draw(canvas, surfaceBounds, cornerRadiusPx, palette)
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
