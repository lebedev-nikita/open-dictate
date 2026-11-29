package com.opendictate.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModelProvider
import com.opendictate.app.model.AppTheme
import com.opendictate.app.model.ButtonAction
import com.opendictate.app.model.ButtonBindings
import com.opendictate.app.model.ButtonGesture
import com.opendictate.app.model.DictationKeys
import com.opendictate.app.model.McpServer
import com.opendictate.app.model.McpTool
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
            capture(language, "settings-new", 2100) { model -> Settings(MainUiState(), model) }
            capture(language, "settings-configured", 2100) { model -> Settings(configured, model) }
            capture(language, "agent-empty", 900) { Agent(MainUiState(hasApiKey = true)) }
            capture(language, "agent-configured", 1700) { Agent(configured) }
            capture(language, "overlay-button", 700) {
                OverlayButtonScreen(visible = true, appearance = configured.dictationButtonAppearance, onBack = {},
                    onVisibleChange = {}, onAppearanceChange = {})
            }
            capture(language, "post-processing", 700) {
                PostProcessingScreen(configured.postProcessing, emptySet(), onChange = {}, onBack = {})
            }
            capture(language, "phone-buttons", 900) {
                HardwareButtonScreen(configured, onBack = {}, onBind = { _, _, _ -> }, onUnbind = {},
                    onRenameLogButton = { _, _ -> }, onRemoveButton = {}, onAgent = {})
            }
        }
    }

    @Composable private fun Settings(state: MainUiState, model: MainViewModel) = SettingsScreen(
        state = state, dictation = DictationState(), scrollState = rememberScrollState(), maximumDisplayRefreshRate = 0f,
        onHistory = {}, onApiKey = {}, onMicrophone = {}, onAccessibility = {}, onAppFilter = {}, onHardwareButton = {},
        onOverlayButton = {}, onPostProcessing = {}, onAgent = {}, viewModel = model)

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
