package com.opendictate.app.network

import arrow.core.left
import com.opendictate.app.model.DictationError
import com.opendictate.app.model.ErrorRoute
import com.opendictate.app.model.PostProcessingSettings
import com.opendictate.app.model.TextApi
import com.opendictate.app.model.TextApiProtocol
import java.util.Collections
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnTextApiTest {
    private val anthropic = TextApi(true, "http://cliproxy.home.arpa/v1", TextApiProtocol.ANTHROPIC, "claude-haiku-5-5")
    private val openai = TextApi(true, "https://proxy.example/api/v1", TextApiProtocol.OPENAI, "gpt-6-luna")

    /** Answers each request with the next reply, recording the requests and their bodies. */
    private class Server(vararg replies: Pair<Int, String>) {
        private val pending = ArrayDeque(replies.toList())
        val requests: MutableList<Pair<Request, String>> = Collections.synchronizedList(mutableListOf())
        val http: OkHttpClient = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests += request to Buffer().also { request.body?.writeTo(it) }.readUtf8()
            val (code, body) = pending.removeFirst()
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("Synthetic")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }.build()
    }

    @Test
    fun theOwnServerWinsThenThePlanThenTheKey() {
        val off = anthropic.copy(enabled = false)
        assertEquals(TextRoute.Own(anthropic, "k"), TextRoute.resolve(anthropic, "k", "acct", "sk"))
        assertEquals(TextRoute.Own(anthropic, null), TextRoute.resolve(anthropic, " ", null, null))
        assertEquals(TextRoute.ChatGPT("acct"), TextRoute.resolve(off, "k", "acct", "sk"))
        assertEquals(TextRoute.OpenAiKey("sk"), TextRoute.resolve(off, "k", null, "sk"))
        // The plan is reached only with the transcription key, as when it was connected.
        assertNull(TextRoute.resolve(off, "k", "acct", null))
        assertNull(TextRoute.resolve(off, "k", null, ""))
        assertEquals("claude-haiku-5-5", TextRoute.Own(anthropic, null).model("gpt-6-luna"))
        assertEquals("gpt-6-luna", TextRoute.OpenAiKey("sk").model("gpt-6-luna"))
        assertEquals(ErrorRoute.OWN_API, TextRoute.Own(anthropic, null).errorRoute)
    }

    @Test
    fun voiceEditingTalksMessagesToAnAnthropicServer() = runBlocking {
        val server = Server(200 to messages("""{"transformed_text":"Привет, как дела?","message":null}"""))
        val result = OpenAiTranscriptionClient(httpClient = server.http)
            .transformText(TextRoute.Own(anthropic, "synthetic-key"), "привет как дела", "исправь")
        assertEquals("Привет, как дела?", result.getOrNull()?.text)
        val (request, body) = server.requests.single()
        assertEquals("http://cliproxy.home.arpa/v1/messages", request.url.toString())
        assertEquals("synthetic-key", request.header("x-api-key"))
        assertEquals("2023-06-01", request.header("anthropic-version"))
        assertNull(request.header("Authorization"))
        val json = JSONObject(body)
        assertEquals("claude-haiku-5-5", json.getString("model"))
        assertTrue(json.getJSONObject("output_config").has("format"))
    }

    @Test
    fun aModelThatRejectsEffortIsAskedOnceMoreWithoutIt() = runBlocking {
        val server = Server(400 to """{"type":"error"}""", 200 to messages("""{"transformed_text":"Текст."}"""))
        val result = OpenAiTranscriptionClient(httpClient = server.http)
            .postProcess(TextRoute.Own(anthropic, null), "текст", PostProcessingSettings(enabled = true), emptySet())
        assertFalse(result.failed)
        assertEquals("Текст.", result.text)
        assertEquals(2, server.requests.size)
        assertEquals("low", JSONObject(server.requests[0].second).getJSONObject("output_config").getString("effort"))
        assertFalse(JSONObject(server.requests[1].second).getJSONObject("output_config").has("effort"))
        // A server without a key gets no key header.
        assertNull(server.requests[0].first.header("x-api-key"))
    }

    @Test
    fun otherRejectionsAreNotRetried() = runBlocking {
        val server = Server(401 to """{"type":"error"}""")
        val result = OpenAiTranscriptionClient(httpClient = server.http)
            .transformText(TextRoute.Own(anthropic, "k"), "текст", "исправь")
        assertEquals(DictationError.Http(401).left(), result)
        assertEquals(1, server.requests.size)
    }

    @Test
    fun anOpenAiServerGetsResponsesWithItsModelAndBearerKey() = runBlocking {
        val server = Server(200 to """{"status":"completed","output":[{"type":"message","content":[{"type":"output_text","text":"{\"transformed_text\":\"Текст.\"}"}]}]}""")
        val result = OpenAiTranscriptionClient(httpClient = server.http)
            .postProcess(TextRoute.Own(openai, "synthetic-key"), "текст", PostProcessingSettings(enabled = true), emptySet(), modelId = "ignored")
        assertEquals("Текст.", result.text)
        val (request, body) = server.requests.single()
        assertEquals("https://proxy.example/api/v1/responses", request.url.toString())
        assertEquals("Bearer synthetic-key", request.header("Authorization"))
        val json = JSONObject(body)
        assertEquals("gpt-6-luna", json.getString("model"))
        assertFalse(json.has("service_tier"))
    }

    @Test
    fun anAgentTurnReachesAnAnthropicServerAsWritten() = runBlocking {
        val server = Server(200 to messages("готово"))
        val body = JSONObject().put("model", "claude-haiku-5-5").put("messages", org.json.JSONArray())
        val answer = OpenAiTranscriptionClient(httpClient = server.http).assistantResponse(TextRoute.Own(anthropic, "k"), body)
        assertEquals("end_turn", answer.getOrNull()?.getString("stop_reason"))
        assertEquals("http://cliproxy.home.arpa/v1/messages", server.requests.single().first.url.toString())
        assertEquals(body.toString(), server.requests.single().second)
    }

    @Test
    fun modelsAreListedWithTheProtocolsHeaders() = runBlocking {
        val server = Server(200 to """{"data":[{"id":"claude-sonnet-5-5"},{"id":"claude-haiku-5-5"}]}""", 200 to """{"data":[{"id":"gpt-6-luna"}]}""")
        val client = OpenAiTranscriptionClient(httpClient = server.http)
        assertEquals(listOf("claude-haiku-5-5", "claude-sonnet-5-5"), client.listOwnModels(anthropic, "k").getOrNull())
        assertEquals(listOf("gpt-6-luna"), client.listOwnModels(openai, null).getOrNull())
        assertEquals("http://cliproxy.home.arpa/v1/models?limit=1000", server.requests[0].first.url.toString())
        assertEquals("k", server.requests[0].first.header("x-api-key"))
        assertEquals("https://proxy.example/api/v1/models", server.requests[1].first.url.toString())
        assertNull(server.requests[1].first.header("Authorization"))
    }

    @Test
    fun plainHttpOutsideTheLocalNetworkNeverLeavesThePhone() = runBlocking {
        val server = Server()
        val outside = anthropic.copy(baseUrl = "http://example.com/v1")
        val result = OpenAiTranscriptionClient(httpClient = server.http).transformText(TextRoute.Own(outside, "k"), "текст", "исправь")
        assertEquals(DictationError.Network.left(), result)
        assertTrue(server.requests.isEmpty())
    }

    private fun messages(text: String) = JSONObject()
        .put("type", "message")
        .put("stop_reason", "end_turn")
        .put("content", org.json.JSONArray().put(JSONObject().put("type", "text").put("text", text)))
        .toString()
}
