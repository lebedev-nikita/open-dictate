package com.opendictate.app.ui

import android.app.UiAutomation
import android.graphics.Bitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.opendictate.app.R
import com.opendictate.app.model.AppTheme
import com.opendictate.app.model.ButtonAction
import com.opendictate.app.model.ButtonBindings
import com.opendictate.app.model.ButtonGesture
import com.opendictate.app.model.McpServer
import com.opendictate.app.model.McpTool
import com.opendictate.app.model.PhoneButton
import com.opendictate.app.service.SystemTriggers
import java.io.File
import org.junit.After
import org.junit.Rule
import org.junit.Test

/**
 * Android's own triggers on the phone buttons screen, the accessibility shortcut and fingerprint
 * swipes, and the agent's ways to start a command on its screen. With `systemTriggersCaptures` set, screenshots of
 * each state go to that directory under the app's cache, named by the app's language; run once per
 * language after `adb shell cmd locale set-app-locales <package> --locales ru`.
 */
class SystemTriggersScreenTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val captures = InstrumentationRegistry.getArguments().getString("systemTriggersCaptures")
    private val language = instrumentation.targetContext.resources.configuration.locales[0].language

    private val bindings = ButtonBindings()
        .bind(ButtonAction.AGENT_COMMAND, PhoneButton.AccessibilityShortcut, ButtonGesture.PRESS)
        .bind(ButtonAction.DICTATION, PhoneButton.FingerprintSensor, ButtonGesture.SWIPE_DOWN)
        .bind(ButtonAction.VOICE_EDIT, PhoneButton.Key(com.opendictate.app.model.DictationKeys.VOLUME_DOWN), ButtonGesture.HOLD)
    private val server = McpServer("server", "Tasks", "https://tasks.example/mcp",
        tools = listOf(McpTool("add_task", "Adds a task", "{}")), enabledTools = setOf("add_task"))

    @After fun resetAvailability() {
        SystemTriggers.fingerprintAvailable.value = null
    }

    @Test fun systemTriggersAreOfferedAndExplainedInBothLanguages() {
        render(MainUiState(buttonBindings = bindings, mcpServers = listOf(server), fingerprintSwipes = true))
        capture("$language-phone-buttons")

        // Bound, but turned off in Android since: the sheet says so and leads to the steps.
        text(R.string.button_action_agent_command).performClick()
        text(R.string.accessibility_shortcut_off).assertIsDisplayed()
        text(R.string.accessibility_shortcut_setup_hint).assertIsDisplayed()
        capture("$language-agent-accessibility-shortcut")

        text(R.string.accessibility_shortcut_setup_how).performScrollTo().performClick()
        text(R.string.accessibility_shortcut_step_choose).assertIsDisplayed()
        text(R.string.accessibility_shortcut_setup_open).assertIsDisplayed()
        capture("$language-accessibility-shortcut-setup")
    }

    @Test fun theAgentScreenListsEveryWayToStartACommandAndBindsItsButton() {
        val state = MainUiState(hasApiKey = true, buttonBindings = bindings, mcpServers = listOf(server), fingerprintSwipes = true)
        compose.setContent {
            OpenDictateTheme(AppTheme.LIGHT) {
                AgentScreen(state, onBack = {}, onSave = { _, _, _ -> }, onDelete = {}, onSignIn = {}, onRefresh = {},
                    onToolEnabled = { _, _, _ -> }, onAllToolsEnabled = { _, _ -> }, onTryCommand = {}, onAgentModel = {},
                    onBind = { _, _ -> }, onUnbind = {}, onApiKey = {})
            }
        }
        text(R.string.agent_triggers_title).performScrollTo().assertIsDisplayed()
        text(R.string.quick_tile_title).performScrollTo().assertIsDisplayed()
        text(R.string.assistant_not_chosen).performScrollTo().assertIsDisplayed()
        text(R.string.agent_shortcut_title).performScrollTo().assertIsDisplayed()
        capture("$language-agent-triggers")

        // The row opens the same sheet as the phone buttons screen.
        text(R.string.agent_trigger_button).performScrollTo().performClick()
        text(R.string.accessibility_shortcut_setup_hint).assertIsDisplayed()
        capture("$language-agent-button")
    }

    @Test fun fingerprintSwipesShowTheirGesturesAndLimits() {
        SystemTriggers.fingerprintAvailable.value = false
        render(MainUiState(buttonBindings = bindings, mcpServers = listOf(server), fingerprintSwipes = true,
            accessibilityShortcutEnabled = true, isAssistant = true))
        text(R.string.button_action_dictation).performClick()
        text(R.string.button_gesture_swipe_right).assertIsDisplayed()
        text(R.string.fingerprint_gestures_unavailable).assertIsDisplayed()
        text(R.string.fingerprint_gestures_system).assertIsDisplayed()
        text(R.string.button_gesture_swipe_hint).assertIsDisplayed()
        capture("$language-dictation-fingerprint")
    }

    private fun render(state: MainUiState) {
        compose.setContent {
            OpenDictateTheme(AppTheme.LIGHT) {
                HardwareButtonScreen(state, onBack = {}, onBind = { _, _, _ -> }, onUnbind = {},
                    onRenameLogButton = { _, _ -> }, onRemoveButton = {}, onAgent = {})
            }
        }
    }

    private fun text(id: Int) = compose.onNodeWithText(instrumentation.targetContext.getString(id))

    private fun capture(name: String) {
        val directory = captures ?: return
        compose.waitForIdle()
        // Let the sheet finish entering before recording it.
        android.os.SystemClock.sleep(600)
        val screenshot = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).takeScreenshot()
        val folder = File(instrumentation.targetContext.cacheDir, directory).apply { mkdirs() }
        File(folder, "$name.png").outputStream().use { screenshot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        screenshot.recycle()
    }
}
