package com.opendictate.app.model

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import org.json.JSONArray
import org.json.JSONObject

/** The wire format of the user's own text API. */
enum class TextApiProtocol(val id: String) {
    /** `/responses`, as OpenAI and OpenAI-compatible proxies serve it. */
    OPENAI("openai"),

    /** `/messages`, as Anthropic and Anthropic-compatible proxies serve it. */
    ANTHROPIC("anthropic"),
    ;

    companion object {
        fun fromId(id: String?): TextApiProtocol = entries.firstOrNull { it.id == id } ?: OPENAI
    }
}

/**
 * The user's own server for the text model, such as OpenAI, Anthropic or a CLI proxy at home. While
 * [enabled] and usable it serves text processing, voice editing and agent commands, in place of the
 * OpenAI key and the ChatGPT plan; transcription stays with OpenAI. Kept on the device, outside sync.
 */
data class TextApi(
    val enabled: Boolean = false,
    val baseUrl: String = "",
    val protocol: TextApiProtocol = TextApiProtocol.OPENAI,
    val model: String = "",
) {
    val usable: Boolean get() = enabled && TextApiAddress.parse(baseUrl) is TextApiAddress.Parsed.Valid && TextProcessingModel.isValid(model)

    fun endpoint(path: String): String = TextApiAddress.endpoint(baseUrl, path)

    /** The server's host, for a summary such as "claude-sonnet-5-5 · cliproxy.home.arpa". */
    val host: String get() = runCatching { URI(baseUrl).host }.getOrNull().orEmpty()
}

object TextApiAddress {
    sealed interface Parsed {
        /** [url] is normalized: no trailing slash, and `/v1` when only a host was given. */
        data class Valid(val url: String) : Parsed
        data object Invalid : Parsed
        /** Plain HTTP to a host that is not on a local network would carry the key in the open. */
        data object CleartextOutsideLocalNetwork : Parsed
    }

    fun parse(input: String): Parsed {
        val uri = runCatching { URI(input.trim()) }.getOrNull() ?: return Parsed.Invalid
        val scheme = uri.scheme?.lowercase() ?: return Parsed.Invalid
        val host = uri.host?.takeIf(String::isNotBlank) ?: return Parsed.Invalid
        if (scheme != "https" && scheme != "http") return Parsed.Invalid
        if (uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null) return Parsed.Invalid
        if (scheme == "http" && !isLocalHost(host)) return Parsed.CleartextOutsideLocalNetwork
        val path = uri.rawPath.orEmpty().trimEnd('/').ifEmpty { "/v1" }
        val port = if (uri.port == -1) "" else ":${uri.port}"
        val bracketed = if (':' in host && !host.startsWith("[")) "[$host]" else host
        return Parsed.Valid("$scheme://${bracketed.lowercase()}$port$path")
    }

    fun endpoint(baseUrl: String, path: String): String = baseUrl.trimEnd('/') + "/" + path.trimStart('/')

    /** Whether a request to [url] may go out: HTTPS anywhere, plain HTTP only on a local network. */
    fun allows(url: String): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val host = uri.host ?: return false
        return when (uri.scheme?.lowercase()) {
            "https" -> true
            "http" -> isLocalHost(host)
            else -> false
        }
    }

    /**
     * Hosts reachable only from the user's own networks: loopback, private, link-local and
     * carrier-grade NAT (Tailscale) addresses, single-label names and the suffixes reserved for
     * home and internal networks. Names are not resolved: that would make the check race DNS.
     */
    fun isLocalHost(host: String): Boolean {
        val name = host.trim().removePrefix("[").removeSuffix("]").trimEnd('.').lowercase()
        if (name.isEmpty()) return false
        literalAddress(name)?.let { return isLocalAddress(it) }
        if (name == "localhost" || '.' !in name) return true
        return LOCAL_SUFFIXES.any { name.endsWith(it) }
    }

    private val LOCAL_SUFFIXES = listOf(".localhost", ".local", ".home.arpa", ".internal", ".lan", ".home", ".ts.net")
    private val IPV4 = Regex("""\d{1,3}(\.\d{1,3}){3}""")

    /** Parses an IP literal without a DNS lookup; null for a name. */
    private fun literalAddress(name: String): InetAddress? = when {
        IPV4.matches(name) -> name.split('.').map(String::toInt).takeIf { parts -> parts.all { it in 0..255 } }
            ?.let { parts -> InetAddress.getByAddress(ByteArray(4) { parts[it].toByte() }) }
        ':' in name -> runCatching { InetAddress.getByName(name) }.getOrNull()?.takeIf { it is Inet6Address }
        else -> null
    }

    private fun isLocalAddress(address: InetAddress): Boolean {
        if (address.isLoopbackAddress || address.isSiteLocalAddress || address.isLinkLocalAddress) return true
        val bytes = address.address.map { it.toInt() and 0xff }
        return when (address) {
            // 100.64.0.0/10, the shared address space Tailscale assigns.
            is Inet4Address -> bytes[0] == 100 && bytes[1] in 64..127
            // fc00::/7, unique local addresses.
            is Inet6Address -> bytes[0] and 0xfe == 0xfc
            else -> false
        }
    }
}

/** Model identifiers from a `/models` answer, as OpenAI and Anthropic both write it: `data[].id`. */
object TextApiModels {
    fun fromResponse(body: String): List<String> {
        val data = JSONObject(body).optJSONArray("data") ?: JSONArray()
        return (0 until data.length()).mapNotNull { data.optJSONObject(it)?.optString("id")?.takeIf(TextProcessingModel::isValid) }
            .distinct().sorted()
    }
}

/**
 * Carries the app's Responses requests for text processing and voice editing to Anthropic's
 * Messages API, and its answers back in the Responses shape, so both share one request builder and
 * one reader. Only what those requests use is translated: instructions, a string input, a JSON
 * schema for the answer and the reasoning effort.
 */
object AnthropicMessages {
    const val VERSION = "2023-06-01"

    /** Output room for one text; the answer repeats the whole text, so it must fit a long one. */
    const val MAX_TOKENS = 16_000

    fun request(responses: JSONObject): JSONObject {
        val messages = JSONArray().put(JSONObject().put("role", "user").put("content", responses.getString("input")))
        val outputConfig = JSONObject()
        // Anthropic has no "none": low is its quickest effort. Older models reject effort; see [withoutEffort].
        responses.optJSONObject("reasoning")?.optString("effort")?.takeIf(String::isNotEmpty)?.let { outputConfig.put("effort", "low") }
        responses.optJSONObject("text")?.optJSONObject("format")?.takeIf { it.optString("type") == "json_schema" }?.let {
            outputConfig.put("format", JSONObject().put("type", "json_schema").put("schema", it.getJSONObject("schema")))
        }
        return JSONObject()
            .put("model", responses.getString("model"))
            .put("max_tokens", MAX_TOKENS)
            .apply { responses.optString("instructions").takeIf(String::isNotEmpty)?.let { put("system", it) } }
            .put("messages", messages)
            .apply { if (outputConfig.length() > 0) put("output_config", outputConfig) }
    }

    /** True when [request] names an effort, which models before Claude 4.6 reject with HTTP 400. */
    fun hasEffort(request: JSONObject): Boolean = request.optJSONObject("output_config")?.has("effort") == true

    fun withoutEffort(request: JSONObject): JSONObject = JSONObject(request.toString()).apply {
        val config = optJSONObject("output_config") ?: return@apply
        config.remove("effort")
        if (config.length() == 0) remove("output_config")
    }

    /**
     * The Responses shape of a Messages answer: its text as one output message, complete only when
     * the model ended its turn. A cut-off or refused answer is incomplete, never partial text.
     */
    fun response(messages: JSONObject): JSONObject {
        val text = messages.optJSONArray("content")?.let { content ->
            (0 until content.length()).mapNotNull { content.optJSONObject(it) }
                .filter { it.optString("type") == "text" }.joinToString("") { it.optString("text") }
        }.orEmpty()
        val completed = messages.optString("stop_reason") in setOf("end_turn", "stop_sequence")
        return JSONObject()
            .put("status", if (completed) "completed" else "incomplete")
            .put("output", JSONArray().apply {
                if (completed) put(JSONObject().put("type", "message").put("role", "assistant")
                    .put("content", JSONArray().put(JSONObject().put("type", "output_text").put("text", text))))
            })
    }

    /**
     * Prepares a request Koog's Anthropic client wrote for a spoken command: each tool gets the
     * schema its server wrote, with the app's `then` argument (Koog's own descriptors cannot express
     * all of JSON Schema), the answer gets room, and the effort is low, as on the OpenAI route.
     */
    fun agentRequest(body: JSONObject, schemas: Map<String, String>): JSONObject = body.apply {
        optJSONArray("tools")?.let { tools ->
            for (index in 0 until tools.length()) {
                val tool = tools.optJSONObject(index) ?: continue
                schemas[tool.optString("name")]?.let { tool.put("input_schema", AssistantCommand.parameters(it)) }
            }
        }
        put("max_tokens", MAX_TOKENS)
        put("output_config", (optJSONObject("output_config") ?: JSONObject()).put("effort", "low"))
    }
}
