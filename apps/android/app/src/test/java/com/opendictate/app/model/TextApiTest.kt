package com.opendictate.app.model

import com.opendictate.app.network.postProcessingRequest
import com.opendictate.app.network.extractPostProcessingResult
import com.opendictate.app.network.extractTransformationResult
import com.opendictate.app.network.textTransformationRequest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextApiTest {
    @Test
    fun anAddressGetsV1OnlyWhenItNamesNoPath() {
        assertEquals(TextApiAddress.Parsed.Valid("https://api.anthropic.com/v1"), TextApiAddress.parse(" https://API.anthropic.com/ "))
        assertEquals(TextApiAddress.Parsed.Valid("https://api.openai.com/v1"), TextApiAddress.parse("https://api.openai.com/v1/"))
        assertEquals(TextApiAddress.Parsed.Valid("https://openrouter.ai/api/v1"), TextApiAddress.parse("https://openrouter.ai/api/v1"))
        assertEquals(TextApiAddress.Parsed.Valid("http://192.168.1.5:8317/v1"), TextApiAddress.parse("http://192.168.1.5:8317"))
        assertEquals(TextApiAddress.Parsed.Valid("http://[fd12::1]:8317/v1"), TextApiAddress.parse("http://[fd12::1]:8317"))
        assertEquals("https://api.anthropic.com/v1/messages", TextApiAddress.endpoint("https://api.anthropic.com/v1", "messages"))
    }

    @Test
    fun anAddressWithoutSchemeOrWithExtrasIsRefused() {
        listOf("", "api.openai.com", "ftp://example.com", "https://", "https://user:pass@example.com",
            "https://example.com/v1?key=1", "https://example.com/#v1", "not a url").forEach {
            assertEquals(it, TextApiAddress.Parsed.Invalid, TextApiAddress.parse(it))
        }
    }

    @Test
    fun plainHttpReachesOnlyTheLocalNetwork() {
        listOf("localhost", "127.0.0.1", "10.0.0.2", "172.16.4.1", "172.31.255.255", "192.168.0.10", "100.64.0.1",
            "100.127.1.1", "169.254.1.1", "::1", "[fd00::5]", "fe80::1", "nas", "cliproxy.home.arpa", "printer.local",
            "box.lan", "proxy.internal", "pc.tailnet-1234.ts.net", "router.home", "nas.local.").forEach {
            assertTrue(it, TextApiAddress.isLocalHost(it))
        }
        listOf("8.8.8.8", "172.32.0.1", "100.128.0.1", "192.169.0.1", "2001:db8::1", "example.com", "evil-local.com",
            "home.arpa.example.com", "api.openai.com", "1.2.3.256").forEach {
            assertFalse(it, TextApiAddress.isLocalHost(it))
        }
        assertEquals(TextApiAddress.Parsed.CleartextOutsideLocalNetwork, TextApiAddress.parse("http://example.com"))
        assertTrue(TextApiAddress.allows("http://cliproxy.home.arpa/v1/messages"))
        assertTrue(TextApiAddress.allows("https://example.com/v1/messages"))
        assertFalse(TextApiAddress.allows("http://example.com/v1/messages"))
        assertFalse(TextApiAddress.allows("ws://localhost/v1"))
    }

    @Test
    fun anApiServesTextOnlyWhenOnWithAnAddressAndAModel() {
        val api = TextApi(true, "https://api.anthropic.com/v1", TextApiProtocol.ANTHROPIC, "claude-haiku-5-5")
        assertTrue(api.usable)
        assertEquals("api.anthropic.com", api.host)
        assertFalse(api.copy(enabled = false).usable)
        assertFalse(api.copy(model = "").usable)
        assertFalse(api.copy(model = "bad model").usable)
        assertFalse(api.copy(baseUrl = "http://example.com/v1").usable)
        assertEquals(TextApiProtocol.OPENAI, TextApiProtocol.fromId("unknown"))
    }

    @Test
    fun modelsAreTheIdsOfEitherApiSorted() {
        val body = """{"data":[{"id":"claude-sonnet-5-5","display_name":"Claude Sonnet 5.5"},{"id":"gpt-6-luna","object":"model"},{"id":"bad id"},{"id":"gpt-6-luna"}],"has_more":false}"""
        assertEquals(listOf("claude-sonnet-5-5", "gpt-6-luna"), TextApiModels.fromResponse(body))
        assertEquals(emptyList<String>(), TextApiModels.fromResponse("{}"))
    }

    @Test
    fun aTransformationBecomesAMessagesRequestWithItsSchema() {
        val responses = textTransformationRequest("привет как дела", "исправь", "claude-sonnet-5-5")
        val request = AnthropicMessages.request(responses)
        assertEquals("claude-sonnet-5-5", request.getString("model"))
        assertEquals(AnthropicMessages.MAX_TOKENS, request.getInt("max_tokens"))
        assertEquals(responses.getString("instructions"), request.getString("system"))
        val message = request.getJSONArray("messages").getJSONObject(0)
        assertEquals("user", message.getString("role"))
        assertEquals(responses.getString("input"), message.getString("content"))
        val config = request.getJSONObject("output_config")
        assertEquals("low", config.getString("effort"))
        assertEquals("json_schema", config.getJSONObject("format").getString("type"))
        assertEquals(listOf("transformed_text", "message"),
            config.getJSONObject("format").getJSONObject("schema").getJSONArray("required").let { r -> (0 until r.length()).map(r::getString) })
        // Nothing of the OpenAI request leaks into the Anthropic one.
        listOf("service_tier", "store", "reasoning", "text", "input", "instructions").forEach { assertFalse(it, request.has(it)) }

        val withoutEffort = AnthropicMessages.withoutEffort(request)
        assertTrue(AnthropicMessages.hasEffort(request))
        assertFalse(AnthropicMessages.hasEffort(withoutEffort))
        assertTrue(withoutEffort.getJSONObject("output_config").has("format"))
        assertFalse(AnthropicMessages.withoutEffort(JSONObject().put("output_config", JSONObject().put("effort", "low"))).has("output_config"))
    }

    @Test
    fun postProcessingAsksForTheQuickestEffortAnthropicHas() {
        val request = AnthropicMessages.request(postProcessingRequest("текст", PostProcessingSettings(enabled = true), "claude-haiku-5-5"))
        assertEquals("low", request.getJSONObject("output_config").getString("effort"))
        assertEquals(PostProcessing.INSTRUCTIONS, request.getString("system"))
    }

    @Test
    fun aFinishedAnswerReadsAsACompletedResponse() {
        // Text blocks join into one answer; the thinking block before them is left out.
        val answer = messages("end_turn", """{"transformed_text":"Привет, """, """как дела?","message":null}""")
        val response = AnthropicMessages.response(answer)
        assertEquals("completed", response.getString("status"))
        val result = extractTransformationResult(response)
        assertEquals("Привет, как дела?", result.text)
        assertEquals(null, result.message)
        assertEquals("Текст.", extractPostProcessingResult(AnthropicMessages.response(messages("end_turn", """{"transformed_text":"Текст."}"""))))
    }

    @Test
    fun aCutOffOrRefusedAnswerIsIncompleteWithoutText() {
        listOf("max_tokens", "refusal", "pause_turn", "").forEach { reason ->
            val response = AnthropicMessages.response(messages(reason, """{"transformed_text":"частич"""))
            assertEquals(reason, "incomplete", response.getString("status"))
            assertEquals(reason, 0, response.getJSONArray("output").length())
        }
    }

    @Test
    fun anAgentRequestTakesTheServersSchemasAndALowEffort() {
        val body = JSONObject()
            .put("model", "claude-sonnet-5-5")
            .put("max_tokens", 2048)
            .put("tools", JSONArray().put(JSONObject().put("name", "s1_search").put("input_schema", JSONObject().put("type", "object").put("properties", JSONObject())))
                .put(JSONObject().put("name", "unknown").put("input_schema", JSONObject().put("type", "object"))))
        val schema = """{"type":"object","properties":{"query":{"type":"string","minLength":1}},"required":["query"]}"""
        val request = AnthropicMessages.agentRequest(body, mapOf("s1_search" to schema))
        val tools = request.getJSONArray("tools")
        val search = tools.getJSONObject(0).getJSONObject("input_schema")
        assertEquals(1, search.getJSONObject("properties").getJSONObject("query").getInt("minLength"))
        assertTrue(search.getJSONObject("properties").has(AssistantCommand.THEN))
        assertEquals(listOf("query", AssistantCommand.THEN), search.getJSONArray("required").let { r -> (0 until r.length()).map(r::getString) })
        assertFalse(tools.getJSONObject(1).getJSONObject("input_schema").has("properties"))
        assertEquals(AnthropicMessages.MAX_TOKENS, request.getInt("max_tokens"))
        assertEquals("low", request.getJSONObject("output_config").getString("effort"))
    }

    private fun messages(stopReason: String, vararg texts: String) = JSONObject()
        .put("type", "message")
        .put("stop_reason", stopReason)
        .put("content", JSONArray().put(JSONObject().put("type", "thinking").put("thinking", "").put("signature", "sig")).apply {
            texts.forEach { put(JSONObject().put("type", "text").put("text", it)) }
        })
}
