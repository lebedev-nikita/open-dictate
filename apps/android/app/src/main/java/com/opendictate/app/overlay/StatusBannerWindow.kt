package com.opendictate.app.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.WindowInsets
import android.view.WindowManager
import com.opendictate.app.model.StatusBanner
import kotlin.math.roundToInt

/**
 * The accessibility overlay window that holds one [StatusBannerView] below the status bar. It
 * never takes focus, so the app underneath keeps its keyboard and field. A banner of translucent
 * glass has a [GlassBackdrop] under its card.
 */
class StatusBannerWindow(
    private val context: Context,
    private val windowManager: WindowManager,
    onStop: () -> Unit,
    onSwipe: () -> Unit,
) {
    private val view = StatusBannerView(context, onStop, onSwipe)
    private var backdrop: GlassBackdrop? = null
    private val handler = Handler(Looper.getMainLooper())
    private var params: WindowManager.LayoutParams? = null
    /** Shown, as opposed to fading out after [dismiss]. */
    private var attached = false
    /** The view is in the window manager, including while it fades out. */
    private var added = false
    private val removal = Runnable { remove(immediate = false) }

    var content: StatusBanner
        get() = view.content
        set(value) {
            view.content = value
        }

    /** Set before [show]: glass that turns translucent later needs the window added again, over a blur. */
    var palette: OverlayPalette
        get() = view.palette
        set(value) {
            view.palette = value
        }

    /** Keeps the screen from timing out while the banner represents an active session. */
    var keepScreenOn: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (!attached) return
            val current = params ?: return
            val updated = if (value) {
                current.flags or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            } else {
                current.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON.inv()
            }
            if (updated == current.flags) return
            val previous = current.flags
            current.flags = updated
            runCatching { windowManager.updateViewLayout(view, current) }
                .onFailure {
                    current.flags = previous
                    Log.w(TAG, "Could not update status banner keep-screen-on", it)
                }
        }

    /** Adds the window; false when Android refuses the overlay. */
    fun show(content: StatusBanner): Boolean {
        if (attached) return true
        remove(immediate = true)
        view.content = content
        val density = context.resources.displayMetrics.density
        val maxWidth = ((StatusBannerView.MAX_CARD_WIDTH_DP + 2 * StatusBannerView.SHADOW_SIDE_DP) * density).roundToInt()
        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            if (keepScreenOn) WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON else 0
        val params = WindowManager.LayoutParams(
            minOf(displayWidthPx(), maxWidth),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = topInsetPx() + ((TOP_MARGIN_DP - StatusBannerView.SHADOW_TOP_DP) * density).roundToInt()
        }
        if (view.palette.translucent) {
            // Under the banner's window, so before it. The card fades in, and the blur with it.
            val cardHeight = view.cardHeightPx(params.width)
            val frame = { alpha: Float -> glassFrame(params, cardHeight, density, alpha) }
            val blur = GlassBackdrop(context, easedMoves = false)
            if (blur.show(frame(0f))) {
                backdrop = blur
                view.onCardChange = { blur.move(frame(view.cardAlpha)) }
            } else {
                view.palette = view.palette.withoutBlur()
            }
        }
        return runCatching { windowManager.addView(view, params) }
            .onFailure {
                Log.w(TAG, "Could not add the status banner", it)
                removeBackdrop()
            }
            .onSuccess {
                this.params = params
                attached = true
                added = true
                view.appear()
            }.isSuccess
    }

    private fun glassFrame(params: WindowManager.LayoutParams, cardHeight: Int, density: Float, alpha: Float) = GlassFrame(
        gravity = params.gravity,
        x = params.x + view.cardOffsetX,
        y = params.y + (StatusBannerView.SHADOW_TOP_DP * density).roundToInt() + view.cardOffsetY,
        width = params.width - 2 * (StatusBannerView.SHADOW_SIDE_DP * density).roundToInt(),
        height = cardHeight,
        cornerRadiusPx = view.cardCornerRadiusPx,
        alpha = alpha,
    )

    private fun removeBackdrop() {
        view.onCardChange = null
        backdrop?.hide()
        backdrop = null
    }

    /**
     * Fades the banner out. Taps pass to the app underneath at once, and the window goes even when
     * the fade is cut short: an invisible banner left behind would catch taps at the top of the screen.
     */
    fun dismiss() {
        if (!attached) return
        attached = false
        params?.let {
            it.flags = (it.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) and
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON.inv()
            runCatching { windowManager.updateViewLayout(view, it) }
        }
        view.disappear { remove(immediate = false) }
        handler.postDelayed(removal, StatusBannerView.DISAPPEAR_MS + REMOVAL_GRACE_MS)
    }

    fun removeNow() {
        attached = false
        remove(immediate = true)
    }

    private fun remove(immediate: Boolean) {
        handler.removeCallbacks(removal)
        removeBackdrop()
        if (!added) return
        added = false
        params = null
        view.stopAnimations()
        runCatching { if (immediate) windowManager.removeViewImmediate(view) else windowManager.removeView(view) }
            .onFailure { Log.w(TAG, "Could not remove the status banner", it) }
    }

    private fun displayWidthPx(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) windowManager.currentWindowMetrics.bounds.width()
        else context.resources.displayMetrics.widthPixels

    private fun topInsetPx(): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return (FALLBACK_STATUS_BAR_DP * context.resources.displayMetrics.density).roundToInt()
        return windowManager.currentWindowMetrics.windowInsets
            .getInsetsIgnoringVisibility(WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout()).top
    }

    private companion object {
        const val TAG = "OpenDictateBanner"
        const val TOP_MARGIN_DP = 8
        const val FALLBACK_STATUS_BAR_DP = 24
        const val REMOVAL_GRACE_MS = 100L
    }
}
