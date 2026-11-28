package com.opendictate.app.model

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolSearchTest {
    /** A schema long enough that two hundred tools pass [ToolSearch.DEFER_ABOVE_CHARS]. */
    private fun tool(name: String) = McpTool(name, "Does $name", JSONObject()
        .put("type", "object")
        .put("properties", JSONObject().put("value", JSONObject().put("type", "string").put("description", "x".repeat(2_000))))
        .toString())

    private fun server(id: String, name: String, count: Int) =
        McpServer(id, name, "https://$id.example/mcp").copy(tools = (1..count).map { tool("tool_$it") }, enabledTools = (1..count).map { "tool_$it" }.toSet())

    private val functions = AssistantCommand.functions(listOf(server("a", "Calendar", 100), server("b", "Home", 100)))

    private fun request(vararg input: JSONObject) = JSONObject()
        .put("tools", JSONArray(functions.map { JSONObject().put("type", "function").put("name", it.name).put("parameters", JSONObject()).put("strict", false) }))
        .put("input", JSONArray(input.toList()))

    private fun call(id: String, name: String) =
        JSONObject().put("type", "function_call").put("call_id", id).put("name", name).put("arguments", "{}")

    @Test
    fun aShortToolListIsSentWhole() {
        assertNull(ToolSearch.forFunctions(AssistantCommand.functions(listOf(server("a", "Calendar", 60)))))
        assertNotNull(ToolSearch.forFunctions(functions))
    }

    @Test
    fun eachServerBecomesANamespaceOfDeferredTools() {
        val sent = ToolSearch.forFunctions(functions)!!.request(request(JSONObject().put("role", "user").put("content", "включи свет")))
        val tools = sent.getJSONArray("tools")
        assertEquals(3, tools.length())
        val calendar = tools.getJSONObject(0)
        assertEquals("namespace", calendar.getString("type"))
        assertEquals("s1", calendar.getString("name"))
        assertTrue(calendar.getString("description").startsWith("Tools of the user's MCP server Calendar: s1_tool_1, s1_tool_2"))
        val first = calendar.getJSONArray("tools").getJSONObject(0)
        assertEquals("s1_tool_1", first.getString("name"))
        assertTrue(first.getBoolean("defer_loading"))
        assertFalse(first.getBoolean("strict"))
        assertEquals("s2", tools.getJSONObject(1).getString("name"))
        assertEquals(100, tools.getJSONObject(1).getJSONArray("tools").length())
        assertEquals(JSONObject().put("type", "tool_search").toString(), tools.getJSONObject(2).toString())
    }

    @Test
    fun searchesReturnBeforeTheCallsTheyLedTo() {
        val search = ToolSearch.forFunctions(functions)!!
        val response = JSONObject().put("output", JSONArray()
            .put(JSONObject().put("type", "reasoning").put("id", "rs_1").put("encrypted_content", "enc"))
            .put(JSONObject().put("type", "tool_search_call").put("id", "tsc_1").put("execution", "server").put("arguments", JSONObject().put("paths", JSONArray().put("s2"))).put("status", "completed"))
            .put(JSONObject().put("type", "tool_search_output").put("id", "tso_1").put("execution", "server").put("tools", JSONArray()).put("status", "completed"))
            .put(call("c1", "s2_tool_3").put("namespace", "s2"))
            .put(call("c2", "s2_tool_4").put("namespace", "s2")))

        // Koog is handed only what it can read.
        val read = search.response(response).getJSONArray("output")
        assertEquals(listOf("reasoning", "function_call", "function_call"), (0 until read.length()).map { read.getJSONObject(it).getString("type") })
        assertFalse(read.getJSONObject(1).has("namespace"))

        val user = JSONObject().put("role", "user").put("content", "включи свет")
        val output = JSONObject().put("type", "function_call_output").put("call_id", "c1").put("output", "ok")
        val next = search.request(request(user, JSONObject().put("type", "reasoning").put("encrypted_content", "enc"), call("c1", "s2_tool_3"), call("c2", "s2_tool_4"), output))
            .getJSONArray("input")
        val items = (0 until next.length()).map(next::getJSONObject)
        assertEquals(
            listOf("user", "reasoning", "tool_search_call", "tool_search_output", "function_call", "function_call", "function_call_output"),
            items.map { it.optString("type").ifEmpty { it.getString("role") } },
        )
        assertFalse(items[2].has("id"))
        assertFalse(items[3].has("status"))
        assertEquals("s2", items[2].getJSONObject("arguments").getJSONArray("paths").getString(0))
        assertEquals(listOf("s2", "s2"), items.filter { it.optString("type") == "function_call" }.map { it.getString("namespace") })
    }

    @Test
    fun aResponseWithoutSearchesPassesThrough() {
        val search = ToolSearch.forFunctions(functions)!!
        val response = JSONObject().put("output", JSONArray().put(JSONObject().put("type", "message").put("content", JSONArray())))
        assertEquals(1, search.response(response).getJSONArray("output").length())
        val next = search.request(request(JSONObject().put("role", "user").put("content", "x"))).getJSONArray("input")
        assertEquals(1, next.length())
    }
}
