package com.opendictate.app.overlay

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import com.opendictate.app.model.DictationButtonAppearance
import com.opendictate.app.model.MenuContext
import com.opendictate.app.model.OverlayMenu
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
 * The actions menu opened in a text field, drawn on the JVM beside the button above the keyboard
 * where the accessibility service places both windows ([OverlayMotion.windowOffsetY] and
 * [OverlayMotion.menuWindowLayout]), over a sketch of an app with a field and a keyboard. Set
 * `OPENDICTATE_VIEW_CAPTURES` to a directory and run this test; without the variable it does
 * nothing. Real overlay windows still need a device.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OverlayMenuCaptureTest {
    private val directory = System.getenv("OPENDICTATE_VIEW_CAPTURES")?.takeIf(String::isNotBlank)?.let(::File)

    @Before fun requireDirectory() = assumeTrue("OPENDICTATE_VIEW_CAPTURES is not set", directory != null)

    @Test fun menuInAField() {
        val withPrompts = OverlayMenu()
            .savePrompt("polite", "Вежливее", "Сделай текст вежливее, сохрани смысл и язык")
            .savePrompt("short", "Короче", "Сократи текст вдвое, сохрани главное")
        for (language in listOf("en", "ru")) {
            capture(language, "menu-in-field", OverlayMenu(), MenuContext(hasText = true, hasSelection = true))
            capture(language, "menu-in-field-prompts", withPrompts, MenuContext(hasText = true, hasSelection = false))
            capture(language, "menu-in-empty-field", withPrompts, MenuContext(hasText = false, hasSelection = false))
        }
    }

    private fun capture(language: String, name: String, menu: OverlayMenu, context: MenuContext) {
        RuntimeEnvironment.setQualifiers("$language-w412dp-h915dp-xxhdpi")
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get()
        val density = activity.resources.displayMetrics.density
        val width = (412 * density).toInt()
        val height = (915 * density).toInt()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // The app underneath: a field in the middle of the screen and the keyboard below it.
        val keyboardTop = (height * 0.62f).toInt()
        val fieldTop = keyboardTop - (140 * density).toInt()
        canvas.drawColor(Color.rgb(242, 242, 245))
        // The field is tinted and outlined, so the menu's white lines stay apart from it.
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(226, 228, 234) }
        val field = RectF(16 * density, fieldTop.toFloat(), width - 16 * density, fieldTop + 96 * density)
        canvas.drawRoundRect(field, 12 * density, 12 * density, paint)
        paint.apply { style = Paint.Style.STROKE; strokeWidth = 2 * density; color = Color.rgb(150, 154, 164) }
        canvas.drawRoundRect(field, 12 * density, 12 * density, paint)
        paint.style = Paint.Style.FILL
        paint.color = Color.rgb(210, 212, 218)
        canvas.drawRect(0f, keyboardTop.toFloat(), width.toFloat(), height.toFloat(), paint)

        val appearance = DictationButtonAppearance()
        val items = menu.visible(context)
        val button = DictationOverlayView(activity, {}, {}, {}, {}).apply {
            setAppearance(appearance)
            render(DictationState())
            setMenuState(available = items.isNotEmpty(), expanded = true)
        }
        val buttonWidth = OverlayMotion.primaryWindowWidthPx(density, appearance)
        val buttonHeight = OverlayMotion.primaryWindowHeightPx(density, appearance)
        val buttonOffset = OverlayMotion.windowOffsetY(height, keyboardTop, fieldTop, density, showMenu = false,
            appearance = appearance)
        button.drawAt(canvas, OverlayMotion.windowLeftPx(width, buttonWidth, appearance.position),
            height - buttonOffset - buttonHeight, buttonWidth, buttonHeight)

        val layout = OverlayMotion.menuWindowLayout(buttonOffset, height, density, items.size, appearance)
        val menuWidth = OverlayMotion.windowWidthPx(density, showMenu = true)
        DictationOverlayMenuView(activity, onAction = { _, _ -> }, onPrompt = {}).apply {
            setPrimaryPostProcessingEnabled(true)
            setItems(items)
        }.drawAt(canvas, OverlayMotion.windowLeftPx(width, menuWidth, appearance.position),
            height - layout.offsetY - layout.height, menuWidth, layout.height)

        val file = File(requireNotNull(directory).apply { mkdirs() }, "$language-$name.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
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
}
