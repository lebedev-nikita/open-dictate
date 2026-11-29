package com.opendictate.app.ui

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import com.opendictate.app.MainActivity
import com.opendictate.app.R
import com.opendictate.app.data.SecureApiKeyStore
import org.junit.Rule
import org.junit.Test

class TextModelSettingsTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private val viewModel get() = ViewModelProvider(compose.activity)[MainViewModel::class.java]

    @Test fun oneRowNamesTheTextModelInUseOrWhatIsMissing() {
        val keys = SecureApiKeyStore(compose.activity)
        val key = keys.get()
        val needsKey = compose.activity.getString(R.string.text_model_needs_key)
        val missing = compose.activity.getString(R.string.text_model_missing_hint)
        try {
            keys.save("instrumentation-placeholder")
            compose.runOnIdle { viewModel.refreshPermissions() }
            // The row names the model with its route; GPT-6 Luna is the only text model, so it opens no menu.
            val inUse = compose.onNode(hasText("GPT-6 Luna", substring = true))
            inUse.performScrollTo().assertIsDisplayed().assertHasNoClickAction()
            compose.onNodeWithText(compose.activity.getString(R.string.text_model_active)).assertIsDisplayed()
            listOf("GPT-6 Luna Fast", "GPT-6.1 Terra", "GPT-6.2 Sol").forEach { compose.onNodeWithText(it).assertDoesNotExist() }
            compose.onAllNodesWithText(needsKey).assertCountEquals(0)
            compose.onAllNodesWithText(missing).assertCountEquals(0)

            keys.clear()
            compose.runOnIdle { viewModel.refreshPermissions() }
            compose.onAllNodes(hasText("GPT-6 Luna", substring = true)).assertCountEquals(0)
            compose.onNodeWithText(missing).performScrollTo().assertIsDisplayed()
            // Voice editing says what it needs in its own row.
            compose.onAllNodesWithText(needsKey).assertCountEquals(1)
        } finally {
            if (key.isNullOrBlank()) keys.clear() else keys.save(key)
        }
    }
}
