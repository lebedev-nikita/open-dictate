package com.opendictate.app.overlay

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.opendictate.app.model.DictationButtonAppearance
import com.opendictate.app.model.MenuContext
import com.opendictate.app.model.OverlayMenu
import com.opendictate.app.model.StatusBanner
import com.opendictate.app.model.StatusBannerKind
import com.opendictate.app.model.StatusBannerStage
import com.opendictate.app.model.TranscriptionModel
import com.opendictate.app.service.DictationOperation
import com.opendictate.app.service.DictationPhase
import com.opendictate.app.service.DictationProcessingStage
import com.opendictate.app.service.DictationState
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode

/**
 * The windows drawn over other apps, in the light and dark themes: the button above the keyboard
 * and its actions menu where the accessibility service places them ([OverlayMotion.windowOffsetY]
 * and [OverlayMotion.menuWindowLayout]), and the banner at the top of the screen, over a sketch of
 * an app with a field and a keyboard in the same theme. Set `OPENDICTATE_VIEW_CAPTURES` to a
 * directory and run this test; without the variable it does nothing. Real overlay windows still
 * need a device, and so does the blur under Liquid Glass: here a coarse copy of the sketch, with
 * messages added to it, stands for the blurred app.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OverlayCaptureTest {
    private val directory = System.getenv("OPENDICTATE_VIEW_CAPTURES")?.takeIf(String::isNotBlank)?.let(::File)

    /** The sketch being drawn, which [blur] copies from. */
    private var sketch: Bitmap? = null

    @Before fun requireDirectory() = assumeTrue("OPENDICTATE_VIEW_CAPTURES is not set", directory != null)

    /** Liquid Glass in both themes. While battery saver has Android's blur off, glass is the theme's opaque surface. */
    @Test fun glass() {
        val text = MenuContext(hasText = true, hasSelection = true)
        for (language in listOf("en", "ru")) for (dark in listOf(false, true)) {
            val theme = if (dark) "dark" else "light"
            val glass = OverlayPalette.of(dark, glass = true, blurred = true)
            capture(language, "glass-menu-$theme", dark, OverlayMenu(), text, glass)
            if (language == "en") {
                // Glass stays glass in every state: it darkens under the finger instead of shrinking, and
                // turns into the other theme's glass to cancel instead of into an opaque disc.
                val listening = DictationState(sessionId = 1, phase = DictationPhase.LISTENING, model = TranscriptionModel.LIVE)
                captureButton("glass-button-held-$theme", dark, DictationState(), glass) { it.touch(MotionEvent.ACTION_DOWN) }
                captureButton("glass-button-listening-$theme", dark, listening, glass)
                captureButton("glass-button-cancelling-$theme", dark, listening, glass) { it.swipeToCancel() }
            }
            captureBanner(language, "glass-banner-held-$theme", dark, StatusBanner(StatusBannerKind.DICTATION, StatusBannerStage.LISTENING), glass) {
                it.touch(MotionEvent.ACTION_DOWN)
            }
            captureBanner(language, "glass-banner-$theme", dark, StatusBanner(StatusBannerKind.DICTATION, StatusBannerStage.LISTENING), glass)
            captureBanner(language, "glass-banner-voice-edit-$theme", dark,
                StatusBanner(StatusBannerKind.VOICE_EDIT, StatusBannerStage.PROCESSING), glass)
        }
    }

    @Test fun menuInAField() {
        val withPrompts = OverlayMenu()
            .savePrompt("polite", "Вежливее", "Сделай текст вежливее, сохрани смысл и язык")
            .savePrompt("short", "Короче", "Сократи текст вдвое, сохрани главное")
        for (language in listOf("en", "ru")) for (dark in listOf(false, true)) {
            val theme = if (dark) "dark" else "light"
            capture(language, "menu-in-field-$theme", dark, OverlayMenu(), MenuContext(hasText = true, hasSelection = true))
            capture(language, "menu-in-field-prompts-$theme", dark, withPrompts, MenuContext(hasText = true, hasSelection = false))
            capture(language, "menu-in-empty-field-$theme", dark, withPrompts, MenuContext(hasText = false, hasSelection = false))
        }
    }

    @Test fun buttonStates() {
        val listening = DictationState(sessionId = 1, phase = DictationPhase.LISTENING, model = TranscriptionModel.LIVE)
        val processing = listening.copy(phase = DictationPhase.PROCESSING,
            processingStage = DictationProcessingStage.POST_PROCESSING, postProcessingEnabled = true)
        val editing = listening.copy(operation = DictationOperation.TRANSFORMATION)
        for (dark in listOf(false, true)) {
            val theme = if (dark) "dark" else "light"
            captureButton("button-idle-$theme", dark, DictationState())
            captureButton("button-listening-$theme", dark, listening)
            captureButton("button-processing-$theme", dark, processing)
            captureButton("button-voice-edit-$theme", dark, editing)
            captureButton("button-cancelling-$theme", dark, listening) { it.swipeToCancel() }
        }
    }

    @Test fun banner() {
        for (language in listOf("en", "ru")) for (dark in listOf(false, true)) {
            val theme = if (dark) "dark" else "light"
            captureBanner(language, "banner-dictation-$theme", dark,
                StatusBanner(StatusBannerKind.DICTATION, StatusBannerStage.LISTENING))
            captureBanner(language, "banner-transcribing-$theme", dark,
                StatusBanner(StatusBannerKind.DICTATION, StatusBannerStage.TRANSCRIBING))
            captureBanner(language, "banner-voice-edit-$theme", dark,
                StatusBanner(StatusBannerKind.VOICE_EDIT, StatusBannerStage.PROCESSING))
        }
    }

    private fun capture(language: String, name: String, dark: Boolean, menu: OverlayMenu, context: MenuContext,
                        palette: OverlayPalette = OverlayPalette.of(dark)) {
        screen(language, name, dark, messages = palette.translucent) { activity, canvas, width, height, keyboardTop, fieldTop ->
            val density = activity.resources.displayMetrics.density
            val appearance = DictationButtonAppearance()
            val items = menu.visible(context)
            val button = DictationOverlayView(activity, {}, {}, {}, {}).apply {
                setPalette(palette)
                setAppearance(appearance)
                render(DictationState())
                setMenuState(available = items.isNotEmpty(), expanded = true)
            }
            val buttonWidth = OverlayMotion.primaryWindowWidthPx(density, appearance)
            val buttonHeight = OverlayMotion.primaryWindowHeightPx(density, appearance)
            val buttonOffset = OverlayMotion.windowOffsetY(height, keyboardTop, fieldTop, density, showMenu = false,
                appearance = appearance)
            val buttonLeft = OverlayMotion.windowLeftPx(width, buttonWidth, appearance.position)
            val layout = OverlayMotion.menuWindowLayout(buttonOffset, height, density, items.size, appearance)
            val menuWidth = OverlayMotion.windowWidthPx(density, showMenu = true)
            val menuLeft = OverlayMotion.windowLeftPx(width, menuWidth, appearance.position)
            if (palette.translucent) {
                blur(canvas, OverlayMotion.buttonGlassFrame(buttonLeft, buttonOffset, density, appearance), height)
                OverlayMotion.menuGlassFrames(menuLeft, layout.offsetY, menuWidth, layout.height, density, items.size)
                    .forEach { blur(canvas, it, height) }
            }
            button.drawAt(canvas, buttonLeft, height - buttonOffset - buttonHeight, buttonWidth, buttonHeight)
            DictationOverlayMenuView(activity, onAction = { _, _ -> }, onPrompt = {}).apply {
                setPalette(palette)
                setPrimaryPostProcessingEnabled(true)
                setItems(items)
            }.drawAt(canvas, menuLeft, height - layout.offsetY - layout.height, menuWidth, layout.height)
        }
    }

    /** The button alone above the keyboard; it has no text, so one language is enough. */
    private fun captureButton(name: String, dark: Boolean, state: DictationState, palette: OverlayPalette = OverlayPalette.of(dark),
                              gesture: (View) -> Unit = {}) {
        screen("en", name, dark, messages = palette.translucent) { activity, canvas, width, height, keyboardTop, fieldTop ->
            val density = activity.resources.displayMetrics.density
            val appearance = DictationButtonAppearance()
            val button = DictationOverlayView(activity, {}, {}, {}, {}).apply {
                setPalette(palette)
                setAppearance(appearance)
                render(state)
                setMenuState(available = true, expanded = false)
            }
            gesture(button.getChildAt(0))
            val buttonWidth = OverlayMotion.primaryWindowWidthPx(density, appearance)
            val buttonHeight = OverlayMotion.primaryWindowHeightPx(density, appearance)
            val buttonOffset = OverlayMotion.windowOffsetY(height, keyboardTop, fieldTop, density, showMenu = false,
                appearance = appearance)
            val buttonLeft = OverlayMotion.windowLeftPx(width, buttonWidth, appearance.position)
            if (palette.translucent) blur(canvas, OverlayMotion.buttonGlassFrame(buttonLeft, buttonOffset, density, appearance), height)
            button.drawAt(canvas, buttonLeft, height - buttonOffset - buttonHeight, buttonWidth, buttonHeight)
        }
    }

    /** A finger on the view at [x], without the looper running the animations that follow it. */
    private fun View.touch(action: Int, x: Float = 600f) {
        val event = MotionEvent.obtain(0L, 0L, action, x, 600f, 0)
        dispatchTouchEvent(event)
        event.recycle()
    }

    /** The finger goes down and far enough to the left for the swipe to cancel the session. */
    private fun View.swipeToCancel() {
        touch(MotionEvent.ACTION_DOWN)
        touch(MotionEvent.ACTION_MOVE, x = 600f - 90 * resources.displayMetrics.density)
    }

    private fun captureBanner(language: String, name: String, dark: Boolean, content: StatusBanner,
                              palette: OverlayPalette = OverlayPalette.of(dark), gesture: (View) -> Unit = {}) {
        screen(language, name, dark, messages = palette.translucent) { activity, canvas, width, height, _, _ ->
            val density = activity.resources.displayMetrics.density
            val banner = StatusBannerView(activity, {}, {}).apply {
                this.palette = palette
                this.content = content
            }
            gesture(banner)
            banner.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            val top = ((STATUS_BAR_DP + 8 - StatusBannerView.SHADOW_TOP_DP) * density).toInt()
            if (palette.translucent) {
                val side = (StatusBannerView.SHADOW_SIDE_DP * density).toInt()
                val cardTop = top + (StatusBannerView.SHADOW_TOP_DP * density).toInt()
                val cardHeight = banner.cardHeightPx(width)
                blur(canvas, GlassFrame(OverlayMotion.OVERLAY_GRAVITY, side, height - cardTop - cardHeight, width - 2 * side,
                    cardHeight, banner.cardCornerRadiusPx), height)
            }
            banner.drawAt(canvas, 0, top, width, banner.measuredHeight)
        }
    }

    /** Stands for Android's blur under a glass surface: the sketch at a sixteenth of its size, stretched back. */
    private fun blur(canvas: Canvas, frame: GlassFrame, screenHeight: Int) {
        val bitmap = requireNotNull(sketch)
        val top = screenHeight - frame.y - frame.height
        val area = Rect(frame.x, top, frame.x + frame.width, top + frame.height)
        val margin = area.width().coerceAtMost(area.height()) / 2
        val source = Rect(area).apply { inset(-margin, -margin); intersect(0, 0, bitmap.width, bitmap.height) }
        val region = Bitmap.createBitmap(bitmap, source.left, source.top, source.width(), source.height())
        val small = Bitmap.createScaledBitmap(region, (source.width() / 16).coerceAtLeast(2), (source.height() / 16).coerceAtLeast(2), true)
        canvas.save()
        canvas.clipPath(Path().apply { addRoundRect(RectF(area), frame.cornerRadiusPx, frame.cornerRadiusPx, Path.Direction.CW) })
        canvas.drawBitmap(small, null, source, Paint(Paint.FILTER_BITMAP_FLAG))
        canvas.restore()
        region.recycle()
        small.recycle()
    }

    private fun screen(
        language: String,
        name: String,
        dark: Boolean,
        messages: Boolean = false,
        draw: (activity: Activity, canvas: Canvas, width: Int, height: Int, keyboardTop: Int, fieldTop: Int) -> Unit,
    ) {
        RuntimeEnvironment.setQualifiers("$language-w412dp-h915dp-xxhdpi")
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get()
        val density = activity.resources.displayMetrics.density
        val width = (412 * density).toInt()
        val height = (915 * density).toInt()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val app = if (dark) DARK_APP else LIGHT_APP
        sketch = bitmap

        // The app underneath: a field in the middle of the screen and the keyboard below it.
        val keyboardTop = (height * 0.62f).toInt()
        val fieldTop = keyboardTop - (140 * density).toInt()
        canvas.drawColor(app.canvas)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = app.statusBar }
        canvas.drawRect(0f, 0f, width.toFloat(), STATUS_BAR_DP * density, paint)
        if (messages) {
            // Colored bubbles with lines of text, so that the blur under glass has something to show.
            val bubbles = listOf(Color.rgb(52, 120, 246), app.field, Color.rgb(48, 176, 110), app.field, Color.rgb(246, 163, 52))
            bubbles.forEachIndexed { index, color ->
                val mine = index % 2 == 0
                val top = (STATUS_BAR_DP + 12 + index * 92) * density
                val left = if (mine) width - 300 * density else 16 * density
                paint.color = color
                canvas.drawRoundRect(RectF(left, top, left + 284 * density, top + 76 * density), 18 * density, 18 * density, paint)
                paint.color = if (mine || dark) Color.argb(220, 255, 255, 255) else Color.argb(200, 20, 20, 24)
                for (line in 0..2) {
                    val lineTop = top + (16 + line * 16) * density
                    canvas.drawRoundRect(RectF(left + 16 * density, lineTop, left + (if (line == 2) 150 else 250) * density,
                        lineTop + 6 * density), 3 * density, 3 * density, paint)
                }
            }
        }
        // The field is tinted and outlined, so the overlay's surfaces stay apart from it.
        paint.color = app.field
        val field = RectF(16 * density, fieldTop.toFloat(), width - 16 * density, fieldTop + 96 * density)
        canvas.drawRoundRect(field, 12 * density, 12 * density, paint)
        paint.apply { style = Paint.Style.STROKE; strokeWidth = 2 * density; color = app.fieldOutline }
        canvas.drawRoundRect(field, 12 * density, 12 * density, paint)
        paint.style = Paint.Style.FILL
        paint.color = app.keyboard
        canvas.drawRect(0f, keyboardTop.toFloat(), width.toFloat(), height.toFloat(), paint)

        draw(activity, canvas, width, height, keyboardTop, fieldTop)

        val file = File(requireNotNull(directory).apply { mkdirs() }, "$language-$name.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        sketch = null
        controller.pause().stop().destroy()
    }

    private fun View.drawAt(canvas: Canvas, left: Int, top: Int, width: Int, height: Int) {
        measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        layout(0, 0, width, height)
        canvas.save()
        canvas.translate(left.toFloat(), top.toFloat())
        draw(canvas)
        canvas.restore()
    }

    private class AppColors(val canvas: Int, val statusBar: Int, val field: Int, val fieldOutline: Int, val keyboard: Int)

    private companion object {
        const val STATUS_BAR_DP = 32
        val LIGHT_APP = AppColors(Color.rgb(242, 242, 245), Color.rgb(232, 232, 236), Color.rgb(226, 228, 234),
            Color.rgb(150, 154, 164), Color.rgb(210, 212, 218))
        val DARK_APP = AppColors(Color.rgb(16, 17, 20), Color.rgb(10, 10, 12), Color.rgb(36, 38, 44),
            Color.rgb(92, 96, 106), Color.rgb(28, 29, 33))
    }
}
