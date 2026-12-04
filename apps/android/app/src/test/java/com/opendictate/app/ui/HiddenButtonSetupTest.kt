package com.opendictate.app.ui

import android.app.Application
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.opendictate.app.R
import com.opendictate.app.model.AppTheme
import com.opendictate.app.model.ButtonBindings
import com.opendictate.app.model.DictationKeys
import com.opendictate.app.model.PhoneButton
import com.opendictate.app.service.DictationKeyCapture
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * How the user learns that a button Android hides, such as the OnePlus Plus Key, can be bound:
 * the sheet that waits for a press offers the steps that give the app log access through adb.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h900dp-xhdpi")
class HiddenButtonSetupTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val bound = mutableListOf<PhoneButton>()
    private var setupOpened = 0

    @Test fun `waiting for a press offers the steps for a button that does not respond`() {
        bind()
        text(R.string.button_bind_press_hint).assertIsDisplayed()

        text(R.string.hidden_button_setup_how).performClick()

        assertEquals(1, setupOpened)
    }

    @Test fun `with the accessibility service off the steps are not offered, since no button responds`() {
        bind(accessibilityEnabled = false)
        text(R.string.accessibility_enable_hint).assertIsDisplayed()
        text(R.string.hidden_button_setup_how).assertDoesNotExist()
    }

    @Test fun `with log access the three steps replace the offer`() {
        bind(logPermitted = true)
        text(R.string.log_button_step_press).assertIsDisplayed()
        text(R.string.hidden_button_setup_how).assertDoesNotExist()
    }

    @Test fun `no key is taken for the button while the steps are open`() {
        bind(paused = true)
        DictationKeyCapture.report(DictationKeys.VOLUME_DOWN)
        compose.waitForIdle()

        assertEquals(emptyList<PhoneButton>(), bound)
    }

    @Test fun `a key Android reports is still bound by its first press`() {
        bind()
        DictationKeyCapture.report(DictationKeys.VOLUME_DOWN)
        compose.waitForIdle()

        assertEquals(listOf<PhoneButton>(PhoneButton.Key(DictationKeys.VOLUME_DOWN)), bound)
    }

    @Test fun `the steps show the command for this app and share it`() {
        val command = "adb shell pm grant ${application.packageName} android.permission.READ_LOGS"
        compose.setContent { OpenDictateTheme(AppTheme.LIGHT) { HiddenButtonSetup(onDismiss = {}) } }
        text(R.string.hidden_button_step_debugging).assertIsDisplayed()
        compose.onNodeWithText(command).performScrollTo().assertIsDisplayed()

        text(R.string.hidden_button_setup_share).performScrollTo().performClick()

        val chooser = shadowOf(application).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        @Suppress("DEPRECATION") val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals(command, send.getStringExtra(Intent.EXTRA_TEXT))
    }

    private fun bind(accessibilityEnabled: Boolean = true, logPermitted: Boolean = false, paused: Boolean = false) = compose.setContent {
        OpenDictateTheme(AppTheme.LIGHT) {
            ButtonBind(accessibilityEnabled, logPermitted, ButtonBindings(), actionNames = emptyMap(), doublePressWindowMs = 500,
                onBound = { bound += it }, onHiddenButtonSetup = { setupOpened++ }, onDismiss = {}, paused = paused)
        }
    }

    private fun text(id: Int) = compose.onNodeWithText(application.getString(id))
}
