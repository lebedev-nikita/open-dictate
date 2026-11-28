package com.opendictate.app.network

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.opendictate.app.model.AssistantCommand
import com.opendictate.app.model.AssistantFunction
import com.opendictate.app.model.DictationError
import com.opendictate.app.model.McpServer
import com.opendictate.app.model.McpTool
import com.opendictate.app.model.TextApiProtocol
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantAgentTest {
    private val notes = McpServer("a", "Notes", "https://notes.example/mcp").withTools(listOf(
        McpTool("search", "Finds a note", """{"type":"object","properties":{"query":{"type":"string"}},"required":["query"]}"""),
        McpTool("create", "Creates a note", """{"type":"object","properties":{"text":{"type":"string"},"folder":{"type":"string","enum":["inbox","work"]}},"required":["text"]}"""),
    ))
    private val functions = AssistantCommand.functions(listOf(notes))

    /** A model that answers each request with the next of [turns], recording what it was sent. */
    private class Model(vararg turns: Either<DictationError, JSONObject>) {
        private val pending = ArrayDeque(turns.toList())
        val requests: MutableList<JSONObject> = Collections.synchronizedList(mutableListOf())

        suspend fun send(body: JSONObject): Either<DictationError, JSONObject> {
            requests += body
            return pending.removeFirstOrNull() ?: DictationError.Unexpected.left()
        }
    }

    private fun run(
        model: Model,
        command: String = "команда",
        modelId: String = "gpt-6-luna",
        functions: List<AssistantFunction> = this.functions,
        callTool: suspend (AssistantFunction, String) -> Either<McpError, McpCallResult>,
    ) = runBlocking { withTimeout(10_000) { AssistantAgent(functions, modelId, model::send, callTool).run(command) } }

    @Test
    fun callsThatFinishTakeOneRequestAndRunTogether() {
        val model = Model(
            response(reasoning(), call("c1", "s1_create", """{"text":"молоко","then":"finish"}"""), call("c2", "s1_create", """{"text":"хлеб","then":"finish"}""")),
            response(message("Второй запрос не нужен.")),
        )
        val started = AtomicInteger()
        val bothStarted = CompletableDeferred<Unit>()
        val result = run(model, "создай заметки молоко и хлеб", modelId = "gpt-6.2-sol") { _, arguments ->
            if (started.incrementAndGet() == 2) bothStarted.complete(Unit)
            // Each call waits for the other: sequential calls would never get past this line.
            bothStarted.await()
            // The server gets the arguments without the app's own.
            assertFalse(JSONObject(arguments).has("then"))
            McpCallResult("note " + JSONObject(arguments).getString("text"), isError = false).right()
        }

        // The answers stay on the phone: the model is asked exactly once.
        assertEquals(1, model.requests.size)
        assertEquals("", result.reply.getOrNull())
        assertEquals(setOf("note молоко", "note хлеб"), result.calls.map { it.answer.text }.toSet())
        assertTrue(result.calls.none { it.isError })

        val first = model.requests[0]
        assertEquals("gpt-6.2-sol", first.getString("model"))
        assertFalse(first.getBoolean("store"))
        assertTrue(first.getBoolean("parallel_tool_calls"))
        assertEquals("low", first.getJSONObject("reasoning").getString("effort"))
        assertEquals("reasoning.encrypted_content", first.getJSONArray("include").getString(0))
        val tools = first.getJSONArray("tools")
        assertEquals(2, tools.length())
        val create = (0 until tools.length()).map(tools::getJSONObject).single { it.getString("name") == "s1_create" }
        assertEquals("[Notes] Creates a note", create.getString("description"))
        assertFalse(create.getBoolean("strict"))
        // The server's schema reaches the model as written, enum included, plus the app's argument.
        val properties = create.getJSONObject("parameters").getJSONObject("properties")
        assertEquals(JSONArray("""["inbox","work"]""").toString(), properties.getJSONObject("folder").getJSONArray("enum").toString())
        assertEquals(JSONArray("""["finish","continue"]""").toString(), properties.getJSONObject("then").getJSONArray("enum").toString())
        assertEquals(JSONArray("""["text","then"]""").toString(), create.getJSONObject("parameters").getJSONArray("required").toString())
        assertTrue(items(first).any { it.optString("role") == "developer" && it.toString().contains("Every tool takes the argument `then`") })
        assertTrue(items(first).any { it.optString("role") == "user" && it.toString().contains("создай заметки молоко и хлеб") })
    }

    @Test
    fun aCallThatContinuesGetsItsAnswerBackAndTheModelGoesOn() {
        val model = Model(
            response(reasoning(), call("c1", "s1_search", """{"query":"список покупок","then":"continue"}""")),
            response(call("c2", "s1_create", """{"text":"копия: молоко","folder":"work","then":"finish"}""")),
            response(message("Третий запрос не нужен.")),
        )
        val seen = mutableListOf<Pair<String, JSONObject>>()
        val result = run(model) { function, arguments ->
            seen += function.tool.name to JSONObject(arguments)
            McpCallResult(if (function.tool.name == "search") "молоко" else """{"link":"https://notes.example/n/2"}""", isError = false).right()
        }

        assertEquals(listOf("search", "create"), seen.map { it.first })
        assertEquals(mapOf("query" to "список покупок"), seen[0].second.values())
        assertEquals(mapOf("text" to "копия: молоко", "folder" to "work"), seen[1].second.values())
        assertEquals(2, model.requests.size)
        assertEquals("молоко", outputs(model.requests[1]).getValue("c1"))
        // The reasoning comes back encrypted, since the API keeps nothing between turns.
        assertTrue(items(model.requests[1]).any { it.getString("type") == "reasoning" && it.optString("encrypted_content") == "enc" })
        assertEquals("https://notes.example/n/2", result.calls.last().answer.link)
    }

    @Test
    fun inATurnThatContinuesOnlyTheAskedAnswersReachTheModel() {
        val model = Model(
            response(call("c1", "s1_create", """{"text":"секрет","then":"finish"}"""), call("c2", "s1_search", """{"query":"сколько","then":"continue"}""")),
            response(message("Заметок три.")),
        )
        val result = run(model) { function, _ ->
            McpCallResult(if (function.tool.name == "search") "три заметки" else "id 9, секретный ответ", isError = false).right()
        }

        val outputs = outputs(model.requests[1])
        assertEquals("три заметки", outputs.getValue("c2"))
        assertFalse(outputs.getValue("c1").contains("секретный"))
        assertTrue(outputs.getValue("c1").contains("shown to the user"))
        assertEquals("Заметок три.", result.reply.getOrNull())
        assertEquals(2, result.calls.size)
    }

    @Test
    fun anErrorOfACallThatContinuesReturnsToTheModel() {
        val model = Model(response(call("c1", "s1_search", """{"query":"x","then":"continue"}""")), response(message("Сервер отказал.")))
        val result = run(model) { _, _ -> McpCallResult("""{"message":"index is rebuilding"}""", isError = true).right() }

        assertTrue(outputs(model.requests[1]).getValue("c1").contains("index is rebuilding"))
        assertTrue(result.calls.single().isError)
        assertEquals("index is rebuilding", result.calls.single().answer.text)
        assertEquals("Сервер отказал.", result.reply.getOrNull())
    }

    @Test
    fun anErrorOfACallThatFinishesEndsTheCommand() {
        val model = Model(response(call("c1", "s1_create", """{"text":"x","then":"finish"}""")), response(call("c2", "s1_create", """{"text":"y","then":"finish"}""")))
        val result = run(model) { _, _ -> McpCallResult("""{"message":"folder required"}""", isError = true).right() }

        assertEquals(1, model.requests.size)
        assertTrue(result.calls.single().isError)
        assertEquals("folder required", result.calls.single().answer.text)
    }

    @Test
    fun anUnreachableServerIsKeptWithTheOtherCalls() {
        val model = Model(response(call("c1", "s1_search", """{"query":"x","then":"finish"}"""), call("c2", "s1_create", """{"text":"y","then":"finish"}""")))
        val result = run(model) { function, _ ->
            if (function.tool.name == "search") McpError.SignInNeeded.left() else McpCallResult("ok", isError = false).right()
        }

        assertEquals(1, model.requests.size)
        assertEquals(McpError.SignInNeeded, result.calls.single { it.function.tool.name == "search" }.error)
        assertFalse(result.calls.single { it.function.tool.name == "create" }.isError)
    }

    @Test
    fun aModelRequestThatFailsMidwayKeepsTheCallsAlreadyMade() {
        val model = Model(response(call("c1", "s1_search", """{"query":"x","then":"continue"}""")), DictationError.Http(500).left())
        val result = run(model) { _, _ -> McpCallResult("ok", isError = false).right() }

        assertEquals(DictationError.Http(500), result.reply.leftOrNull())
        assertEquals(1, result.calls.size)
        val none = run(Model(DictationError.Timeout.left())) { _, _ -> error("no call") }
        assertEquals(DictationError.Timeout, none.reply.leftOrNull())
        assertTrue(none.calls.isEmpty())
    }

    @Test
    fun wordsWithoutCallsAreTheReply() {
        val result = run(Model(response(message("Нет подходящего инструмента.")))) { _, _ -> error("no call") }
        assertEquals("Нет подходящего инструмента.", result.reply.getOrNull())
        assertTrue(result.calls.isEmpty())
    }

    @Test
    fun aModelThatKeepsContinuingStopsAfterTheLastRound() {
        val turns = (1..AssistantCommand.MAX_ROUNDS + 3).map { response(call("c$it", "s1_search", """{"query":"$it","then":"continue"}""")) }
        val model = Model(*turns.toTypedArray())
        val result = run(model) { _, _ -> McpCallResult("ещё", isError = false).right() }

        // The first request and one for each time the answers went back.
        assertEquals(AssistantCommand.MAX_ROUNDS + 1, model.requests.size)
        assertEquals(AssistantCommand.MAX_ROUNDS + 1, result.calls.size)
    }

    @Test
    fun callsBeyondTheLimitNeverReachAServer() {
        val calls = (1..AssistantCommand.MAX_CALLS + 3).map { call("c$it", "s1_create", """{"text":"$it","then":"finish"}""") }
        val model = Model(response(*calls.toTypedArray()))
        val made = AtomicInteger()
        val result = run(model) { _, _ -> McpCallResult("ok", isError = false).right().also { made.incrementAndGet() } }

        assertEquals(AssistantCommand.MAX_CALLS, made.get())
        assertEquals(AssistantCommand.MAX_CALLS, result.calls.size)
        assertEquals(1, model.requests.size)
    }

    @Test
    fun aLongToolListIsSearchedAndItsSearchesGoBack() {
        // Two hundred tools with long schemas: their definitions pass the size at which they are deferred.
        val long = """{"type":"object","properties":{"text":{"type":"string","description":"${"x".repeat(2_000)}"}},"required":["text"]}"""
        val big = McpServer("b", "Big", "https://big.example/mcp").withTools((1..200).map { McpTool("tool_$it", "Tool $it", long) })
        val functions = AssistantCommand.functions(listOf(notes, big))
        val model = Model(
            response(
                reasoning(),
                """{"type":"tool_search_call","id":"tsc_1","call_id":null,"execution":"server","arguments":{"paths":["s2"]},"status":"completed"}""",
                """{"type":"tool_search_output","id":"tso_1","call_id":null,"execution":"server","tools":[],"status":"completed"}""",
                call("c1", "s2_tool_7", """{"text":"а","then":"continue"}""").replace("\"call_id\"", "\"namespace\":\"s2\",\"call_id\""),
            ),
            response(message("Готово.")),
        )
        val result = run(model, functions = functions) { function, _ -> McpCallResult("ответ ${function.tool.name}", isError = false).right() }

        assertEquals("tool_7", result.calls.single().function.tool.name)
        assertEquals("Готово.", result.reply.getOrNull())
        val first = model.requests[0].getJSONArray("tools")
        assertEquals(listOf("namespace", "namespace", "tool_search"), (0 until first.length()).map { first.getJSONObject(it).getString("type") })
        val second = items(model.requests[1])
        assertEquals(
            listOf("tool_search_call", "tool_search_output", "function_call"),
            second.map { it.optString("type") }.filter { it.startsWith("tool_search") || it == "function_call" },
        )
        assertEquals("s2", second.single { it.optString("type") == "function_call" }.getString("namespace"))
        assertEquals("ответ tool_7", outputs(model.requests[1]).getValue("c1"))
    }

    @Test
    fun koogLogsGoNowhere() {
        // Koog logs prompts, tool arguments and answers through SLF4J; slf4j-simple would print them.
        assertTrue(runCatching { Class.forName("org.slf4j.simple.SimpleServiceProvider") }.isFailure)
    }

    private fun JSONObject.values(): Map<String, Any> = keys().asSequence().associateWith(::get)

    private fun items(request: JSONObject): List<JSONObject> {
        val input = request.getJSONArray("input")
        return (0 until input.length()).map(input::getJSONObject)
    }

    /** The tool answers a request carries back to the model, by call. */
    private fun outputs(request: JSONObject): Map<String, String> =
        items(request).filter { it.getString("type") == "function_call_output" }.associate { it.getString("call_id") to it.getString("output") }

    @Test
    fun anAnthropicServerGetsMessagesWithTheServersSchemasAndTheThinkingBack() {
        val model = Model(
            claude("tool_use", thinking(), toolUse("t1", "s1_search", """{"query":"список","then":"continue"}"""),
                toolUse("t2", "s1_create", """{"text":"молоко","then":"finish"}""")),
            claude("end_turn", text("В списке молоко.")),
        )
        val result = runBlocking {
            withTimeout(10_000) {
                AssistantAgent(functions, "claude-sonnet-5-5", model::send, { function, arguments ->
                    assertFalse(JSONObject(arguments).has("then"))
                    McpCallResult(if (function.tool.name == "search") "молоко" else "создано", isError = false).right()
                }, protocol = TextApiProtocol.ANTHROPIC, toolSearch = false).run("что в списке")
            }
        }

        assertEquals("В списке молоко.", result.reply.getOrNull())
        assertEquals(2, result.calls.size)
        assertEquals(2, model.requests.size)
        val first = model.requests[0]
        assertEquals("claude-sonnet-5-5", first.getString("model"))
        assertEquals("low", first.getJSONObject("output_config").getString("effort"))
        assertTrue(first.getJSONArray("system").toString().contains("Every tool takes the argument `then`"))
        val create = (0 until first.getJSONArray("tools").length()).map(first.getJSONArray("tools")::getJSONObject).single { it.getString("name") == "s1_create" }
        val properties = create.getJSONObject("input_schema").getJSONObject("properties")
        assertEquals(JSONArray("""["inbox","work"]""").toString(), properties.getJSONObject("folder").getJSONArray("enum").toString())
        assertEquals(JSONArray("""["finish","continue"]""").toString(), properties.getJSONObject("then").getJSONArray("enum").toString())

        // The second turn carries the thinking block unchanged, then both answers in one user message.
        val messages = model.requests[1].getJSONArray("messages")
        val assistant = messages.getJSONObject(1).getJSONArray("content")
        assertEquals("thinking", assistant.getJSONObject(0).getString("type"))
        assertEquals("sig", assistant.getJSONObject(0).getString("signature"))
        val results = (2 until messages.length()).flatMap { index ->
            val content = messages.getJSONObject(index).getJSONArray("content")
            (0 until content.length()).map(content::getJSONObject).filter { it.getString("type") == "tool_result" }
        }.associate { it.getString("tool_use_id") to it.get("content").toString() }
        assertTrue(results.getValue("t1").contains("молоко"))
        assertFalse(results.getValue("t2").contains("создано"))
    }

    @Test
    fun aProxyAnswerWithoutItsTextFormatStillReads() {
        // A proxy translating another model to Responses may leave out the echo Koog requires.
        val answer = response(call("c1", "s1_create", """{"text":"молоко","then":"finish"}""")).getOrNull()!!.apply { remove("text") }
        val model = Model(answer.right())
        val result = run(model, modelId = "claude-sonnet-5-5") { _, _ -> McpCallResult("создано", isError = false).right() }
        assertEquals(listOf("создано"), result.calls.map { it.answer.text })
        assertEquals("", result.reply.getOrNull())
    }

    private fun claude(stopReason: String, vararg content: String): Either<DictationError, JSONObject> = JSONObject(
        """{"id":"msg_1","type":"message","role":"assistant","model":"claude-sonnet-5-5","stop_reason":"$stopReason",""" +
            """"usage":{"input_tokens":10,"output_tokens":5},"content":[${content.joinToString(",")}]}""",
    ).right()

    private fun toolUse(id: String, name: String, input: String) = """{"type":"tool_use","id":"$id","name":"$name","input":$input}"""

    private fun thinking() = """{"type":"thinking","thinking":"","signature":"sig"}"""

    private fun text(value: String) = """{"type":"text","text":${JSONObject.quote(value)}}"""

    private fun response(vararg items: String): Either<DictationError, JSONObject> = JSONObject(
        """{"id":"resp","created_at":1,"model":"gpt-6-luna","parallel_tool_calls":true,"status":"completed",""" +
            """"text":{"format":{"type":"text"}},"output":[${items.joinToString(",")}]}""",
    ).right()

    private fun call(id: String, name: String, arguments: String) =
        """{"type":"function_call","id":"fc_$id","call_id":"$id","name":"$name","arguments":${JSONObject.quote(arguments)},"status":"completed"}"""

    private fun message(text: String) =
        """{"type":"message","id":"msg","role":"assistant","status":"completed","content":[{"type":"output_text","text":${JSONObject.quote(text)},"annotations":[]}]}"""

    private fun reasoning() = """{"type":"reasoning","id":"rs_1","summary":[],"encrypted_content":"enc"}"""
}
