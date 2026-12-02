package com.opendictate.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import com.opendictate.app.R
import com.opendictate.app.model.AppTheme
import com.opendictate.app.model.ButtonAction
import com.opendictate.app.model.LogButtonSignature
import com.opendictate.app.model.ButtonBindings
import com.opendictate.app.model.ButtonGesture
import com.opendictate.app.model.DictationKeys
import com.opendictate.app.model.McpServer
import com.opendictate.app.model.McpTool
import com.opendictate.app.model.MenuAction
import com.opendictate.app.model.MenuItem
import com.opendictate.app.model.MenuPlacement
import com.opendictate.app.model.OverlayMenu
import com.opendictate.app.model.PromptKind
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

/**
 * Pictures of the settings screens, drawn on the JVM for review without a phone. Set
 * `OPENDICTATE_VIEW_CAPTURES` to a directory and run this test: every screen and state below is
 * written there in English and Russian. Without the variable the test does nothing.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsCaptureTest {
    private val directory = System.getenv("OPENDICTATE_VIEW_CAPTURES")?.takeIf(String::isNotBlank)?.let(::File)

    private val server = McpServer("tasks", "Todoist", "https://ai.todoist.net/mcp",
        tools = listOf(McpTool("add_task", "Adds a task", "{}")), enabledTools = setOf("add_task"))
    private val configured = MainUiState(
        hasApiKey = true, microphoneGranted = true, accessibilityEnabled = true, mcpServers = listOf(server),
        mcpSignedIn = setOf(server.id), buttonBindings = ButtonBindings()
            .bind(ButtonAction.AGENT_COMMAND, PhoneButton.Key(DictationKeys.VOLUME_DOWN), ButtonGesture.HOLD),
    )

    @Before fun requireDirectory() {
        assumeTrue("OPENDICTATE_VIEW_CAPTURES is not set", directory != null)
        FakeAndroidKeyStore.install()
    }

    @Test fun settingsScreens() {
        for (language in listOf("en", "ru")) {
            capture(language, "settings-new", 2050) { model -> Settings(MainUiState(), model) }
            capture(language, "settings-configured", 1950) { model -> Settings(configured, model) }
            val query = if (language == "ru") "меню" else "menu"
            capture(language, "settings-search", 900) { model -> Settings(configured, model, query) }
            capture(language, "settings-search-empty", 400) { model -> Settings(configured, model, "zzzz") }
            capture(language, "agent-empty", 560) { Agent(MainUiState(hasApiKey = true)) }
            capture(language, "agent-configured", 1380) { Agent(configured) }
            capture(language, "overlay-button", 420) {
                OverlayButtonScreen(visible = true, appearance = configured.dictationButtonAppearance, onBack = {},
                    onVisibleChange = {}, onAppearanceChange = {})
            }
            val customMenu = OverlayMenu().remove(MenuAction.PASTE_LAST.id).remove(MenuAction.AGENT_COMMAND.id)
                .savePrompt("polite", "Вежливее", "Сделай текст вежливее, сохрани смысл и язык")
                .savePrompt("shopping", "В покупки", "Добавь это в список покупок", PromptKind.AGENT)
                .place("prompt:shopping", MenuPlacement.ANYWHERE)
                .savePrompt("lights", "Свет", "Включи свет в гостиной", PromptKind.AGENT)
            capture(language, "overlay-menu-default", 900) { Menu(OverlayMenu(), hasTextModel = true) }
            capture(language, "overlay-menu-custom", 1000) { Menu(customMenu, hasTextModel = true) }
            capture(language, "overlay-menu-empty", 700) { Menu(OverlayMenu(emptyList()), hasTextModel = false) }
            capture(language, "overlay-menu-no-agent", 1000) { Menu(customMenu, hasTextModel = true, agentAvailable = false) }
            capture(language, "overlay-menu-prompt-new", 520) { Sheet { MenuPromptEditor(null, PromptKind.TEXT, { _, _ -> }, null, {}) } }
            capture(language, "overlay-menu-prompt-edit", 560) {
                val prompt = customMenu.items.first { it.key == "prompt:polite" } as MenuItem.Prompt
                Sheet { MenuPromptEditor(prompt, prompt.kind, { _, _ -> }, {}, {}) }
            }
            capture(language, "overlay-menu-agent-prompt-new", 560) { Sheet { MenuPromptEditor(null, PromptKind.AGENT, { _, _ -> }, null, {}) } }
            capture(language, "overlay-menu-agent-prompt-edit", 580) {
                val prompt = customMenu.items.last() as MenuItem.Prompt
                Sheet { MenuPromptEditor(prompt, prompt.kind, { _, _ -> }, {}, {}) }
            }
            capture(language, "post-processing", 460) {
                PostProcessingScreen(configured.postProcessing, emptySet(), onChange = {}, onBack = {})
            }
            capture(language, "phone-buttons", 600) {
                HardwareButtonScreen(configured, onBack = {}, onBind = { _, _, _ -> }, onUnbind = {},
                    onRenameLogButton = { _, _ -> }, onRemoveButton = {}, onAgent = {})
            }
            capture(language, "phone-buttons-double-press", 760) {
                val doublePress = configured.copy(doublePressWindowMs = 800, buttonBindings = configured.buttonBindings
                    .bind(ButtonAction.DICTATION, PhoneButton.AccessibilityShortcut, ButtonGesture.PRESS)
                    .bind(ButtonAction.ALTERNATE_DICTATION, PhoneButton.AccessibilityShortcut, ButtonGesture.DOUBLE_PRESS))
                HardwareButtonScreen(doublePress, onBack = {}, onBind = { _, _, _ -> }, onUnbind = {},
                    onRenameLogButton = { _, _ -> }, onRemoveButton = {}, onAgent = {})
            }
            // The sheet's content without its window, which the JVM cannot draw.
            val shortcut = configured.buttonBindings.bind(ButtonAction.AGENT_COMMAND, PhoneButton.AccessibilityShortcut, ButtonGesture.PRESS)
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
                    onRenameLogButton = { _, _ -> }, onRemoveButton = {}, onAgent = {})
            }
            capture(language, "binding-menu", 760) { Binding(menu, ButtonAction.MENU) }
            capture(language, "shortcut-setup", 520) { Sheet { AccessibilityShortcutSetup(onDismiss = {}) } }
        }
    }

    @Composable private fun Menu(menu: OverlayMenu, hasTextModel: Boolean, agentAvailable: Boolean = true) = OverlayMenuScreen(menu,
        primaryPostProcessing = false, hasTextModel = hasTextModel, agentAvailable = agentAvailable, onBack = {}, onAdd = {},
        onRemove = {}, onMove = { _, _ -> }, onPlace = { _, _ -> }, onSavePrompt = { _, _, _, _ -> })

    @Composable private fun Binding(state: MainUiState, action: ButtonAction = ButtonAction.AGENT_COMMAND) = Sheet {
        ActionBinding(action, stringResource(action.labelRes(postProcessingEnabled = false)), state,
            commandsAvailable = true, onBind = { _, _ -> }, onUnbind = {}, onAgent = {}, onDismiss = {})
    }

    @Composable private fun Sheet(content: @Composable () -> Unit) =
        Box(Modifier.fillMaxSize().background(SettingsSurface).padding(top = 24.dp)) { content() }

    @Composable private fun Settings(state: MainUiState, model: MainViewModel, query: String = "") = SettingsScreen(
        state = state, dictation = DictationState(), scrollState = rememberScrollState(), maximumDisplayRefreshRate = 0f,
        onHistory = {}, onApiKey = {}, onMicrophone = {}, onAccessibility = {}, onAppFilter = {}, onHardwareButton = {},
        onOverlayButton = {}, onPostProcessing = {}, onAgent = {}, viewModel = model, searchQuery = query)

    @Composable private fun Agent(state: MainUiState) = AgentScreen(state, onBack = {}, onSave = { _, _, _ -> }, onDelete = {},
        onSignIn = {}, onRefresh = {}, onToolEnabled = { _, _, _ -> }, onAllToolsEnabled = { _, _ -> }, onTryCommand = {},
        onAgentModel = {}, onBind = { _, _ -> }, onUnbind = {}, onApiKey = {})

    /** Draws [content] on a phone-wide screen tall enough to show the whole list without scrolling. */
    private fun capture(language: String, name: String, heightDp: Int, content: @Composable (MainViewModel) -> Unit) {
        RuntimeEnvironment.setQualifiers("$language-w412dp-h${heightDp}dp-xhdpi")
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val model = ViewModelProvider(activity)[MainViewModel::class.java]
        activity.setContent { OpenDictateTheme(AppTheme.LIGHT) { content(model) } }
        shadowOf(Looper.getMainLooper()).idle()
        val view: View = activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val file = File(requireNotNull(directory).apply { mkdirs() }, "$language-$name.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        controller.pause().stop().destroy()
    }
}
