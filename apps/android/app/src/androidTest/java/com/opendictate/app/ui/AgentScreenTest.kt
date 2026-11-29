package com.opendictate.app.ui

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.core.os.LocaleListCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModelProvider
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.opendictate.app.MainActivity
import com.opendictate.app.R
import com.opendictate.app.data.McpServerIcons
import com.opendictate.app.model.AppTheme
import com.opendictate.app.model.McpAuth
import com.opendictate.app.model.McpServer
import com.opendictate.app.model.McpTool
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Rule
import org.junit.Test

/**
 * Pass `mcpLocale` (en or ru), `mcpScreenshot` (a file name prefix) and optionally `mcpTheme` (an
 * [AppTheme] name) as instrumentation arguments. The registry test searches the real MCP Registry.
 */
class AgentScreenTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private fun label(id: Int) = compose.activity.getString(id)
    private val arguments = InstrumentationRegistry.getArguments()
    private val shot: String? = arguments.getString("mcpScreenshot")

    @Test fun tryingACommandKeepsRunAboveTheKeyboardAndTheNoteExampleFitsOneLine() {
        val model = start()
        val server = McpServer(SERVER_ID, "T3 Code", "https://macbook.t3.home.arpa/mcp", McpAuth.BROWSER, trustDeviceCertificates = true)
            .withTools(listOf(McpTool("t3_thread_launch", "Start a thread", "{}")))
        compose.runOnUiThread { model.saveMcpServer(server, null) }
        try {
            compose.onNodeWithText(label(R.string.agent_commands_title)).performScrollTo().performClick()
            compose.onNode(hasSetTextAction()).performScrollTo().performClick()
            compose.waitUntil(10_000) { imeBottom() > 0 }
            compose.onNode(hasSetTextAction()).performTextInput("create a new thread with the text ping")
            // The keyboard slides in and the list follows it.
            SystemClock.sleep(1_000)
            compose.waitForIdle()
            val run = compose.onNodeWithContentDescription(label(R.string.mcp_try_run)).fetchSemanticsNode().boundsInWindow
            val visibleBottom = compose.activity.window.decorView.height - imeBottom()
            assertTrue("Run ends at ${run.bottom}, the keyboard starts at $visibleBottom", run.bottom <= visibleBottom)
            compose.onNodeWithContentDescription(label(R.string.mcp_try_run)).assertIsEnabled()
            shot?.let { capture("$it-try-keyboard") }

            Espresso.closeSoftKeyboard()
            compose.onNodeWithContentDescription(compose.activity.getString(R.string.mcp_server_edit, server.name)).performScrollTo().performClick()
            // A server that trusts device certificates opens with More settings shown.
            compose.onNodeWithText(label(R.string.mcp_server_trust)).assertExists()
            val example = compose.onNodeWithText(label(R.string.mcp_server_hint_example), useUnmergedTree = true)
            example.performScrollTo()
            val layouts = mutableListOf<TextLayoutResult>()
            example.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertEquals("The note's example must not wrap", 1, layouts.single().lineCount)
            compose.waitForIdle()
            SystemClock.sleep(500)
            shot?.let { capture("$it-server-sheet") }
        } finally {
            compose.runOnUiThread { model.deleteMcpServer(SERVER_ID) }
        }
    }

    @Test fun oneRowSelectsOrClearsEveryTool() {
        val model = start()
        val server = McpServer(SERVER_ID, "T3 Code", "https://macbook.t3.home.arpa/mcp", McpAuth.BROWSER)
            .withTools(listOf(McpTool("t3_thread_launch", "Start a thread", "{}"), McpTool("t3_thread_list", "List threads", "{}")))
        compose.runOnUiThread { model.saveMcpServer(server, null) }
        fun enabled() = model.state.value.mcpServers.single { it.id == SERVER_ID }.enabledTools
        try {
            compose.onNodeWithText(label(R.string.agent_commands_title)).performScrollTo().performClick()
            shot?.let { settle(); capture("$it-servers") }
            compose.onNodeWithText(label(R.string.mcp_server_tools_title)).performScrollTo().performClick()
            val all = compose.onNode(hasText(label(R.string.mcp_server_all_tools)) and hasClickAction())
            all.assertIsOn()
            all.performClick()
            compose.waitForIdle()
            assertEquals(emptySet<String>(), enabled())
            all.assertIsOff()
            compose.onNodeWithText("t3_thread_list").performScrollTo()
            SystemClock.sleep(300)
            shot?.let { capture("$it-tools-cleared") }
            compose.onNodeWithText("t3_thread_list").performClick()
            compose.waitForIdle()
            all.assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.Indeterminate))
            all.performClick()
            compose.waitForIdle()
            assertEquals(setOf("t3_thread_launch", "t3_thread_list"), enabled())
            all.assertIsOn()
            compose.onNodeWithText("t3_thread_list").performScrollTo()
            SystemClock.sleep(300)
            shot?.let { capture("$it-tools-all") }
        } finally {
            compose.runOnUiThread { model.deleteMcpServer(SERVER_ID) }
        }
    }

    @Test fun aServerFoundInTheRegistryFillsTheForm() {
        val model = start()
        try {
            findAndPick()
            compose.onNodeWithText(label(R.string.action_save)).performClick()
            // The saved icon is written to the phone and shown on the server's card.
            compose.waitUntil(30_000) { model.state.value.mcpServers.any { it.url == TODOIST && it.id in model.state.value.mcpIcons } }
            val saved = model.state.value.mcpServers.single { it.url == TODOIST }.id
            assertTrue("The icon is on the phone", McpServerIcons(compose.activity).load(listOf(saved)).isNotEmpty())
            settle()
            shot?.let { capture("$it-registry-saved") }
            compose.runOnUiThread { model.deleteMcpServer(saved) }
            assertTrue("The icon goes with its server", McpServerIcons(compose.activity).load(listOf(saved)).isEmpty())
        } finally {
            compose.runOnUiThread {
                model.state.value.mcpServers.filter { it.url == TODOIST }.forEach { model.deleteMcpServer(it.id) }
            }
        }
    }

    @Test fun aServerEnteredByHandIsDeletedOnlyAfterConfirmation() {
        val model = start()
        fun added() = model.state.value.mcpServers.filter { it.url == MANUAL }
        try {
            compose.onNodeWithText(label(R.string.agent_commands_title)).performScrollTo().performClick()
            val empty = model.state.value.mcpServers.isEmpty()
            if (empty) shot?.let { settle(); capture("$it-empty") }
            compose.onNodeWithText(label(if (empty) R.string.mcp_servers_find else R.string.mcp_server_add)).performScrollTo().performClick()
            // Until a server is picked or the address is typed, there is nothing to save.
            compose.onNodeWithText(label(R.string.action_save)).assertDoesNotExist()
            shot?.let { settle(); capture("$it-add-sheet") }
            compose.onNodeWithText(label(R.string.mcp_server_manual)).performClick()
            compose.onNode(hasSetTextAction() and hasText(label(R.string.mcp_server_name))).performTextInput("Notes")
            compose.onNode(hasSetTextAction() and hasText(label(R.string.mcp_server_url))).performTextInput(MANUAL)
            Espresso.closeSoftKeyboard()
            shot?.let { settle(); capture("$it-add-manual") }
            compose.onNodeWithText(label(R.string.action_save)).performClick()
            compose.waitUntil(5_000) { added().isNotEmpty() }

            compose.onNodeWithContentDescription(compose.activity.getString(R.string.mcp_server_edit, "Notes")).performScrollTo().performClick()
            compose.onNodeWithText(label(R.string.mcp_server_delete_server)).performScrollTo().performClick()
            shot?.let { settle(); capture("$it-delete-confirm") }
            compose.onNodeWithText(label(R.string.action_cancel)).performClick()
            compose.waitForIdle()
            assertEquals(1, added().size)
            compose.onNodeWithText(label(R.string.mcp_server_delete_server)).performScrollTo().performClick()
            compose.onNodeWithText(label(R.string.mcp_server_delete)).performClick()
            compose.waitUntil(5_000) { added().isEmpty() }
        } finally {
            compose.runOnUiThread {
                added().forEach { model.deleteMcpServer(it.id) }
            }
        }
    }

    private fun findAndPick() {
        compose.onNodeWithText(label(R.string.agent_commands_title)).performScrollTo().performClick()
        val add = if (model().state.value.mcpServers.isEmpty()) R.string.mcp_servers_find else R.string.mcp_server_add
        compose.onNodeWithText(label(add)).performScrollTo().performClick()
        val search = compose.onNode(hasSetTextAction() and hasText(label(R.string.mcp_registry_search)))

        search.performTextInput("notion")
        awaitResult("notion.com")
        Espresso.closeSoftKeyboard()
        settle()
        shot?.let { capture("$it-registry-notion") }

        search.performTextClearance()
        search.performTextInput("todoist")
        awaitResult("todoist.net")
        Espresso.closeSoftKeyboard()
        settle()
        shot?.let { capture("$it-registry-todoist") }

        compose.onNodeWithText("todoist.net", useUnmergedTree = true).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Todoist").assertExists()
        compose.onNodeWithContentDescription(label(R.string.mcp_server_other)).assertExists()
        compose.onNodeWithText(label(R.string.action_save)).assertIsEnabled()
        settle()
        shot?.let { capture("$it-registry-picked") }
    }

    /** The registry is on the network; its answer and the icons take a moment. */
    private fun awaitResult(publisher: String) {
        compose.waitUntil(30_000) { compose.onAllNodesWithText(publisher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }

    /** Icons arrive after the results; the test clock recomposes only when idled, then a frame is drawn. */
    private fun settle() {
        SystemClock.sleep(2_500)
        compose.waitForIdle()
        SystemClock.sleep(500)
    }

    private fun model() = ViewModelProvider(compose.activity)[MainViewModel::class.java]
    private var theme: AppTheme? = null

    /** Applies the requested language and theme; the theme is restored after the test. */
    private fun start(): MainViewModel {
        compose.runOnUiThread { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(arguments.getString("mcpLocale", "en"))) }
        // A new language recreates the activity by itself; let that finish before recreating it again.
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        compose.activityRule.scenario.recreate()
        val model = model()
        theme = model.state.value.theme
        arguments.getString("mcpTheme")?.let { name -> compose.runOnUiThread { model.selectTheme(AppTheme.valueOf(name)) } }
        return model
    }

    @After fun restoreTheme() {
        theme?.let { previous -> compose.runOnUiThread { model().selectTheme(previous) } }
    }

    private fun imeBottom(): Int {
        val insets = ViewCompat.getRootWindowInsets(compose.activity.window.decorView) ?: return 0
        return insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
    }

    /** The whole screen, so the keyboard and the sheet's own window are in the picture. */
    private fun capture(name: String) {
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(compose.activity.getExternalFilesDir(null), "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    private companion object {
        const val SERVER_ID = "mcp-screen-test"
        const val TODOIST = "https://ai.todoist.net/mcp"
        const val MANUAL = "https://notes.example.com/mcp"
    }
}
