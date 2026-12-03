package com.opendictate.app.data

import android.app.NotificationManager
import android.content.Context
import androidx.core.content.edit
import androidx.core.content.pm.ShortcutManagerCompat
import java.io.File
import java.security.KeyStore
import org.json.JSONArray

/**
 * Deletes what the retired AI agent left on the phone: MCP server tokens and their Keystore keys,
 * server icons, the servers and agent model in settings, the agent's notifications and its launcher
 * shortcut. Runs once; each step tolerates data that is already gone.
 */
object RetiredAgentData {
    fun remove(context: Context) {
        val settings = context.getSharedPreferences(SettingsStore.FILE_NAME, Context.MODE_PRIVATE)
        if (settings.getBoolean(KEY_REMOVED, false)) return
        // Each server's token sat in its own preferences file under its own Keystore key. The stored
        // server list names them; files left by servers missing from it are found by name.
        val listed = runCatching {
            val servers = JSONArray(settings.getString(KEY_SERVERS, null) ?: "[]")
            (0 until servers.length()).mapNotNull { servers.optJSONObject(it)?.optString("id")?.takeIf(String::isNotEmpty) }
        }.getOrDefault(emptyList()).map { MCP_NAMESPACE + it }
        val found = File(context.applicationInfo.dataDir, "shared_prefs").listFiles().orEmpty()
            .map { it.name.removeSuffix(".xml").removePrefix(SecureApiKeyStore.FILE_NAME) }
            .filter { it.startsWith(MCP_NAMESPACE) }
        for (namespace in (listed + found).distinct()) {
            runCatching { SecureApiKeyStore(context, namespace).clear() }
            runCatching { context.deleteSharedPreferences(SecureApiKeyStore.FILE_NAME + namespace) }
        }
        runCatching {
            val keyStore = KeyStore.getInstance(SecureApiKeyStore.KEYSTORE).apply { load(null) }
            keyStore.aliases().toList().filter { it.startsWith(SecureApiKeyStore.KEY_ALIAS + MCP_NAMESPACE) }
                .forEach { runCatching { keyStore.deleteEntry(it) } }
        }
        File(context.filesDir, "mcp_icons").deleteRecursively()
        runCatching {
            context.getSystemService(NotificationManager::class.java)?.run {
                cancel(AGENT_NOTIFICATION_ID)
                deleteNotificationChannel(AGENT_CHANNEL_ID)
            }
        }
        runCatching {
            ShortcutManagerCompat.removeDynamicShortcuts(context, listOf(AGENT_SHORTCUT_ID))
            ShortcutManagerCompat.disableShortcuts(context, listOf(AGENT_SHORTCUT_ID), null)
        }
        settings.edit {
            RETIRED_SETTINGS.forEach(::remove)
            putBoolean(KEY_REMOVED, true)
        }
    }

    private const val KEY_REMOVED = "agent_data_removed"
    private const val KEY_SERVERS = "mcp_servers"
    private const val MCP_NAMESPACE = "_mcp_"
    private const val AGENT_CHANNEL_ID = "assistant_commands"
    private const val AGENT_NOTIFICATION_ID = 44
    private const val AGENT_SHORTCUT_ID = "agent_command"
    private val RETIRED_SETTINGS = listOf("agent_model", KEY_SERVERS, "mcp_long_lists_enabled", "mcp_commands_available")
}
