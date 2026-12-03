package com.opendictate.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.opendictate.app.scenario.FakeAndroidKeyStore
import java.io.File
import java.security.KeyStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What the retired AI agent left on the phone goes once; everything else stays. */
@RunWith(RobolectricTestRunner::class)
class RetiredAgentDataTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val settings = context.getSharedPreferences("opendictate_settings", Context.MODE_PRIVATE)

    @Before fun startFromAnUpdate() {
        FakeAndroidKeyStore.install()
        // The application already ran the cleanup on its own thread when it started; wait for it
        // and start again as a phone updated from a version with the agent.
        val deadline = System.currentTimeMillis() + 5_000
        while (!settings.getBoolean(DONE, false) && System.currentTimeMillis() < deadline) Thread.sleep(10)
        settings.edit().remove(DONE).commit()
    }

    @Test fun `server tokens, icons and settings of the agent are deleted while the rest stays`() {
        SecureApiKeyStore(context).save("openai-key", durable = true)
        SecureApiKeyStore(context, SettingsStore.TEXT_API_KEY_NAMESPACE).save("own-key", durable = true)
        SecureApiKeyStore(context, "_mcp_tasks").save("mcp-token", durable = true)
        val icons = File(context.filesDir, "mcp_icons").apply { mkdirs() }
        File(icons, "tasks.png").writeBytes(byteArrayOf(1, 2, 3))
        settings.edit().putString("mcp_servers", """[{"id":"tasks","name":"Tasks","url":"https://mcp.invalid/mcp"}]""")
            .putString("agent_model", "gpt-6.2-sol")
            .putBoolean("mcp_commands_available", true).putBoolean("mcp_long_lists_enabled", true)
            .putBoolean("floating_button_visible", false).commit()

        RetiredAgentData.remove(context)

        assertNull(SecureApiKeyStore(context, "_mcp_tasks").get())
        assertFalse(keyAliases().any { it.contains("_mcp_") })
        assertFalse(icons.exists())
        for (key in listOf("mcp_servers", "agent_model", "mcp_commands_available", "mcp_long_lists_enabled")) {
            assertFalse(key, settings.contains(key))
        }
        assertEquals("openai-key", SecureApiKeyStore(context).get())
        assertEquals("own-key", SecureApiKeyStore(context, SettingsStore.TEXT_API_KEY_NAMESPACE).get())
        assertFalse(settings.getBoolean("floating_button_visible", true))
    }

    @Test fun `the cleanup runs once`() {
        RetiredAgentData.remove(context)
        SecureApiKeyStore(context, "_mcp_later").save("token", durable = true)

        RetiredAgentData.remove(context)

        assertTrue(SecureApiKeyStore(context, "_mcp_later").hasKey())
    }

    private companion object { const val DONE = "agent_data_removed" }

    private fun keyAliases(): List<String> =
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.aliases().toList()
}
