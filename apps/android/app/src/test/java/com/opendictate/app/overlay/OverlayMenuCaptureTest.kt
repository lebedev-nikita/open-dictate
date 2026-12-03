package com.opendictate.app.overlay

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.rememberScrollState
import androidx.lifecycle.ViewModelProvider
import com.opendictate.app.model.AppTheme
import com.opendictate.app.model.MenuContext
import com.opendictate.app.model.MenuPlacement
import com.opendictate.app.model.OverlayMenu
import com.opendictate.app.model.PromptKind
import com.opendictate.app.scenario.FakeAndroidKeyStore
import com.opendictate.app.service.DictationState
import com.opendictate.app.ui.MainUiState
import com.opendictate.app.ui.MainViewModel
import com.opendictate.app.ui.OpenDictateTheme
import com.opendictate.app.ui.SettingsScreen
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode

/**
 * The actions menu opened without a field, drawn on the JVM over the settings screen the way the
 * accessibility service places it: the dimming window, then the menu window at
 * [OverlayMotion.standaloneMenuWindowLayout]. Set `OPENDICTATE_VIEW_CAPTURES` to a directory and run
 * this test; without the variable it does nothing. Real overlay windows still need a device.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OverlayMenuCaptureTest {
    private val directory = System.getenv("OPENDICTATE_VIEW_CAPTURES")?.takeIf(String::isNotBlank)?.let(::File)

    @Before fun requireDirectory() {
        assumeTrue("OPENDICTATE_VIEW_CAPTURES is not set", directory != null)
        FakeAndroidKeyStore.install()
    }

    @Test fun menuWithoutField() {
        val agentOnly = OverlayMenu()
        val withPrompts = OverlayMenu()
            .savePrompt("shopping", "В покупки", "Добавь это в список покупок", PromptKind.AGENT)
            .place("prompt:shopping", MenuPlacement.ANYWHERE)
            .savePrompt("lights", "Свет", "Включи свет в гостиной", PromptKind.AGENT)
        for (language in listOf("en", "ru")) {
            capture(language, "menu-without-field", agentOnly)
            capture(language, "menu-without-field-prompts", withPrompts)
        }
    }

    private fun capture(language: String, name: String, menu: OverlayMenu) {
        RuntimeEnvironment.setQualifiers("$language-w412dp-h915dp-xxhdpi")
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val model = ViewModelProvider(activity)[MainViewModel::class.java]
        activity.setContent {
            OpenDictateTheme(AppTheme.LIGHT) {
                SettingsScreen(
                    state = MainUiState(hasApiKey = true, microphoneGranted = true, accessibilityEnabled = true),
                    dictation = DictationState(), scrollState = rememberScrollState(), maximumDisplayRefreshRate = 0f,
                    onHistory = {}, onApiKey = {}, onMicrophone = {}, onAccessibility = {}, onAppFilter = {},
                    onHardwareButton = {}, onOverlayButton = {}, onPostProcessing = {}, onAgent = {}, viewModel = model,
                )
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        val screen: View = activity.window.decorView
        val displayWidth = screen.width
        val displayHeight = screen.height
        val bitmap = Bitmap.createBitmap(displayWidth, displayHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        screen.draw(canvas)

        MenuScrimView(activity) {}.drawAt(canvas, 0, 0, displayWidth, displayHeight)

        val items = menu.visible(MenuContext.withoutField(agentAvailable = true))
        val density = activity.resources.displayMetrics.density
        val layout = OverlayMotion.standaloneMenuWindowLayout(displayWidth, displayHeight, density, items.size)
        val view = DictationOverlayMenuView(activity, onAction = { _, _ -> }, onPrompt = {})
        view.setItems(items)
        view.drawAt(canvas, layout.x, displayHeight - layout.offsetY - layout.height, layout.width, layout.height)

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
