package com.opendictate.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import com.opendictate.app.R
import com.opendictate.app.model.TextApi
import com.opendictate.app.model.TextApiProtocol
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class TextApiSheetTest {
    @get:Rule val compose = createComposeRule()

    @Test fun plainHttpIsRefusedOutsideTheLocalNetworkAndSavedWithinIt() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var saved: Pair<TextApi, String?>? = null
        compose.setContent {
            OpenDictateTheme {
                TextApiSheet(TextApi(), hasKey = false, models = TextApiModelsState(models = listOf("claude-haiku-5-5")),
                    onLoadModels = { _, _ -> }, onClearModels = {}, onSave = { api, key -> saved = api to key }, onDelete = {}, onDismiss = {})
            }
        }
        val save = compose.onNodeWithText(context.getString(R.string.action_save))
        save.assertIsNotEnabled()
        compose.onNodeWithText("Anthropic").performClick()
        val address = compose.onNodeWithText(context.getString(R.string.text_api_url))
        address.performTextInput("http://example.com")
        compose.onNodeWithText(context.getString(R.string.text_api_url_cleartext)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.text_api_model)).performTextInput("claude-haiku-5-5")
        save.assertIsNotEnabled()
        address.performTextReplacement("http://cliproxy.home.arpa")
        compose.onNodeWithText(context.getString(R.string.text_api_url_hint)).assertIsDisplayed()
        save.assertIsEnabled().performClick()
        assertEquals(TextApi(true, "http://cliproxy.home.arpa/v1", TextApiProtocol.ANTHROPIC, "claude-haiku-5-5") to null, saved)
    }
}
