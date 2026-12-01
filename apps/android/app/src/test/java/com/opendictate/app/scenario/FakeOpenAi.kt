package com.opendictate.app.scenario

import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.MultipartReader
import okhttp3.OkHttpClient
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject

/**
 * OpenAI as the app talks to it, on a local server: file transcription, the Realtime transcription
 * socket and the text model. It recognizes whatever the scenario [say]s and records each request,
 * so a scenario can tell what left the phone.
 */
internal class FakeOpenAi : AutoCloseable {
    /** One uploaded recording. */
    class Upload(val model: String, val audioBytes: Int, val keywords: List<String>, val languages: List<String>)

    /** One Realtime session. */
    class LiveSession(val model: String, val keywords: List<String>, val languages: List<String>) {
        @Volatile var audioChunks = 0
        @Volatile var committed = false
    }

    private val server = MockWebServer()
    private val lock = Any()
    private var spoken = StringBuilder()
    private var spokenSession = 0L
    private var liveSocket: WebSocket? = null
    @Volatile private var gate: CountDownLatch? = null

    val uploads = CopyOnWriteArrayList<Upload>()
    val liveSessions = CopyOnWriteArrayList<LiveSession>()
    /** Texts the model was asked to punctuate and format. */
    val postProcessed = CopyOnWriteArrayList<String>()
    /** Voice edits, as the text to change and the spoken instruction. */
    val edits = CopyOnWriteArrayList<Pair<String, String>>()
    /** The agent model's requests, each with the spoken command in it. */
    val agentRequests = CopyOnWriteArrayList<String>()

    /** How the text model punctuates a transcript. */
    @Volatile var postProcess: (String) -> String = { it }
    /** How the text model carries out a voice edit of a text. */
    @Volatile var edit: (text: String, instruction: String) -> String = { text, _ -> text }
    /** What the text model says instead of editing, as it does for a request it cannot carry out. */
    @Volatile var editMessage: String? = null
    /** What the agent's model answers to a command. */
    @Volatile var agentReply = "Done."
    /** A status other than 200 fails the transcription or the text model with it. */
    @Volatile var transcriptionStatus = 200
    @Volatile var textStatus = 200

    /** Every request the app made, of any kind. */
    val requestCount: Int get() = server.requestCount

    /** Sends the app's requests for api.openai.com to this server instead. */
    val transport: OkHttpClient = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        check(request.url.host == "api.openai.com") { "A scenario reached ${request.url.host}" }
        check(request.header("Authorization") == "Bearer ${ScenarioPhone.API_KEY}") { "A request without the user's key" }
        val local = request.url.newBuilder().scheme("http").host(server.hostName).port(server.port).build()
        chain.proceed(request.newBuilder().url(local).build())
    }.build()

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.url.encodedPath) {
                "/v1/audio/transcriptions" -> transcription(request)
                "/v1/realtime" -> MockResponse.Builder().webSocketUpgrade(Realtime()).build()
                "/v1/responses" -> textModel(JSONObject(request.body!!.utf8()))
                else -> MockResponse.Builder().code(404).build()
            }
        }
        server.start()
    }

    /**
     * The user says [words] during [session]. A Realtime session hears them at once and reports
     * them as partial text; a recording keeps them until it is transcribed. Words said during an
     * earlier session that was cancelled are gone with its audio.
     */
    fun say(words: String, session: Long) {
        val socket = synchronized(lock) {
            if (session != spokenSession) spoken = StringBuilder()
            spokenSession = session
            spoken.append(words)
            liveSocket
        }
        socket?.send(JSONObject().put("type", "conversation.item.input_audio_transcription.delta").put("delta", words).toString())
    }

    /** What the Accurate model reads in the recording saved from the last dictation. */
    fun hearLastRecordingAs(words: String) {
        synchronized(lock) { spoken = StringBuilder(words) }
    }

    /** Keeps recognized and edited text from arriving until [release], as a slow network does. */
    fun hold() {
        gate = CountDownLatch(1)
    }

    fun release() {
        gate?.countDown()
        gate = null
    }

    private fun takeSpoken(): String = synchronized(lock) { spoken.toString().also { spoken = StringBuilder() } }

    private fun transcription(request: RecordedRequest): MockResponse {
        var model = ""
        var audioBytes = 0
        val keywords = mutableListOf<String>()
        val languages = mutableListOf<String>()
        val boundary = requireNotNull(request.headers["Content-Type"]).substringAfter("boundary=")
        MultipartReader(Buffer().write(requireNotNull(request.body)), boundary).use { reader ->
            while (true) {
                val part = reader.nextPart() ?: break
                val disposition = part.headers["Content-Disposition"].orEmpty()
                when {
                    "name=\"model\"" in disposition -> model = part.body.readUtf8()
                    "name=\"file\"" in disposition -> audioBytes = part.body.readByteArray().size
                    "name=\"keywords[]\"" in disposition -> keywords += part.body.readUtf8()
                    "name=\"languages[]\"" in disposition -> languages += part.body.readUtf8()
                }
            }
        }
        uploads += Upload(model, audioBytes, keywords, languages)
        gate?.await()
        if (transcriptionStatus != 200) return MockResponse.Builder().code(transcriptionStatus).build()
        return json(JSONObject().put("text", takeSpoken()))
    }

    private inner class Realtime : WebSocketListener() {
        private var session: LiveSession? = null

        override fun onMessage(webSocket: WebSocket, text: String) {
            val event = JSONObject(text)
            when (event.getString("type")) {
                "session.update" -> {
                    val transcription = event.getJSONObject("session").getJSONObject("audio").getJSONObject("input").getJSONObject("transcription")
                    session = LiveSession(transcription.getString("model"), transcription.strings("keywords"),
                        transcription.strings("languages")).also { liveSessions += it }
                    synchronized(lock) { liveSocket = webSocket }
                    webSocket.send("""{"type":"session.updated"}""")
                }
                "input_audio_buffer.append" -> session?.let { it.audioChunks++ }
                "input_audio_buffer.commit" -> {
                    session?.committed = true
                    synchronized(lock) { liveSocket = null }
                    thread {
                        gate?.await()
                        webSocket.send(if (transcriptionStatus != 200) """{"type":"error"}""" else JSONObject()
                            .put("type", "conversation.item.input_audio_transcription.completed")
                            .put("transcript", takeSpoken()).toString())
                    }
                }
            }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            synchronized(lock) { if (liveSocket === webSocket) liveSocket = null }
            webSocket.close(code, reason)
        }
    }

    /** Post-processing and voice edits ask for one JSON object; a command has tools and gets plain words. */
    private fun textModel(request: JSONObject): MockResponse {
        val format = request.optJSONObject("text")?.optJSONObject("format")?.optString("name")
        val output = when (format) {
            "post_processing" -> {
                val text = JSONObject(request.getString("input")).getString("source_text")
                postProcessed += text
                JSONObject().put("transformed_text", postProcess(text)).toString()
            }
            "text_transformation" -> {
                val input = JSONObject(request.getString("input"))
                val text = input.getString("source_text")
                val instruction = input.getString("instruction")
                edits += text to instruction
                gate?.await()
                val message = editMessage
                if (message != null) JSONObject().put("transformed_text", text).put("message", message).toString()
                else JSONObject().put("transformed_text", edit(text, instruction)).put("message", JSONObject.NULL).toString()
            }
            else -> {
                agentRequests += request.toString()
                agentReply
            }
        }
        if (textStatus != 200) return MockResponse.Builder().code(textStatus).build()
        val message = JSONObject().put("type", "message").put("id", "msg").put("role", "assistant").put("status", "completed")
            .put("content", JSONArray().put(JSONObject().put("type", "output_text").put("text", output).put("annotations", JSONArray())))
        return json(JSONObject().put("id", "resp").put("created_at", 1).put("model", request.optString("model"))
            .put("parallel_tool_calls", true).put("status", "completed")
            .put("text", JSONObject().put("format", JSONObject().put("type", "text")))
            .put("output", JSONArray().put(message)))
    }

    private fun JSONObject.strings(name: String): List<String> =
        optJSONArray(name)?.let { array -> List(array.length(), array::getString) }.orEmpty()

    private fun json(body: JSONObject): MockResponse =
        MockResponse.Builder().code(200).setHeader("Content-Type", "application/json").body(body.toString()).build()

    override fun close() {
        release()
        server.close()
    }
}
