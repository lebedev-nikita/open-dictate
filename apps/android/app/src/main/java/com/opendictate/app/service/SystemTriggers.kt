package com.opendictate.app.service

import android.accessibilityservice.AccessibilityServiceInfo
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Triggers that Android recognizes itself and hands to the app: the accessibility shortcut and
 * swipes on the fingerprint sensor.
 */
internal object SystemTriggers {
    /** Whether the sensor reports swipes; null unless a swipe is bound and the service runs. */
    val fingerprintAvailable = MutableStateFlow<Boolean?>(null)

    /**
     * Whether the phone's sensor can report swipes, known without asking for them. Android passes
     * swipes on only where the phone's `config_fingerprintSupportsGestures` is set, which few sensors
     * under the screen or in the power button have; a phone that hides the value counts as able.
     */
    @SuppressLint("DiscouragedApi")
    fun reportsFingerprintSwipes(context: Context): Boolean {
        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)) return false
        val id = context.resources.getIdentifier("config_fingerprintSupportsGestures", "bool", "android")
        return id == 0 || context.resources.getBoolean(id)
    }

    fun isShortcutServiceEnabled(context: Context): Boolean = isServiceEnabled(context, AccessibilityShortcutService::class.java)

    fun isServiceEnabled(context: Context, service: Class<*>): Boolean =
        context.getSystemService(AccessibilityManager::class.java)
            .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { it.resolveInfo.serviceInfo.let { info -> info.packageName == context.packageName && info.name == service.name } }

    /**
     * Android's accessibility settings. Android opens a service's own page only for the system, so
     * the extras ask its list to scroll to the shortcut service; settings that ignore them open the list.
     */
    fun accessibilitySettingsIntent(context: Context): Intent {
        val service = ComponentName(context, AccessibilityShortcutService::class.java).flattenToString()
        return Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(SETTINGS_ROW_KEY, service)
            .putExtra(SETTINGS_ROW_ARGUMENTS, Bundle().apply { putString(SETTINGS_ROW_KEY, service) })
    }

    /** The row for Android's Settings to scroll to and highlight; its list keys services by component. */
    private const val SETTINGS_ROW_KEY = ":settings:fragment_args_key"
    private const val SETTINGS_ROW_ARGUMENTS = ":settings:show_fragment_args"
}
