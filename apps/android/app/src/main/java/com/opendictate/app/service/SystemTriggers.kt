package com.opendictate.app.service

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.KeyguardManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.opendictate.app.R
import com.opendictate.app.ui.AgentCommandActivity
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Triggers that Android recognizes itself and hands to the app: the accessibility shortcut, swipes
 * on the fingerprint sensor, the assistant gesture and the launcher shortcut. Phone settings for
 * back taps, squeezes or a held power button start the assistant, an app or a shortcut, so they
 * reach the agent through these.
 */
internal object SystemTriggers {
    /** Whether the sensor reports swipes; null unless a swipe is bound and the service runs. */
    val fingerprintAvailable = MutableStateFlow<Boolean?>(null)

    /** Locked behind a PIN, pattern or password; a swipe-only lock screen does not count. */
    fun isLocked(context: Context): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isDeviceLocked == true

    fun hasFingerprintSensor(context: Context): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)

    fun isShortcutServiceEnabled(context: Context): Boolean = isServiceEnabled(context, AccessibilityShortcutService::class.java)

    fun isServiceEnabled(context: Context, service: Class<*>): Boolean =
        context.getSystemService(AccessibilityManager::class.java)
            .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { it.resolveInfo.serviceInfo.let { info -> info.packageName == context.packageName && info.name == service.name } }

    /** Whether the user chose OpenDictate as Android's digital assistant. */
    fun isAssistant(context: Context): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        context.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_ASSISTANT) == true
    } else {
        Settings.Secure.getString(context.contentResolver, LEGACY_ASSISTANT_SETTING)
            ?.let(ComponentName::unflattenFromString)?.packageName == context.packageName
    }

    /** Android's choice of digital assistant, or its default apps where that screen is missing. */
    fun assistantSettingsIntent(context: Context): Intent =
        listOf(Settings.ACTION_VOICE_INPUT_SETTINGS, Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, Settings.ACTION_SETTINGS)
            .map { Intent(it).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            .first { it.resolveActivity(context.packageManager) != null || it.action == Settings.ACTION_SETTINGS }

    fun accessibilitySettingsIntent(): Intent =
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Offers the agent in the launcher's shortcuts while it has a tool to call. */
    fun syncAgentShortcut(context: Context, available: Boolean) {
        runCatching {
            if (!available) return ShortcutManagerCompat.removeDynamicShortcuts(context, listOf(AGENT_SHORTCUT_ID))
            ShortcutManagerCompat.pushDynamicShortcut(context, ShortcutInfoCompat.Builder(context, AGENT_SHORTCUT_ID)
                .setShortLabel(context.getString(R.string.agent_shortcut_short))
                .setLongLabel(context.getString(R.string.agent_shortcut_long))
                .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_shortcut_agent_command))
                .setIntent(Intent(context, AgentCommandActivity::class.java).setAction(AgentCommandActivity.ACTION_SHORTCUT))
                .build())
        }
    }

    private const val AGENT_SHORTCUT_ID = "agent_command"
    /** `Settings.Secure.ASSISTANT` before roles; hidden, but readable on those versions. */
    private const val LEGACY_ASSISTANT_SETTING = "assistant"
}
