package com.opendictate.app.model

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class McpRegistryTest {
    private fun item(
        name: String,
        remotes: List<JSONObject>,
        title: String? = null,
        icons: List<JSONObject> = emptyList(),
        status: String = "active",
    ) = JSONObject()
        .put("server", JSONObject().put("name", name).put("description", "About $name").apply { title?.let { put("title", it) } }
            .put("remotes", JSONArray(remotes)).apply { if (icons.isNotEmpty()) put("icons", JSONArray(icons)) })
        .put("_meta", JSONObject().put("io.modelcontextprotocol.registry/official", JSONObject().put("status", status)))

    private fun remote(url: String, type: String = "streamable-http", vararg headers: JSONObject) =
        JSONObject().put("type", type).put("url", url).apply { if (headers.isNotEmpty()) put("headers", JSONArray(headers.toList())) }

    private fun header(name: String, required: Boolean) = JSONObject().put("name", name).put("isRequired", required)

    private fun icon(src: String, mime: String? = null, sizes: List<String> = emptyList(), theme: String? = null) = JSONObject().put("src", src)
        .apply { mime?.let { put("mimeType", it) }; if (sizes.isNotEmpty()) put("sizes", JSONArray(sizes)); theme?.let { put("theme", it) } }

    private fun page(vararg items: JSONObject) = JSONObject().put("servers", JSONArray(items.toList())).toString()

    @Test
    fun theServicesOwnDomainComesFirstThenVerifiedDomainsThenGitHubAccounts() {
        val results = McpRegistry.results(page(
            item("ai.smithery/smithery-notion", listOf(remote("https://server.smithery.ai/@smithery/notion/mcp"))),
            item("com.notion/mcp", listOf(remote("https://mcp.notion.com/mcp"), remote("https://mcp.notion.com/sse", "sse"))),
            item("io.github.someone/notion-mcp", listOf(remote("https://notion.someone.dev/mcp"))),
            item("com.insightfulpipe/notion", listOf(remote("https://notion.insightfulmcp.com/"))),
        ), "Notion")
        assertEquals(listOf("com.notion/mcp", "ai.smithery/smithery-notion", "com.insightfulpipe/notion", "io.github.someone/notion-mcp"),
            results.map { it.name })
        val notion = results.first()
        assertEquals("https://mcp.notion.com/mcp", notion.url)
        assertEquals("notion.com", notion.publisher)
        assertEquals("Notion", notion.title)
        assertEquals(McpAuth.BROWSER, notion.auth)
    }

    @Test
    fun onlyServersThisAppCanReachAreOffered() {
        val results = McpRegistry.results(page(
            item("com.sse/only", listOf(remote("https://sse.example/sse", "sse"))),
            item("com.plain/http", listOf(remote("http://plain.example/mcp"))),
            item("com.tenant/mcp", listOf(remote("https://{tenant}.tenant.example/mcp"))),
            item("com.custom/header", listOf(remote("https://custom.example/mcp", "streamable-http", header("X-Api-Key", true)))),
            item("com.old/mcp", listOf(remote("https://old.example/mcp")), status = "deprecated"),
            item("com.package/only", emptyList()),
            item("com.optional/header", listOf(remote("https://optional.example/mcp", "streamable-http", header("X-Region", false)))),
        ), "")
        assertEquals(listOf("com.optional/header"), results.map { it.name })
    }

    @Test
    fun aRequiredBearerTokenChoosesTokenSignIn() {
        val results = McpRegistry.results(page(
            item("com.keyed/mcp", listOf(remote("https://keyed.example/mcp", "streamable-http", header("Authorization", true)))),
            item("com.either/mcp", listOf(remote("https://either.example/mcp", "streamable-http", header("authorization", false)))),
        ), "")
        assertEquals(listOf(McpAuth.TOKEN, McpAuth.BROWSER), results.map { it.auth })
    }

    @Test
    fun publishersAndTitlesAreReadFromTheName() {
        assertEquals("linear.app", McpRegistry.publisher("app.linear/linear"))
        assertEquals("nova.civai.co", McpRegistry.publisher("co.civai.nova/mcp-linear"))
        assertEquals("github.com/someone", McpRegistry.publisher("io.github.someone/notion-mcp"))
        assertEquals("Todoist", McpRegistry.titleFromName("net.todoist/mcp"))
        assertEquals("Notion url shape", McpRegistry.titleFromName("io.github.someone/notion-url-shape"))
        assertEquals("Mcp", McpRegistry.titleFromName("io.github.someone/mcp"))
        val titled = McpRegistry.results(page(item("net.todoist/mcp", listOf(remote("https://ai.todoist.net/mcp")), title = "Todoist")), "todoist")
        assertEquals("Todoist", titled.single().title)
    }

    @Test
    fun aRasterIconNearTheDrawnSizeIsChosenForTheTheme() {
        val entry = McpRegistry.results(page(item("com.icons/mcp", listOf(remote("https://icons.example/mcp")), icons = listOf(
            icon("https://icons.example/icon.svg", "image/svg+xml", listOf("any")),
            icon("http://icons.example/plain.png", "image/png", listOf("128x128")),
            icon("https://icons.example/small.png", "image/png", listOf("32x32")),
            icon("https://icons.example/large.png", "image/png", listOf("512x512")),
            icon("https://icons.example/fit.webp?v=2", sizes = listOf("180x180")),
            icon("https://icons.example/dark.png", "image/png", listOf("512x512"), theme = "dark"),
            icon("https://icons.example/light.png", "image/png", listOf("512x512"), theme = "light"),
        ))), "").single()
        // The SVG and the plain-HTTP icon are dropped.
        assertEquals(5, entry.icons.size)
        assertEquals("https://icons.example/fit.webp?v=2", entry.icon(dark = false)?.url)
        assertEquals("https://icons.example/fit.webp?v=2", entry.icon(dark = true)?.url)
        val themed = entry.copy(icons = entry.icons.filter { it.theme != null })
        assertEquals("https://icons.example/dark.png", themed.icon(dark = true)?.url)
        assertEquals("https://icons.example/light.png", themed.icon(dark = false)?.url)
        assertNull(entry.copy(icons = emptyList()).icon(dark = false))
    }

    @Test
    fun thePickedIconIsKeptOnlyWithThePickedAddress() {
        val icon = "https://app.todoist.com/apple-touch-icon.png"
        assertEquals(icon, McpRegistry.iconToKeep("https://ai.todoist.net/mcp", icon, " https://ai.todoist.net/mcp "))
        assertNull(McpRegistry.iconToKeep("https://ai.todoist.net/mcp", icon, "https://my.todoist.example/mcp"))
        assertNull(McpRegistry.iconToKeep(null, null, "https://ai.todoist.net/mcp"))
        assertNull(McpRegistry.iconToKeep("https://mcp.notion.com/mcp", null, "https://mcp.notion.com/mcp"))
    }

    @Test
    fun unreadableAnswersGiveNoResults() {
        assertEquals(emptyList<McpRegistryEntry>(), McpRegistry.results("not json", "notion"))
        assertEquals(emptyList<McpRegistryEntry>(), McpRegistry.results("{}", "notion"))
    }
}
