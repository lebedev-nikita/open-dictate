package com.opendictate.app.overlay

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.Log
import android.view.View
import android.view.WindowManager
import com.opendictate.app.R
import kotlin.math.roundToInt

/**
 * Where the blur under one glass surface lies, placed like the overlay window that draws the
 * surface: [gravity], [x] and [y] mean what they mean in that window's layout parameters.
 */
internal data class GlassFrame(
    val gravity: Int,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
    val cornerRadiusPx: Float,
    /** Fades the blur with the surface as it appears and leaves. */
    val alpha: Float = 1f,
)

/**
 * Blurs the app behind one glass surface.
 *
 * Android blurs behind a whole window, in the shape of its background, and only for a window the
 * framework builds. So a surface that is smaller than its overlay window, or moves inside it, gets
 * a bare dialog window of its own shape: it draws nothing, takes no touches and no focus, and
 * follows the surface as [GlassFrame]s. Windows of one accessibility service stack in the order
 * they were added, so [show] it before adding the window that draws the surface; shown later, it
 * would blur that window too.
 *
 * Android eases a window to each new place. That suits a surface whose own window moves, since
 * both then travel alike. A surface that moves inside a still window is followed with
 * [easedMoves] off, where Android lets a window decline the easing (from version 14).
 */
internal class GlassBackdrop(private val context: Context, private val easedMoves: Boolean = true) {
    private val shape = GradientDrawable().apply { setColor(Color.TRANSPARENT) }
    private var dialog: Dialog? = null
    private var frame: GlassFrame? = null

    /** False before Android 12, which cannot blur, and when Android refuses the window; the surface then has to be opaque. */
    fun show(frame: GlassFrame): Boolean {
        hide()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        val dialog = Dialog(context, R.style.Theme_OpenDictate_GlassBackdrop)
        val window = dialog.window ?: return false
        dialog.setCancelable(false)
        window.setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        // Before the window exists: a focusable window would take the keyboard from the app.
        window.addFlags(FLAGS)
        window.setFormat(PixelFormat.TRANSLUCENT)
        window.setContentView(View(context))
        window.setBackgroundDrawable(shape)
        window.setBackgroundBlurRadius(blurRadiusPx())
        window.attributes = window.attributes.apply {
            if (!easedMoves && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) setCanPlayMoveAnimation(false)
            place(frame)
        }
        return runCatching { dialog.show() }
            .onFailure { Log.w(TAG, "Could not add a glass backdrop", it) }
            .onSuccess {
                this.dialog = dialog
                this.frame = frame
            }.isSuccess
    }

    fun move(frame: GlassFrame) {
        val window = dialog?.window ?: return
        if (frame == this.frame) return
        this.frame = frame
        runCatching { window.attributes = window.attributes.apply { place(frame) } }
            .onFailure { Log.w(TAG, "Could not move a glass backdrop", it) }
    }

    fun hide() {
        dialog?.let { runCatching { it.dismiss() }.onFailure { error -> Log.w(TAG, "Could not remove a glass backdrop", error) } }
        dialog = null
        frame = null
    }

    private fun WindowManager.LayoutParams.place(frame: GlassFrame) {
        gravity = frame.gravity
        x = frame.x
        y = frame.y
        width = frame.width
        height = frame.height
        alpha = frame.alpha
        shape.cornerRadius = frame.cornerRadiusPx
    }

    private fun blurRadiusPx(): Int =
        (BLUR_RADIUS_DP * context.resources.displayMetrics.density).roundToInt().coerceAtMost(MAX_BLUR_RADIUS_PX)

    companion object {
        private const val TAG = "OpenDictateGlass"
        // Strong: clear glass has little tint, so the blur is what keeps the app's text from showing through its own.
        private const val BLUR_RADIUS_DP = 32f
        // Android asks to stay under 150 px for the blur to remain cheap.
        private const val MAX_BLUR_RADIUS_PX = 120
        const val FLAGS = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
    }
}

/**
 * Whether Android blurs behind windows now: not before version 12, not on phones without the
 * effect, and not while battery saver or the developer option has it off.
 */
internal fun interface WindowBlur {
    /** Reports the current answer at once and every change until closed. */
    fun observe(context: Context, onChange: (Boolean) -> Unit): java.io.Closeable

    companion object {
        val System = WindowBlur { context, onChange ->
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                onChange(false)
                java.io.Closeable {}
            } else {
                val windowManager = context.getSystemService(WindowManager::class.java)
                val listener = java.util.function.Consumer<Boolean> { onChange(it) }
                windowManager.addCrossWindowBlurEnabledListener(context.mainExecutor, listener)
                java.io.Closeable { windowManager.removeCrossWindowBlurEnabledListener(listener) }
            }
        }
    }
}
