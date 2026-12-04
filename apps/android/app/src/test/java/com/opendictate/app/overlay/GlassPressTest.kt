package com.opendictate.app.overlay

import android.app.Activity
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import com.opendictate.app.model.StatusBanner
import com.opendictate.app.model.StatusBannerKind
import com.opendictate.app.model.StatusBannerStage
import com.opendictate.app.service.DictationState
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/**
 * The blur under a glass surface keeps the surface's full size, so glass must not shrink under the
 * finger as an opaque surface does: a ring of bare blur would show around it.
 */
@RunWith(RobolectricTestRunner::class)
class GlassPressTest {
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val glass = OverlayPalette.of(dark = false, glass = true, blurred = true)

    @Test fun `an opaque button shrinks under the finger and a glass one keeps its size`() {
        assertEquals(0.96f, pressedScale(button(OverlayPalette.LIGHT)), 0.001f)
        assertEquals(1f, pressedScale(button(glass)), 0f)
    }

    @Test fun `an opaque banner shrinks under the finger and a glass one keeps its size`() {
        assertEquals(0.98f, pressedScale(card(OverlayPalette.LIGHT)), 0.001f)
        assertEquals(1f, pressedScale(card(glass)), 0f)
    }

    /** The view that takes the touch, and the surface it presses. */
    private fun button(palette: OverlayPalette): Pair<View, View> {
        val overlay = DictationOverlayView(activity, {}, {}, {}, {}).apply {
            setPalette(palette)
            render(DictationState())
        }
        activity.setContentView(overlay)
        return overlay.getChildAt(0).let { it to it }
    }

    private fun card(palette: OverlayPalette): Pair<View, View> {
        val banner = StatusBannerView(activity, {}, {}).apply {
            this.palette = palette
            content = StatusBanner(StatusBannerKind.DICTATION, StatusBannerStage.LISTENING)
        }
        activity.setContentView(banner)
        return banner to (banner as ViewGroup).getChildAt(0)
    }

    private fun pressedScale(views: Pair<View, View>): Float {
        val (touched, surface) = views
        shadowOf(Looper.getMainLooper()).idle()
        val down = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, 10f, 10f, 0)
        touched.dispatchTouchEvent(down)
        down.recycle()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300))
        return surface.scaleX
    }
}
