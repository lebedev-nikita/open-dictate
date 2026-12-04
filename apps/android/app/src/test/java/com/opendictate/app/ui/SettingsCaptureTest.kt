package com.opendictate.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import com.opendictate.app.R
import com.opendictate.app.model.AppFilter
import com.opendictate.app.model.AppTheme
import com.opendictate.app.model.ButtonAction
import com.opendictate.app.model.LogButtonSignature
import com.opendictate.app.model.ButtonBindings
import com.opendictate.app.model.ButtonGesture
import com.opendictate.app.model.DictationKeys
import com.opendictate.app.model.MenuAction
import com.opendictate.app.model.MenuItem
import com.opendictate.app.model.OverlayMenu
import com.opendictate.app.model.PhoneButton
import com.opendictate.app.scenario.FakeAndroidKeyStore
import com.opendictate.app.service.DictationState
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
import org.robolectric.shadows.ShadowChoreographer

/**
 * Pictures of the settings screens, drawn on the JVM for review without a phone. Set
 * `OPENDICTATE_VIEW_CAPTURES` to a directory and run this test: every screen and state below is
 * written there in English and Russian. Without the variable the test does nothing.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsCaptureTest {
    private val directory = System.getenv("OPENDICTATE_VIEW_CAPTURES")?.takeIf(String::isNotBlank)?.let(::File)

    private val configured = MainUiState(
        hasApiKey = true, microphoneGranted = true, accessibilityEnabled = true, buttonBindings = ButtonBindings()
            .bind(ButtonAction.VOICE_EDIT, PhoneButton.Key(DictationKeys.VOLUME_DOWN), ButtonGesture.HOLD),
    )

    @Before fun requireDirectory() {
        assumeTrue("OPENDICTATE_VIEW_CAPTURES is not set", directory != null)
        FakeAndroidKeyStore.install()
    }

    /** The theme of the screens being drawn; dark pictures end in `-dark`. */
    private var theme = AppTheme.LIGHT

    @Test fun settingsScreens() {
        for (language in listOf("en", "ru")) for (theme in listOf(AppTheme.LIGHT, AppTheme.DARK)) {
            this.theme = theme
            capture(language, "settings-new", 1750) { model -> Settings(MainUiState(), model) }
            capture(language, "settings-configured", 1500) { model -> Settings(configured, model) }
            capture(language, "settings-advanced", 2000) { model -> Settings(configured, model, advancedOpen = true) }
            val query = if (language == "ru") "меню" else "menu"
            capture(language, "settings-search", 900) { model -> Settings(configured, model, query) }
            capture(language, "settings-search-empty", 400) { model -> Settings(configured, model, "zzzz") }
            // From Android 12 the settings offer glass; while battery saver has the blur off, they say the glass is opaque.
            capture(language, "settings-glass-on", 1500) { model ->
                Settings(configured.copy(liquidGlass = true), model, glassSupport = GlassSupport.TRANSLUCENT)
            }
            capture(language, "settings-glass-without-blur", 1500) { model ->
                Settings(configured.copy(liquidGlass = true), model, glassSupport = GlassSupport.OPAQUE)
            }
            capture(language, "settings-before-android-12", 1500) { model -> Settings(configured, model, glassSupport = GlassSupport.NONE) }
            // Without the overlay's windows, which need a phone: the screen draws the sample itself.
            for (transparency in listOf(0, 50, 100)) capture(language, "glass-transparency-$transparency", 560) {
                GlassTransparencyScreen(transparency, configured.dictationButtonAppearance, onChange = {}, onBack = {},
                    sampleHost = GlassSampleHost.None)
            }
            capture(language, "overlay-button", 520) {
                OverlayButtonScreen(visible = true, appearance = configured.dictationButtonAppearance, onBack = {},
                    onVisibleChange = {}, onAppearanceChange = {})
            }
            capture(language, "overlay-button-hidden-in-apps", 520) {
                OverlayButtonScreen(visible = false, appearance = configured.dictationButtonAppearance, onBack = {},
                    onVisibleChange = {}, onAppearanceChange = {},
                    appFilter = AppFilter(excludedPackages = setOf("org.telegram.messenger")))
            }
            val customMenu = OverlayMenu().remove(MenuAction.PASTE_LAST.id)
                .savePrompt("polite", "Вежливее", "Сделай текст вежливее, сохрани смысл и язык")
                .savePrompt("short", "Короче", "Сократи текст вдвое, сохрани главное")
            capture(language, "overlay-menu-default", 900) { Menu(OverlayMenu(), hasTextModel = true) }
            capture(language, "overlay-menu-custom", 1000) { Menu(customMenu, hasTextModel = true) }
            capture(language, "overlay-menu-empty", 700) { Menu(OverlayMenu(emptyList()), hasTextModel = false) }
            capture(language, "overlay-menu-prompt-new", 520) { Sheet { MenuPromptEditor(null, { _, _ -> }, null, {}) } }
            capture(language, "overlay-menu-prompt-edit", 560) {
                val prompt = customMenu.items.first { it.key == "prompt:polite" } as MenuItem.Prompt
                Sheet { MenuPromptEditor(prompt, { _, _ -> }, {}, {}) }
            }
            capture(language, "post-processing", 460) {
                PostProcessingScreen(configured.postProcessing, emptySet(), onChange = {}, onBack = {})
            }
            capture(language, "phone-buttons", 600) {
                HardwareButtonScreen(configured, onBack = {}, onBind = { _, _, _ -> }, onUnbind = {},
                    onRenameLogButton = { _, _ -> }, onRemoveButton = {})
            }
            capture(language, "phone-buttons-double-press", 760) {
                val doublePress = configured.copy(doublePressWindowMs = 800, buttonBindings = configured.buttonBindings
                    .bind(ButtonAction.DICTATION, PhoneButton.AccessibilityShortcut, ButtonGesture.PRESS)
                    .bind(ButtonAction.ALTERNATE_DICTATION, PhoneButton.AccessibilityShortcut, ButtonGesture.DOUBLE_PRESS))
                HardwareButtonScreen(doublePress, onBack = {}, onBind = { _, _, _ -> }, onUnbind = {},
                    onRenameLogButton = { _, _ -> }, onRemoveButton = {})
            }
            // The sheet's content without its window, which the JVM cannot draw.
            val shortcut = configured.buttonBindings.bind(ButtonAction.VOICE_EDIT, PhoneButton.AccessibilityShortcut, ButtonGesture.PRESS)
            capture(language, "binding-shortcut-off", 640) { Binding(configured) }
            capture(language, "binding-shortcut-on", 640) { Binding(configured.copy(accessibilityShortcutEnabled = true)) }
            capture(language, "binding-shortcut-chosen", 760) {
                Binding(configured.copy(buttonBindings = shortcut, accessibilityShortcutEnabled = true))
            }
            capture(language, "binding-shortcut-chosen-off", 800) { Binding(configured.copy(buttonBindings = shortcut)) }
            capture(language, "binding-fingerprint", 700) {
                Binding(configured.copy(fingerprintSwipes = true, accessibilityShortcutEnabled = true))
            }
            val plusKey = PhoneButton.Log(LogButtonSignature("PlusKey", "pressed", releaseLogged = true))
            val menu = configured.copy(logButtonPermitted = true, buttonBindings = configured.buttonBindings
                .bind(ButtonAction.DICTATION, plusKey, ButtonGesture.PRESS)
                .bind(ButtonAction.MENU, plusKey, ButtonGesture.DOUBLE_PRESS))
            capture(language, "phone-buttons-menu", 680) {
                HardwareButtonScreen(menu, onBack = {}, onBind = { _, _, _ -> }, onUnbind = {},
                    onRenameLogButton = { _, _ -> }, onRemoveButton = {})
            }
            capture(language, "binding-menu", 760) { Binding(menu, ButtonAction.MENU) }
            capture(language, "shortcut-setup", 520) { Sheet { AccessibilityShortcutSetup(onDismiss = {}) } }
            capture(language, "button-bind", 300) { Sheet { Bind() } }
            capture(language, "hidden-button-setup", 720) { Sheet { HiddenButtonSetup(onDismiss = {}) } }
            capture(language, "button-appearance", 560) {
                Sheet { DictationButtonAppearanceContent(configured.dictationButtonAppearance, onChange = {}, onDismiss = {}) }
            }
            capture(language, "gestures", 640) { Sheet { GesturesContent(onDismiss = {}) } }
        }
    }

    @Composable private fun Menu(menu: OverlayMenu, hasTextModel: Boolean) = OverlayMenuScreen(menu,
        primaryPostProcessing = false, hasTextModel = hasTextModel, onBack = {}, onAdd = {},
        onRemove = {}, onMove = { _, _ -> }, onSavePrompt = { _, _, _ -> })

    @Composable private fun Binding(state: MainUiState, action: ButtonAction = ButtonAction.VOICE_EDIT) = Sheet {
        ActionBinding(action, stringResource(action.labelRes(postProcessingEnabled = false)), state,
            onBind = { _, _ -> }, onUnbind = {}, onDismiss = {})
    }

    @Composable private fun Bind() = ButtonBind(accessibilityEnabled = true, logPermitted = false,
        bindings = configured.buttonBindings, actionNames = emptyMap(), doublePressWindowMs = configured.doublePressWindowMs,
        onBound = {}, onHiddenButtonSetup = {}, onDismiss = {})

    /** A sheet's surface, which also gives its text the theme's color as [ModalBottomSheet][androidx.compose.material3.ModalBottomSheet] does. */
    @Composable private fun Sheet(content: @Composable () -> Unit) =
        Surface(Modifier.fillMaxSize(), color = SettingsSurface) { Box(Modifier.padding(top = 24.dp)) { content() } }

    @Composable private fun Settings(state: MainUiState, model: MainViewModel, query: String = "", advancedOpen: Boolean = false,
                                     glassSupport: GlassSupport = GlassSupport.TRANSLUCENT) = SettingsScreen(
        state = state, dictation = DictationState(), scrollState = rememberScrollState(), maximumDisplayRefreshRate = 0f,
        onHistory = {}, onApiKey = {}, onMicrophone = {}, onAccessibility = {}, onAppFilter = {}, onHardwareButton = {},
        onOverlayButton = {}, onPostProcessing = {}, viewModel = model, searchQuery = query, advancedOpen = advancedOpen,
        glassSupport = glassSupport)

    /**
     * Draws [content] on a phone-wide screen tall enough to show the whole list without scrolling.
     * A screen with a progress ring never comes to rest, so each one is drawn after a few frames.
     */
    private fun capture(language: String, name: String, heightDp: Int, content: @Composable (MainViewModel) -> Unit) {
        RuntimeEnvironment.setQualifiers("$language-w412dp-h${heightDp}dp-xhdpi")
        ShadowChoreographer.setPaused(true)
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val model = ViewModelProvider(activity)[MainViewModel::class.java]
        // The app's Scaffold paints the page; screens drawn here without it get the same canvas.
        activity.setContent {
            OpenDictateTheme(theme) { Surface(Modifier.fillMaxSize(), color = SettingsCanvas) { content(model) } }
        }
        repeat(FRAMES) { shadowOf(Looper.getMainLooper()).idleFor(ShadowChoreographer.getFrameDelay()) }
        val view: View = activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val file = File(requireNotNull(directory).apply { mkdirs() }, "$language-$name${if (theme == AppTheme.DARK) "-dark" else ""}.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        controller.pause().stop().destroy()
    }

    private companion object {
        const val FRAMES = 4
    }
}
