package com.opendictate.app.ui

import android.app.UiAutomation
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import com.opendictate.app.R
import com.opendictate.app.model.AppTheme
import com.opendictate.app.model.ButtonAction
import com.opendictate.app.model.ButtonBindings
import com.opendictate.app.model.ButtonGesture
import com.opendictate.app.model.LogButtonSignature
import com.opendictate.app.model.PhoneButton
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * A button found in the log is named and removed from the phone buttons screen. With
 * `hiddenButtonCaptures` set, screenshots go to that directory under the app's cache, named by the
 * app's language; run once per language after `adb shell cmd locale set-app-locales <package> --locales ru`.
 */
class HiddenButtonScreenTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val captures = InstrumentationRegistry.getArguments().getString("hiddenButtonCaptures")
    private val language = context.resources.configuration.locales[0].language

    private val plusKey = PhoneButton.Log(LogButtonSignature("KEYLOG_OplusKeyEventUtil", "undefined keys", releaseLogged = true))
    private val bindings = ButtonBindings()
        .bind(ButtonAction.DICTATION, plusKey, ButtonGesture.PRESS)
        .bind(ButtonAction.AGENT_COMMAND, plusKey, ButtonGesture.HOLD)

    @Test fun aHiddenButtonIsNamedFromItsRow() {
        var current by mutableStateOf(bindings)
        render { current }.also { it.onRename = { button, name -> current = current.rename(button, name) } }
        val hidden = context.getString(R.string.phone_button_hidden)
        compose.onNodeWithText(context.getString(R.string.phone_buttons_hidden_title)).performScrollTo().assertIsDisplayed()
        capture("$language-phone-buttons-hidden")

        compose.onAllNodesWithText(hidden)[0].performClick()
        compose.onNodeWithText(context.getString(R.string.phone_button_log_tag, plusKey.signature.tag)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.phone_button_remove)).assertIsDisplayed()
        capture("$language-hidden-button-dialog")

        compose.onNodeWithText(context.getString(R.string.phone_button_name_label)).performTextReplacement("Plus Key")
        compose.onNodeWithText(context.getString(R.string.action_save)).performClick()
        assertEquals("Plus Key", current.nameOf(plusKey))
        compose.onNodeWithText(context.getString(R.string.phone_button_binding, "Plus Key",
            context.getString(R.string.button_gesture_press))).assertIsDisplayed()
        compose.onNodeWithText("Plus Key").performScrollTo().assertIsDisplayed()
        capture("$language-phone-buttons-named")
    }

    @Test fun removingAHiddenButtonDropsItsActions() {
        var current by mutableStateOf(bindings)
        render { current }.also { it.onRemove = { button -> current = current.remove(button) } }
        compose.onNodeWithText(context.getString(R.string.phone_buttons_hidden_title)).performScrollTo()
        compose.onAllNodesWithText(context.getString(R.string.phone_button_hidden))[0].performClick()
        compose.onNodeWithText(context.getString(R.string.phone_button_remove)).performClick()
        assertTrue(current.bindings.isEmpty())
        compose.onNodeWithText(context.getString(R.string.phone_buttons_hidden_title)).assertDoesNotExist()
    }

    private class Callbacks {
        var onRename: (PhoneButton.Log, String) -> Unit = { _, _ -> }
        var onRemove: (PhoneButton) -> Unit = {}
    }

    private fun render(bindings: () -> ButtonBindings): Callbacks {
        val callbacks = Callbacks()
        compose.setContent {
            OpenDictateTheme(AppTheme.LIGHT) {
                HardwareButtonScreen(MainUiState(buttonBindings = bindings(), logButtonPermitted = true), onBack = {},
                    onBind = { _, _, _ -> }, onUnbind = {},
                    onRenameLogButton = { button, name -> callbacks.onRename(button, name) },
                    onRemoveButton = { callbacks.onRemove(it) }, onMcpServers = {})
            }
        }
        return callbacks
    }

    private fun capture(name: String) {
        val directory = captures ?: return
        compose.waitForIdle()
        // Let the dialog finish entering before recording it.
        android.os.SystemClock.sleep(600)
        val screenshot = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).takeScreenshot()
        val folder = File(context.cacheDir, directory).apply { mkdirs() }
        File(folder, "$name.png").outputStream().use { screenshot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        screenshot.recycle()
    }
}
