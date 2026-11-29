package com.opendictate.app.service

import android.app.Application
import android.content.ComponentName
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class SystemTriggersTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Test fun `a phone without a fingerprint sensor reports no swipes`() {
        shadowOf(context.packageManager).setSystemFeature(PackageManager.FEATURE_FINGERPRINT, false)
        assertFalse(SystemTriggers.reportsFingerprintSwipes(context))
    }

    /** Android's own default, which phones with a sensor that swipes override. */
    @Test fun `a sensor that Android takes no swipes from reports none`() {
        shadowOf(context.packageManager).setSystemFeature(PackageManager.FEATURE_FINGERPRINT, true)
        assertFalse(SystemTriggers.reportsFingerprintSwipes(context))
    }

    @Test fun `accessibility settings are asked to show the shortcut service`() {
        val intent = SystemTriggers.accessibilitySettingsIntent(context)
        val service = ComponentName(context, AccessibilityShortcutService::class.java).flattenToString()
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, intent.action)
        assertEquals(service, intent.getStringExtra(":settings:fragment_args_key"))
        assertEquals(service, intent.getBundleExtra(":settings:show_fragment_args")?.getString(":settings:fragment_args_key"))
    }
}
