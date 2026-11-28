package com.opendictate.app.service

import android.accessibilityservice.AccessibilityButtonController
import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import com.opendictate.app.R

/**
 * Receives Android's accessibility button, gesture and volume-key shortcut and passes each use to
 * [OpenDictateAccessibilityService], which runs the action bound to it. Android ties a service that
 * asks for the shortcut to that shortcut, turning it on and off with it, so the main service never
 * asks. This one reads no events, windows or keys.
 */
class AccessibilityShortcutService : AccessibilityService() {
    private val callback = object : AccessibilityButtonController.AccessibilityButtonCallback() {
        override fun onClicked(controller: AccessibilityButtonController) {
            val service = OpenDictateAccessibilityService.running
            if (service == null) {
                Toast.makeText(this@AccessibilityShortcutService, R.string.accessibility_enable_hint, Toast.LENGTH_LONG).show()
            } else {
                service.onAccessibilityShortcut()
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        accessibilityButtonController.registerAccessibilityButtonCallback(callback)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        accessibilityButtonController.unregisterAccessibilityButtonCallback(callback)
        super.onDestroy()
    }
}
