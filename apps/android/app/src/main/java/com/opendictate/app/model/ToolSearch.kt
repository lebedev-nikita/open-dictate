package com.opendictate.app.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * Hosted tool search for a long tool list. Each server reaches the model as a namespace that names
 * its tools, with their schemas deferred: the API loads the ones the model searches for within the
 * same response, so a command whose calls all finish still takes one request.
 *
 * Koog knows neither namespaces nor search items, so requests are rewritten on their way out and
 * responses on their way in. A turn's searches go back with the next request, before the calls
 * they led to, so the model need not search again. One instance serves one command.
 */
class ToolSearch private constructor(functions: List<AssistantFunction>) {
    // A function's name begins with its server's prefix, such as s1, which names the namespace.
    private val namespaces = functions.groupBy { it.name.substringBefore('_') }.toList()
    private val namespaceOf = namespaces.flatMap { (namespace, group) -> group.map { it.name to namespace } }.toMap()

    /** Search items of earlier turns, by the first call they preceded. */
    private val searches = mutableMapOf<String, List<JSONObject>>()

    /** Groups the function tools of a Koog request by server and restores the namespaces and searches of earlier turns. */
    fun request(body: JSONObject): JSONObject = body.apply {
        val sent = optJSONArray("tools")?.let { tools -> (0 until tools.length()).map(tools::getJSONObject) }.orEmpty()
        val functions = sent.filter { it.optString("type") == "function" && it.optString("name") in namespaceOf }.associateBy { it.getString("name") }
        val tools = JSONArray()
        sent.filterNot { it.optString("name") in functions }.forEach(tools::put)
        namespaces.forEach { (namespace, group) ->
            val deferred = group.mapNotNull { functions[it.name]?.put("defer_loading", true) }
            if (deferred.isEmpty()) return@forEach
            tools.put(JSONObject()
                .put("type", "namespace")
                .put("name", namespace)
                .put("description", description(group.first().server, deferred))
                .put("tools", JSONArray(deferred)))
        }
        put("tools", tools.put(JSONObject().put("type", "tool_search")))

        val input = optJSONArray("input") ?: return@apply
        val items = JSONArray()
        for (index in 0 until input.length()) {
            val item = input.opt(index)
            if (item is JSONObject && item.optString("type") == "function_call") {
                searches[item.optString("call_id")]?.forEach(items::put)
                namespaceOf[item.optString("name")]?.let { item.put("namespace", it) }
            }
            items.put(item)
        }
        put("input", items)
    }

    /** Keeps a response's search items for the next request and hands Koog the rest without namespaces. */
    fun response(body: JSONObject): JSONObject = body.apply {
        val output = optJSONArray("output") ?: return@apply
        val kept = JSONArray()
        val found = mutableListOf<JSONObject>()
        var firstCall: String? = null
        for (index in 0 until output.length()) {
            val item = output.optJSONObject(index) ?: continue
            when (item.optString("type")) {
                SEARCH_CALL, SEARCH_OUTPUT -> found += JSONObject(item.toString()).apply { remove("id"); remove("status") }
                else -> {
                    if (item.optString("type") == "function_call") {
                        item.remove("namespace")
                        if (firstCall == null) firstCall = item.optString("call_id")
                    }
                    kept.put(item)
                }
            }
        }
        firstCall?.let { if (found.isNotEmpty()) searches[it] = found }
        put("output", kept)
    }

    companion object {
        /**
         * Tool definitions, in characters, above which they are deferred. Measured on Luna, Terra
         * and Sol up to 400 tools (about 260 000 characters, 46 000 tokens), the whole list answered
         * about a second sooner than a search, with a cold cache too; a search only sends fewer
         * tokens. Beyond what was measured, it keeps a request's size bounded.
         */
        const val DEFER_ABOVE_CHARS = 300_000

        private const val SEARCH_CALL = "tool_search_call"
        private const val SEARCH_OUTPUT = "tool_search_output"

        /** A search for [functions], or null when their schemas are short enough to send whole. */
        fun forFunctions(functions: List<AssistantFunction>): ToolSearch? =
            ToolSearch(functions).takeIf { functions.sumOf(::length) > DEFER_ABOVE_CHARS }

        /** A function's definition as the model is sent it, in characters. */
        private fun length(function: AssistantFunction): Int =
            function.name.length + AssistantCommand.description(function).length + AssistantCommand.parameters(function.tool.schemaJson).toString().length

        /** What the model sees of a server before it searches: its name and the names of its tools. */
        private fun description(server: McpServer, functions: List<JSONObject>): String =
            "Tools of the user's MCP server ${server.name}: " + functions.joinToString(", ") { it.getString("name") } + "."
    }
}
