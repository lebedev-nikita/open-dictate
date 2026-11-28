package com.opendictate.app.model

import org.json.JSONArray
import org.json.JSONObject

/** An icon a registry entry offers; [sizes] are as written, such as "180x180" or "any". */
data class McpRegistryIcon(val url: String, val sizes: List<String>, val theme: String?)

/**
 * A server from the official MCP Registry that this app can add: a Streamable HTTP address it can
 * reach as written. [publisher] is the namespace the registry verified, written as a domain, so the
 * service's own server can be told from others that proxy it.
 */
data class McpRegistryEntry(
    val name: String,
    val title: String,
    val publisher: String,
    val description: String,
    val url: String,
    val auth: McpAuth,
    val icons: List<McpRegistryIcon>,
) {
    /** The raster icon nearest [McpRegistry.ICON_PIXELS], preferring one drawn for the current theme. */
    fun icon(dark: Boolean): McpRegistryIcon? {
        val wanted = if (dark) "dark" else "light"
        return icons.minWithOrNull(compareBy<McpRegistryIcon>({ if (it.theme == null || it.theme == wanted) 0 else 1 }, { sizeDistance(it.sizes) }))
    }

    private fun sizeDistance(sizes: List<String>): Int = sizes.minOfOrNull { size ->
        val pixels = size.substringBefore('x').toIntOrNull() ?: return@minOfOrNull 0
        // A larger icon scales down cleanly; a smaller one blurs.
        if (pixels >= McpRegistry.ICON_PIXELS) pixels - McpRegistry.ICON_PIXELS else (McpRegistry.ICON_PIXELS - pixels) * 4
    } ?: McpRegistry.ICON_PIXELS
}

/** Reads search results of the official MCP Registry (`/v0.1/servers`). */
object McpRegistry {
    const val SEARCH_URL = "https://registry.modelcontextprotocol.io/v0.1/servers"

    /** Results the registry returns for one search; the most relevant are kept after ranking. */
    const val SEARCH_LIMIT = 100

    /** The icon is drawn at 40 dp; this many pixels stay sharp on dense screens. */
    const val ICON_PIXELS = 128

    /**
     * Servers from one page of results that this app can add, ranked for [query]: first the
     * service's own domain, then other verified domains, then GitHub accounts.
     */
    fun results(json: String, query: String): List<McpRegistryEntry> {
        val servers = runCatching { JSONObject(json).optJSONArray("servers") }.getOrNull() ?: return emptyList()
        val wanted = query.lowercase().filter(Char::isLetterOrDigit)
        val entries = (0 until servers.length()).mapNotNull { servers.optJSONObject(it)?.let(::entry) }.distinctBy { it.name }
        return entries.withIndex().sortedWith(compareBy({ rank(it.value, wanted) }, { it.index })).map { it.value }
    }

    private fun entry(item: JSONObject): McpRegistryEntry? {
        val status = item.optJSONObject("_meta")?.optJSONObject(OFFICIAL)?.optString("status")
        if (!status.isNullOrEmpty() && status != "active") return null
        val server = item.optJSONObject("server") ?: return null
        val name = server.optString("name").ifBlank { return null }
        val remotes = server.optJSONArray("remotes") ?: return null
        val remote = remotes.objects().firstOrNull { it.optString("type") == "streamable-http" && usable(it) } ?: return null
        return McpRegistryEntry(
            name = name,
            title = server.optString("title").trim().ifEmpty { titleFromName(name) },
            publisher = publisher(name),
            description = server.optString("description").trim(),
            url = remote.optString("url").trim(),
            auth = if (remote.optJSONArray("headers").objects().any { it.isAuthorization() && it.optBoolean("isRequired") }) McpAuth.TOKEN else McpAuth.BROWSER,
            icons = server.optJSONArray("icons").objects().mapNotNull(::icon),
        )
    }

    /** An address with no placeholders, and no required header other than the bearer token this app sends. */
    private fun usable(remote: JSONObject): Boolean {
        val url = remote.optString("url").trim()
        if (!McpServer.isValidUrl(url) || '{' in url) return false
        return remote.optJSONArray("headers").objects().none { it.optBoolean("isRequired") && !it.isAuthorization() }
    }

    private fun JSONObject.isAuthorization() = optString("name").equals("Authorization", ignoreCase = true)

    /** Android decodes these formats itself; SVG would need a renderer the app does not carry. */
    private fun icon(json: JSONObject): McpRegistryIcon? {
        val url = json.optString("src").trim()
        if (!url.startsWith("https://", ignoreCase = true)) return null
        val type = json.optString("mimeType").lowercase()
        val raster = if (type.isNotEmpty()) type in RASTER_TYPES else url.substringBefore('?').substringAfterLast('.').lowercase() in RASTER_EXTENSIONS
        if (!raster) return null
        val sizes = json.optJSONArray("sizes")
        return McpRegistryIcon(url, (0 until (sizes?.length() ?: 0)).mapNotNull { sizes?.optString(it)?.ifBlank { null } },
            json.optString("theme").ifBlank { null })
    }

    /** The icon of the entry the user picked, kept only while the form still holds that entry's address. */
    fun iconToKeep(pickedUrl: String?, pickedIcon: String?, url: String): String? =
        pickedIcon?.takeIf { pickedUrl != null && pickedUrl == url.trim() }

    /** `com.notion/mcp` is published by notion.com; `io.github.someone/x` by github.com/someone. */
    fun publisher(name: String): String {
        val namespace = name.substringBefore('/')
        if (namespace.startsWith(GITHUB)) return "github.com/" + namespace.removePrefix(GITHUB)
        return namespace.split('.').reversed().joinToString(".")
    }

    /** A name without a title: its own part, or the publisher's when that part is generic. */
    fun titleFromName(name: String): String {
        val part = name.substringAfter('/', name)
        val namespace = name.substringBefore('/')
        val words = if (part.lowercase() in GENERIC && !namespace.startsWith(GITHUB)) namespace.split('.').getOrElse(1) { part } else part
        return words.replace('-', ' ').replace('_', ' ').trim().replaceFirstChar { it.uppercase() }
    }

    private fun rank(entry: McpRegistryEntry, query: String): Int {
        val namespace = entry.name.substringBefore('/')
        if (namespace.startsWith(GITHUB)) return 2
        return if (query.isNotEmpty() && namespace.split('.').getOrNull(1)?.filter(Char::isLetterOrDigit) == query) 0 else 1
    }

    private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull(::optJSONObject)

    private const val OFFICIAL = "io.modelcontextprotocol.registry/official"
    private const val GITHUB = "io.github."
    private val GENERIC = setOf("mcp", "mcp-server", "server", "remote", "remote-mcp", "mcp-remote")
    private val RASTER_TYPES = setOf("image/png", "image/jpeg", "image/jpg", "image/webp")
    private val RASTER_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp")
}
