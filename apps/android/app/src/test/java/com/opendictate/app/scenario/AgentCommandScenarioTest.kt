package com.opendictate.app.scenario

import com.opendictate.app.R
import com.opendictate.app.data.SecureApiKeyStore
import com.opendictate.app.model.ButtonAction
import com.opendictate.app.model.ButtonGesture
import com.opendictate.app.model.DictationCommand
import com.opendictate.app.model.MenuAction
import com.opendictate.app.model.MenuPlacement
import com.opendictate.app.model.OverlayMenu
import com.opendictate.app.model.PhoneButton
import com.opendictate.app.model.TranscriptionModel
import com.opendictate.app.scenario.ScenarioPhone.Companion.LOG_BUTTON
import com.opendictate.app.scenario.ScenarioPhone.Companion.SIDE_KEY
import com.opendictate.app.service.DictationPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A spoken command for the AI agent: every way to start it, its banner and its outcome. */
internal class AgentCommandScenarioTest : PhoneScenario() {
    private val field = FakeField(text = "Note: ")

    init {
        phone.addAgentServer()
        phone.openAi.agentReply = "Milk is on the list."
    }

    private fun awaitCommandRecording() {
        phone.awaitBanner(R.string.status_banner_command_listening)
        phone.await("the command to record") { phone.state.external && phone.phase == DictationPhase.LISTENING && phone.microphone.isRecording }
    }

    private fun awaitOutcome() {
        phone.await("the agent's answer in the banner") {
            phone.banner == phone.text(R.string.assistant_reply) + ". Milk is on the list."
        }
        assertTrue("The agent's model gets the spoken command", phone.openAi.agentRequests.single().contains("add milk to the list"))
    }

    @Test fun `a held button records a command and the banner shows what the agent did`() {
        phone.bind(ButtonAction.AGENT_COMMAND, LOG_BUTTON, ButtonGesture.HOLD)
        phone.screen.focus(field)

        phone.down(LOG_BUTTON)
        awaitCommandRecording()
        assertEquals("The button above the keyboard never shows a command",
            phone.text(R.string.overlay_start_dictation_with_actions), phone.buttonLabel)
        phone.say("add milk to the list")
        phone.up(LOG_BUTTON)

        awaitOutcome()
        phone.awaitIdle()
        assertEquals("A command never writes into the field", "Note: ", field.value)
    }

    @Test fun `a command works without any text field`() {
        phone.bind(ButtonAction.AGENT_COMMAND, LOG_BUTTON, ButtonGesture.PRESS)
        phone.screen.open("com.example.launcher")

        phone.press(LOG_BUTTON)
        awaitCommandRecording()
        phone.say("add milk to the list")
        phone.press(LOG_BUTTON)

        awaitOutcome()
    }

    @Test fun `Live mode shows the command's words in the banner and never in the field dictated into before`() {
        phone.settings.model = TranscriptionModel.LIVE
        phone.bind(ButtonAction.AGENT_COMMAND, LOG_BUTTON, ButtonGesture.PRESS)
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)
        phone.tapButton()
        phone.say("buy milk")
        phone.tapButton()
        phone.awaitIdle()
        assertEquals("Note: buy milk", field.value)

        phone.press(LOG_BUTTON)
        awaitCommandRecording()
        phone.say("add milk ")
        phone.await("the words in the banner") { phone.banner == phone.text(R.string.status_banner_command_listening) + ". add milk" }
        phone.say("to the list")
        phone.press(LOG_BUTTON)

        awaitOutcome()
        assertEquals("Note: buy milk", field.value)
    }

    @Test fun `the Quick Settings tile starts a command and its second tap finishes it`() {
        phone.tapQuickSettingsTile()
        awaitCommandRecording()
        phone.say("add milk to the list")
        phone.tapQuickSettingsTile()

        awaitOutcome()
    }

    @Test fun `the launcher shortcut starts a command and finishes it`() {
        phone.tapLauncherShortcut()
        awaitCommandRecording()
        phone.say("add milk to the list")
        phone.tapLauncherShortcut()

        awaitOutcome()
    }

    @Test fun `the assistant gesture starts a command only while the app is the chosen assistant`() {
        phone.assistantGesture()
        phone.advance(300)
        assertNull("Another app opening the assistant entry starts nothing", phone.banner)

        phone.chooseAsAssistant()
        phone.assistantGesture()
        awaitCommandRecording()
        phone.say("add milk to the list")
        phone.assistantGesture()

        awaitOutcome()
    }

    @Test fun `another app starts and finishes a command with broadcasts`() {
        phone.broadcast(DictationCommand.AGENT_START)
        awaitCommandRecording()
        phone.say("add milk to the list")
        phone.broadcast(DictationCommand.AGENT_STOP)

        awaitOutcome()
    }

    @Test fun `the actions menu in a field offers the agent's command only where the user placed it`() {
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.openMenu()
        assertFalse("By default the agent's command waits for the menu without a field",
            phone.text(R.string.overlay_agent_command_description) in phone.menu)
    }

    @Test fun `the actions menu starts a command and a tap on its banner finishes it`() {
        phone.settings.overlayMenu = OverlayMenu().place(MenuAction.AGENT_COMMAND.id, MenuPlacement.ANYWHERE)
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.openMenu()
        phone.tapMenu(R.string.overlay_agent_command_description)
        awaitCommandRecording()
        phone.say("add milk to the list")
        phone.tapBanner()

        awaitOutcome()
        assertEquals("Note: ", field.value)
    }

    @Test fun `without a field a phone button opens the actions menu with only the agent's command`() {
        phone.bind(ButtonAction.MENU, LOG_BUTTON, ButtonGesture.PRESS)
        phone.screen.open("com.example.launcher")

        phone.press(LOG_BUTTON)
        phone.await("the menu to open") { phone.menu.isNotEmpty() }
        assertEquals("Nothing that types is offered without a field",
            listOf(phone.text(R.string.overlay_agent_command_description)), phone.menu)
        assertNull("The menu stands alone, without the button above the keyboard", phone.buttonLabel)

        phone.tapMenu(R.string.overlay_agent_command_description)
        awaitCommandRecording()
        assertTrue("The menu closes when the command starts", phone.menu.isEmpty())
        phone.say("add milk to the list")
        phone.tapBanner()

        awaitOutcome()
    }

    @Test fun `the actions menu without a field closes on the same gesture, a touch elsewhere or a focused field`() {
        phone.bind(ButtonAction.MENU, SIDE_KEY, ButtonGesture.PRESS)
        phone.screen.open("com.example.launcher")

        phone.press(SIDE_KEY)
        phone.await("the menu to open") { phone.menu.isNotEmpty() }
        phone.press(SIDE_KEY)
        phone.await("the same gesture to close the menu") { phone.menu.isEmpty() }

        phone.press(SIDE_KEY)
        phone.await("the menu to open again") { phone.menu.isNotEmpty() }
        phone.touchOutsideMenu()
        assertTrue("A touch elsewhere closes the menu", phone.menu.isEmpty())

        phone.press(SIDE_KEY)
        phone.await("the menu to open again") { phone.menu.isNotEmpty() }
        phone.screen.focus(field)
        phone.await("a focused field to close the menu without a field") { phone.menu.isEmpty() }
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)
        assertEquals(0, phone.openAi.requestCount)
    }

    @Test fun `a locked phone opens no actions menu without a field`() {
        phone.bind(ButtonAction.MENU, LOG_BUTTON, ButtonGesture.PRESS)
        phone.screen.open("com.example.launcher")
        phone.lock()

        phone.press(LOG_BUTTON)
        phone.advance(200)

        assertTrue(phone.menu.isEmpty())
        assertEquals(phone.text(R.string.agent_command_locked), phone.toast)
    }

    @Test fun `swiping the banner away cancels the command before anything is sent`() {
        phone.bind(ButtonAction.AGENT_COMMAND, LOG_BUTTON, ButtonGesture.PRESS)

        phone.press(LOG_BUTTON)
        awaitCommandRecording()
        phone.say("add milk to the list")
        phone.swipeBannerUp()

        phone.awaitIdle()
        phone.await("the banner to leave") { phone.banner == null }
        assertEquals(0, phone.openAi.requestCount)
    }

    @Test fun `an outcome left alone moves to the agent's notification`() {
        phone.bind(ButtonAction.AGENT_COMMAND, LOG_BUTTON, ButtonGesture.PRESS)
        phone.press(LOG_BUTTON)
        awaitCommandRecording()
        phone.say("add milk to the list")
        phone.press(LOG_BUTTON)
        awaitOutcome()
        assertTrue(phone.notifications("assistant_commands").isEmpty())

        phone.advance(9_000)

        phone.await("the banner to leave") { phone.banner == null }
        assertEquals(listOf("Milk is on the list."), phone.notifications("assistant_commands"))
    }

    @Test fun `a double press replaces the dictation its first press started with a command`() {
        phone.bind(ButtonAction.DICTATION, LOG_BUTTON, ButtonGesture.PRESS)
        phone.bind(ButtonAction.AGENT_COMMAND, LOG_BUTTON, ButtonGesture.DOUBLE_PRESS)
        phone.screen.focus(field)

        phone.press(LOG_BUTTON)
        phone.advance(100)
        phone.press(LOG_BUTTON)
        awaitCommandRecording()
        phone.say("add milk to the list")
        phone.advance(600)
        phone.press(LOG_BUTTON)

        awaitOutcome()
        assertEquals("Note: ", field.value)
        assertEquals("Only the command is transcribed", 1, phone.openAi.uploads.size)
    }

    @Test fun `a locked phone refuses a command from Android's own triggers`() {
        phone.bind(ButtonAction.AGENT_COMMAND, PhoneButton.AccessibilityShortcut, ButtonGesture.PRESS)
        phone.lock()

        phone.press(PhoneButton.AccessibilityShortcut)
        phone.advance(300)

        assertEquals(phone.text(R.string.agent_command_locked), phone.toast)
        assertNull(phone.banner)
        assertEquals(0, phone.microphone.recordings)
    }

    @Test fun `without a server a bound trigger explains what is missing`() {
        phone.settings.mcpServers = emptyList()
        phone.bind(ButtonAction.AGENT_COMMAND, PhoneButton.AccessibilityShortcut, ButtonGesture.PRESS)

        phone.press(PhoneButton.AccessibilityShortcut)
        phone.advance(300)

        assertEquals(phone.text(R.string.agent_command_needs_server_hint), phone.toast)
        assertNull(phone.banner)
        assertEquals(0, phone.microphone.recordings)
    }

    @Test fun `a command needs the API key even when dictation runs on the phone`() {
        SecureApiKeyStore(phone.app).clear()
        phone.settings.model = TranscriptionModel.ON_DEVICE
        phone.bind(ButtonAction.AGENT_COMMAND, LOG_BUTTON, ButtonGesture.PRESS)

        phone.press(LOG_BUTTON)
        phone.advance(300)

        assertEquals(phone.text(R.string.error_add_api_key), phone.toast)
        assertFalse(phone.microphone.isRecording)
    }
}
