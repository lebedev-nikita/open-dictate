package com.opendictate.app.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Rect
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.opendictate.app.model.DictationButtonAppearance
import com.opendictate.app.model.StatusBanner
import com.opendictate.app.model.StatusBannerKind
import com.opendictate.app.model.StatusBannerStage
import com.opendictate.app.service.DictationState
import kotlin.math.roundToInt

/**
 * The overlay's banner and button shown over the glass sample in the settings. They are the
 * windows the accessibility service shows over other apps, each over its [GlassBackdrop], so the
 * sample is glass as it is everywhere else: Android itself blurs what the settings drew under it.
 * The windows are a picture and take no touches.
 */
internal class GlassSampleWindows(private val context: Context, private val windowManager: WindowManager) {
    private val banner = StatusBannerView(context, {}, {}).apply {
        content = StatusBanner(StatusBannerKind.DICTATION, StatusBannerStage.LISTENING)
    }
    private val button = DictationOverlayView(context, {}, {}, {}, {}).apply {
        render(DictationState())
        setMenuState(available = false, expanded = false)
    }
    private val backdrops = listOf(GlassBackdrop(context), GlassBackdrop(context))
    private var views = emptyList<View>()
    private var sample: Rect? = null
    private var appearance: DictationButtonAppearance? = null

    /**
     * Places the banner along the top of [sample], which is in screen pixels, and the button in
     * its lower right corner. False when Android refuses a window; nothing is left on the screen then.
     */
    fun show(sample: Rect, palette: OverlayPalette, appearance: DictationButtonAppearance): Boolean {
        banner.palette = palette
        button.setPalette(palette)
        if (views.isNotEmpty() && sample == this.sample && appearance == this.appearance) return true
        hide()
        val density = context.resources.displayMetrics.density
        button.setAppearance(appearance)

        val bannerParams = params(sample.left, sample.top, sample.width(), WindowManager.LayoutParams.WRAP_CONTENT)
        val side = (StatusBannerView.SHADOW_SIDE_DP * density).roundToInt()
        val card = GlassFrame(GRAVITY, sample.left + side, sample.top + (StatusBannerView.SHADOW_TOP_DP * density).roundToInt(),
            sample.width() - 2 * side, banner.cardHeightPx(sample.width()), banner.cardCornerRadiusPx)

        val width = OverlayMotion.primaryWindowWidthPx(density, appearance)
        val height = OverlayMotion.primaryWindowHeightPx(density, appearance)
        val buttonParams = params(sample.right - width, sample.bottom - height, width, height)
        // The disc's place is known from the left and the bottom of the button's window.
        val disc = OverlayMotion.buttonGlassFrame(windowX = 0, windowY = 0, density, appearance)
        val discFrame = disc.copy(gravity = GRAVITY, x = buttonParams.x + disc.x, y = buttonParams.y + height - disc.y - disc.height)

        // The blurs first: windows of one service stack in the order they are added.
        val added = backdrops[0].show(card) && backdrops[1].show(discFrame) &&
            add(banner, bannerParams) && add(button, buttonParams)
        if (!added) {
            hide()
            return false
        }
        this.sample = Rect(sample)
        this.appearance = appearance
        return true
    }

    fun hide() {
        views.forEach { view ->
            runCatching { windowManager.removeViewImmediate(view) }.onFailure { Log.w(TAG, "Could not remove the glass sample", it) }
        }
        views = emptyList()
        backdrops.forEach { it.hide() }
        sample = null
        appearance = null
    }

    private fun add(view: View, params: WindowManager.LayoutParams): Boolean =
        runCatching { windowManager.addView(view, params) }
            .onFailure { Log.w(TAG, "Could not show the glass sample", it) }
            .onSuccess { views = views + view }
            .isSuccess

    private fun params(x: Int, y: Int, width: Int, height: Int) = WindowManager.LayoutParams(
        width, height, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, GlassBackdrop.FLAGS, PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = GRAVITY
        this.x = x
        this.y = y
    }

    private companion object {
        const val TAG = "OpenDictateGlass"
        const val GRAVITY = Gravity.TOP or Gravity.LEFT
    }
}
