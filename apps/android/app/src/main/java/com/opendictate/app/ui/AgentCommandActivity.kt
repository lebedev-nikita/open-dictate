package com.opendictate.app.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import com.opendictate.app.R
import com.opendictate.app.model.DictationCommand
import com.opendictate.app.service.OpenDictateAccessibilityService
import com.opendictate.app.service.SystemTriggers

/**
 * Starts an AI agent command from the launcher shortcut, or finishes the one being recorded. It is
 * not exported: only the launcher, acting for this app, opens it. It has no window and closes at once.
 */
class AgentCommandActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) toggleAgentCommand(this)
        // Theme.NoDisplay requires finishing before the activity resumes.
        finish()
    }

    companion object {
        const val ACTION_SHORTCUT = "com.opendictate.app.action.AGENT_SHORTCUT"
    }
}

/**
 * Android's assistant gesture, for users who chose OpenDictate as the digital assistant: holding
 * the power button, a corner swipe, and phone settings that start the assistant, such as Quick Tap
 * on Pixel phones or squeezing the sides. Any app can open an exported activity, so it acts only
 * while OpenDictate holds the assistant role.
 */
class AssistantActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null && intent?.action == Intent.ACTION_ASSIST && SystemTriggers.isAssistant(this)) {
            toggleAgentCommand(this)
        }
        finish()
    }
}

private fun toggleAgentCommand(activity: Activity) {
    val service = OpenDictateAccessibilityService.running
    if (service == null) {
        Toast.makeText(activity.applicationContext, R.string.accessibility_enable_hint, Toast.LENGTH_SHORT).show()
    } else {
        service.performAgentCommand(DictationCommand.AGENT_TOGGLE)
    }
}
