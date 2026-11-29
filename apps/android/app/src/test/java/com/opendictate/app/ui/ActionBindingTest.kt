package com.opendictate.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.opendictate.app.R
import com.opendictate.app.model.AppTheme
import com.opendictate.app.model.ButtonAction
import com.opendictate.app.model.ButtonBindings
import com.opendictate.app.model.ButtonGesture
import com.opendictate.app.model.DictationKeys
import com.opendictate.app.model.PhoneButton
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What the sheet that binds an action lets the user choose among Android's own triggers: only the
 * ones that work on this phone, and the accessibility shortcut only once it is on in Android.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h900dp-xhdpi")
class ActionBindingTest {
    @get:Rule val compose = createComposeRule()
    private val volumeDown = PhoneButton.Key(DictationKeys.VOLUME_DOWN)
    private var state by mutableStateOf(MainUiState(
        buttonBindings = ButtonBindings().bind(ButtonAction.DICTATION, volumeDown, ButtonGesture.HOLD)))
    private val bound = mutableListOf<Pair<PhoneButton, ButtonGesture>>()

    @Test fun `the accessibility shortcut that is off opens its setup and is chosen once it is on`() {
        show(ButtonAction.AGENT_COMMAND)
        text(R.string.accessibility_shortcut_off).assertIsDisplayed()

        text(R.string.phone_button_accessibility_shortcut).performClick()

        assertEquals(emptyList<Pair<PhoneButton, ButtonGesture>>(), bound)
        text(R.string.accessibility_shortcut_step_choose).assertIsDisplayed()
        text(R.string.accessibility_shortcut_setup_open).assertIsDisplayed()

        // The user turns the shortcut on in Android's settings and returns.
        state = state.copy(accessibilityShortcutEnabled = true)
        compose.waitForIdle()

        assertEquals(listOf(PhoneButton.AccessibilityShortcut to ButtonGesture.PRESS), bound)
        text(R.string.accessibility_shortcut_step_choose).assertDoesNotExist()
        text(R.string.accessibility_shortcut_kinds).assertIsDisplayed()
    }

    @Test fun `the accessibility shortcut that is on is chosen at once`() {
        state = state.copy(accessibilityShortcutEnabled = true)
        show(ButtonAction.AGENT_COMMAND)

        text(R.string.phone_button_accessibility_shortcut).performClick()

        assertEquals(listOf(PhoneButton.AccessibilityShortcut to ButtonGesture.PRESS), bound)
        text(R.string.accessibility_shortcut_step_choose).assertDoesNotExist()
    }

    @Test fun `a shortcut turned on after its setup was closed is left for the user to choose`() {
        show(ButtonAction.AGENT_COMMAND)
        text(R.string.phone_button_accessibility_shortcut).performClick()
        text(R.string.action_cancel).performClick()

        state = state.copy(accessibilityShortcutEnabled = true)
        compose.waitForIdle()

        assertEquals(emptyList<Pair<PhoneButton, ButtonGesture>>(), bound)
    }

    @Test fun `a chosen shortcut that was turned off says so and offers its setup`() {
        state = state.copy(buttonBindings = state.buttonBindings
            .bind(ButtonAction.AGENT_COMMAND, PhoneButton.AccessibilityShortcut, ButtonGesture.DOUBLE_PRESS))
        show(ButtonAction.AGENT_COMMAND)
        text(R.string.accessibility_shortcut_off).assertIsDisplayed()

        text(R.string.accessibility_shortcut_setup_how).performScrollTo().performClick()

        text(R.string.accessibility_shortcut_step_choose).assertIsDisplayed()
    }

    @Test fun `the fingerprint sensor is offered only where it reports swipes`() {
        show(ButtonAction.AGENT_COMMAND)
        text(R.string.phone_button_fingerprint).assertDoesNotExist()

        state = state.copy(fingerprintSwipes = true)
        text(R.string.phone_button_fingerprint).performClick()

        assertEquals(listOf(PhoneButton.FingerprintSensor to ButtonGesture.SWIPE_DOWN), bound)
    }

    @Test fun `a sensor bound on another phone stays only on its action, marked as unable to swipe`() {
        state = state.copy(buttonBindings = state.buttonBindings
            .bind(ButtonAction.VOICE_EDIT, PhoneButton.FingerprintSensor, ButtonGesture.SWIPE_UP))
        show(ButtonAction.VOICE_EDIT)
        text(R.string.phone_button_fingerprint).assertIsDisplayed()
        text(R.string.fingerprint_gestures_unavailable).performScrollTo().assertIsDisplayed()
    }

    private fun show(action: ButtonAction) = compose.setContent {
        OpenDictateTheme(AppTheme.LIGHT) {
            ActionBinding(action, "", state, commandsAvailable = true,
                onBind = { button, gesture ->
                    bound += button to gesture
                    state = state.copy(buttonBindings = state.buttonBindings.bind(action, button, gesture))
                },
                onUnbind = {}, onAgent = {}, onDismiss = {})
        }
    }

    private fun text(id: Int) =
        compose.onNodeWithText(ApplicationProvider.getApplicationContext<android.content.Context>().getString(id))
}
