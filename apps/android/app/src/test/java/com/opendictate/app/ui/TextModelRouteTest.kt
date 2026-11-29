package com.opendictate.app.ui

import com.opendictate.app.model.TextApi
import com.opendictate.app.network.TextRoute
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The settings name the route the text model's requests really take. */
class TextModelRouteTest {
    private val own = TextApi(enabled = true, baseUrl = "https://llm.example.com/v1", model = "local-model")

    @Test fun `own text api wins over the plan and the key`() {
        assertTrue(MainUiState(hasApiKey = true, textApi = own).textRoute(chatGPTConnected = true) is TextRoute.Own)
        assertTrue(MainUiState(textApi = own).textRoute(chatGPTConnected = false) is TextRoute.Own)
    }

    @Test fun `a connected plan is used before the key`() {
        assertTrue(MainUiState(hasApiKey = true).textRoute(chatGPTConnected = true) is TextRoute.ChatGPT)
        assertTrue(MainUiState(hasApiKey = true).textRoute(chatGPTConnected = false) is TextRoute.OpenAiKey)
    }

    @Test fun `an own api that is off leaves the key`() {
        assertTrue(MainUiState(hasApiKey = true, textApi = own.copy(enabled = false)).textRoute(chatGPTConnected = false) is TextRoute.OpenAiKey)
    }

    @Test fun `no key and no own api leave no text model`() {
        assertNull(MainUiState().textRoute(chatGPTConnected = false))
        // The plan needs the key saved first, as its switch says.
        assertNull(MainUiState().textRoute(chatGPTConnected = true))
    }
}
