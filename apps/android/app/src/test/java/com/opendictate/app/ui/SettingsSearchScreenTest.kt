package com.opendictate.app.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelProvider
import com.opendictate.app.R
import com.opendictate.app.model.AppTheme
import com.opendictate.app.model.ButtonAction
import com.opendictate.app.model.ButtonBindings
import com.opendictate.app.model.ButtonGesture
import com.opendictate.app.model.PhoneButton
import com.opendictate.app.model.TranscriptionModel
import com.opendictate.app.scenario.FakeAndroidKeyStore
import com.opendictate.app.service.DictationState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What the search above the settings finds and where a found setting takes the user. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-w412dp-h900dp-xhdpi")
class SettingsSearchScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private var query by mutableStateOf("")
    private val scroll = ScrollState(0)
    private var advancedOpen by mutableStateOf(false)
    private val opened = mutableListOf<String>()

    @Before fun installKeyStore() = FakeAndroidKeyStore.install()

    private fun show(state: MainUiState = MainUiState(hasApiKey = true, microphoneGranted = true, accessibilityEnabled = true)) {
        val model = ViewModelProvider(compose.activity)[MainViewModel::class.java]
        compose.setContent {
            OpenDictateTheme(AppTheme.LIGHT) {
                SettingsScreen(state = state, dictation = DictationState(), scrollState = scroll, maximumDisplayRefreshRate = 0f,
                    onHistory = { opened += "history" }, onApiKey = { opened += "key" }, onMicrophone = {}, onAccessibility = {},
                    onAppFilter = { opened += "apps" }, onHardwareButton = { opened += "buttons" },
                    onOverlayButton = { opened += "overlay" }, onOverlayMenu = { opened += "menu" },
                    onGlassTransparency = { opened += "transparency" }, onPostProcessing = { opened += "post-processing" },
                    viewModel = model, searchQuery = query, onSearchQueryChange = { query = it },
                    advancedOpen = advancedOpen, onAdvancedOpenChange = { advancedOpen = it })
            }
        }
    }

    private fun text(id: Int) = compose.onNodeWithText(compose.activity.getString(id))
    private fun type(words: String) = compose.onNode(hasSetTextAction() and
        hasContentDescription(compose.activity.getString(R.string.settings_search_placeholder))).performTextInput(words)

    @Test fun `a setting on another screen is found by its name and opens that screen`() {
        show(MainUiState(hasApiKey = true, model = TranscriptionModel.ACCURATE))
        type("punctuation")

        text(R.string.postprocessing_punctuation).assertIsDisplayed()
        compose.onNodeWithText("Text processing › Post-processing").assertIsDisplayed()
        text(R.string.settings_text_processing).assertDoesNotExist()

        text(R.string.postprocessing_punctuation).performClick()
        assertEquals(listOf("post-processing"), opened)
        // The results stay for the user's return from that screen.
        assertEquals("punctuation", query)
    }

    @Test fun `post-processing is found in the on-device mode`() {
        show(MainUiState(hasApiKey = true, model = TranscriptionModel.ON_DEVICE))
        type("punctuation")
        text(R.string.postprocessing_punctuation).assertIsDisplayed()
    }

    @Test fun `post-processing is not found in the Live mode, which has no final pass`() {
        show(MainUiState(hasApiKey = true, model = TranscriptionModel.LIVE))
        type("punctuation")
        text(R.string.postprocessing_punctuation).assertDoesNotExist()
    }

    @Test fun `a setting is found by a word its row does not show`() {
        show()
        type("volume")

        text(R.string.dictation_key_title).performClick()
        assertEquals(listOf("buttons"), opened)
    }

    @Test fun `the apps the button is hidden in are found under the button and open their own screen`() {
        show()
        type("exclude")

        compose.onNodeWithText("Button and menu › Button above the keyboard").assertIsDisplayed()
        text(R.string.app_filter_title).performClick()
        assertEquals(listOf("apps"), opened)
    }

    @Test fun `Liquid Glass is found on this screen, beside the button and the menu it applies to`() {
        show()
        text(R.string.app_filter_title).assertDoesNotExist()
        type("glass")
        text(R.string.liquid_glass_title).performClick()
        compose.waitForIdle()

        assertEquals("", query)
        assertEquals(emptyList<String>(), opened)
        text(R.string.liquid_glass_title).assertIsDisplayed()
    }

    @Test fun `the glass's transparency is offered only while Liquid Glass is on`() {
        show()
        text(R.string.glass_transparency_title).assertDoesNotExist()
        type("transparency")
        text(R.string.glass_transparency_title).assertDoesNotExist()
    }

    @Test fun `the glass's transparency opens from its row beside Liquid Glass`() {
        show(MainUiState(hasApiKey = true, microphoneGranted = true, accessibilityEnabled = true, liquidGlass = true, glassTransparency = 70))
        text(R.string.glass_transparency_title).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("70%").assertIsDisplayed()
        text(R.string.glass_transparency_title).performClick()
        assertEquals(listOf("transparency"), opened)
    }

    @Test fun `a setting on this screen closes the search and scrolls to it`() {
        show()
        type("plan")
        compose.onNodeWithText("ChatGPT").performClick()
        compose.waitForIdle()

        assertEquals("", query)
        assertTrue("the list scrolled to ChatGPT", scroll.value > 0)
        text(R.string.settings_dictation).assertExists()
    }

    @Test fun `the settings few users need stay folded under Advanced until it is opened`() {
        show()
        text(R.string.floating_button_title).assertExists()
        text(R.string.dictation_key_title).assertDoesNotExist()
        text(R.string.external_dictation_title).assertDoesNotExist()
        text(R.string.settings_refresh_models).assertDoesNotExist()

        text(R.string.advanced_settings_title).performScrollTo().performClick()

        text(R.string.dictation_key_title).performScrollTo().assertIsDisplayed()
        text(R.string.external_dictation_title).assertExists()
        text(R.string.settings_refresh_models).assertExists()
    }

    @Test fun `a setting found under Advanced opens it and scrolls to the setting`() {
        show()
        type("automate")
        text(R.string.external_dictation_title).performClick()
        compose.waitForIdle()

        assertEquals("", query)
        assertTrue("Advanced opened", advancedOpen)
        text(R.string.external_dictation_title).assertIsDisplayed()
    }

    @Test fun `voice editing is found in the actions menu and opens it`() {
        show()
        type("voice editing")

        compose.onNodeWithText("Button and menu › Actions menu").assertIsDisplayed()
        text(R.string.overlay_edit_text).performClick()
        assertEquals(listOf("menu"), opened)
    }

    @Test fun `the double press interval is found once a double press is bound`() {
        show(MainUiState(buttonBindings = ButtonBindings()
            .bind(ButtonAction.DICTATION, PhoneButton.AccessibilityShortcut, ButtonGesture.DOUBLE_PRESS)))
        type("interval")

        text(R.string.double_press_window_title).performClick()
        assertEquals(listOf("buttons"), opened)
    }

    @Test fun `the double press interval stays hidden without a double press`() {
        show()
        type("interval")

        text(R.string.settings_search_empty).assertIsDisplayed()
    }

    @Test fun `a query that matches nothing says so`() {
        show()
        type("zzzz")

        text(R.string.settings_search_empty).assertIsDisplayed()
    }

    @Test fun `post-processing is found only where the screen offers it`() {
        show(MainUiState(hasApiKey = true, model = TranscriptionModel.LIVE))
        type("punctuation")

        text(R.string.settings_search_empty).assertIsDisplayed()
    }

    @Test fun `clearing the search brings the settings back`() {
        show()
        type("key")
        compose.onNode(hasContentDescription(compose.activity.getString(R.string.settings_search_clear))).performClick()

        assertEquals("", query)
        text(R.string.settings_dictation).assertExists()
    }
}
