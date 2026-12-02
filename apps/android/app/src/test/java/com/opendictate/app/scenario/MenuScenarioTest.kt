package com.opendictate.app.scenario

import com.opendictate.app.R
import com.opendictate.app.model.MenuAction
import com.opendictate.app.model.MenuItem
import com.opendictate.app.model.MenuPlacement
import com.opendictate.app.model.OverlayMenu
import com.opendictate.app.model.PromptKind
import com.opendictate.app.model.ButtonAction
import com.opendictate.app.model.ButtonGesture
import com.opendictate.app.scenario.ScenarioPhone.Companion.LOG_BUTTON
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** The actions menu as the user arranged it, and the requests they wrote for it. */
internal class MenuScenarioTest : PhoneScenario() {
    private val polite = MenuItem.Prompt("polite", "Polite", "make it polite")
    private val shopping = MenuItem.Prompt("shopping", "Shopping", "add this to my shopping list", PromptKind.AGENT,
        MenuPlacement.ANYWHERE)

    init {
        phone.openAi.edit = { text, instruction -> "$text [$instruction]" }
    }

    private fun useMenu(vararg items: MenuItem) {
        phone.settings.overlayMenu = OverlayMenu(items.toList())
    }

    @Test fun `the menu shows the chosen lines in the chosen order`() {
        useMenu(MenuItem.Action(MenuAction.PASTE_LAST), polite, MenuItem.Action(MenuAction.LAST_DICTATION))
        phone.screen.focus(FakeField(text = "buy milk"))
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.openMenu()

        assertEquals(listOf(phone.text(R.string.overlay_paste_last_description), "Polite",
            phone.text(R.string.overlay_last_dictation_description)), phone.menu)
    }

    @Test fun `a request from the menu rewrites the field without recording`() {
        useMenu(polite)
        val field = FakeField(text = "buy milk")
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.openMenu()
        phone.tapMenu("Polite")

        awaitText(field, "buy milk [make it polite]")
        phone.awaitIdle()
        assertEquals(listOf("buy milk" to "make it polite"), phone.openAi.edits)
        assertEquals("Nothing is recorded for a written request", 0, phone.microphone.recordings)
        assertEquals("A request is not a dictation to keep", null, phone.lastTranscript)
    }

    @Test fun `a request changes only the selected text`() {
        useMenu(polite)
        val field = FakeField(text = "buy milk today", cursor = 4, selectionEnd = 8)
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.openMenu()
        phone.tapMenu("Polite")

        awaitText(field, "buy milk [make it polite] today")
        assertEquals(listOf("milk" to "make it polite"), phone.openAi.edits)
    }

    @Test fun `cancelling a request leaves the text as it was`() {
        useMenu(polite)
        val field = FakeField(text = "buy milk")
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)
        phone.openAi.hold()

        phone.openMenu()
        phone.tapMenu("Polite")
        phone.awaitButton(R.string.overlay_transforming_description)
        phone.await("the request to reach the model") { phone.openAi.edits.isNotEmpty() }
        phone.cancelFromButton()
        phone.openAi.release()
        phone.advance(500)

        phone.awaitIdle()
        assertEquals("buy milk", field.value)
    }

    @Test fun `an answer instead of an edit is shown and the text stays`() {
        useMenu(polite)
        phone.openAi.editMessage = "It is already polite."
        val field = FakeField(text = "buy milk")
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.openMenu()
        phone.tapMenu("Polite")

        phone.awaitIdle()
        assertEquals("It is already polite.", phone.toast)
        assertEquals("buy milk", field.value)
    }

    @Test fun `a failed request leaves the text as it was`() {
        useMenu(polite)
        phone.openAi.textStatus = 500
        val field = FakeField(text = "buy milk")
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.openMenu()
        phone.tapMenu("Polite")

        phone.awaitIdle()
        assertEquals("buy milk", field.value)
        assertEquals(1, phone.openAi.edits.size)
    }

    @Test fun `an empty field is offered no request`() {
        useMenu(MenuItem.Action(MenuAction.PASTE_LAST), polite)
        phone.screen.focus(FakeField(text = ""))
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.openMenu()

        assertFalse("Polite" in phone.menu)
    }

    @Test fun `a password field gets no request sent`() {
        useMenu(polite)
        val field = FakeField(text = "secret", password = true)
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.openMenu()
        phone.tapMenu("Polite")
        phone.advance(200)

        assertEquals(0, phone.openAi.requestCount)
        assertEquals("secret", field.value)
    }

    @Test fun `without lines for the field a long press opens nothing`() {
        useMenu()
        phone.screen.focus(FakeField(text = "buy milk"))

        phone.awaitButton(R.string.overlay_start_dictation_with_dismiss)
    }

    @Test fun `a changed menu applies to the open keyboard`() {
        phone.screen.focus(FakeField(text = "buy milk"))
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        useMenu(polite)
        phone.advance(100)
        phone.openMenu()

        assertEquals(listOf("Polite"), phone.menu)
    }

    /** The heading the app puts before the field's text in an agent command. */
    private val fieldTextHeader = "The text this applies to"

    private fun awaitAgentOutcome() = phone.await("the agent's answer in the banner") {
        phone.banner == phone.text(R.string.assistant_reply) + ". Milk is on the list."
    }

    @Test fun `an agent command from the menu gets the field's text and leaves the field alone`() {
        phone.addAgentServer()
        phone.openAi.agentReply = "Milk is on the list."
        useMenu(shopping)
        val field = FakeField(text = "milk, bread")
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.openMenu()
        phone.tapMenu("Shopping")

        awaitAgentOutcome()
        val request = phone.openAi.agentRequests.single()
        assertTrue("The agent gets the written command", "add this to my shopping list" in request)
        assertTrue("The agent gets the field's text", "milk, bread" in request)
        assertEquals("Nothing is recorded for a written command", 0, phone.microphone.recordings)
        assertEquals("milk, bread", field.value)
    }

    @Test fun `an agent command from the menu gets only the selection`() {
        phone.addAgentServer()
        phone.openAi.agentReply = "Milk is on the list."
        useMenu(shopping)
        phone.screen.focus(FakeField(text = "buy milk today", cursor = 4, selectionEnd = 8))
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.openMenu()
        phone.tapMenu("Shopping")

        awaitAgentOutcome()
        val request = phone.openAi.agentRequests.single()
        assertTrue(fieldTextHeader in request && "milk" in request)
        assertFalse("today" in request)
    }

    @Test fun `an empty field is offered an agent command, sent without text`() {
        phone.addAgentServer()
        phone.openAi.agentReply = "Milk is on the list."
        useMenu(polite, shopping)
        phone.screen.focus(FakeField(text = ""))
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.openMenu()
        assertEquals(listOf("Shopping"), phone.menu)
        phone.tapMenu("Shopping")

        awaitAgentOutcome()
        assertFalse(fieldTextHeader in phone.openAi.agentRequests.single())
    }

    @Test fun `a password field's text never reaches the agent`() {
        phone.addAgentServer()
        phone.openAi.agentReply = "Milk is on the list."
        useMenu(shopping)
        phone.screen.focus(FakeField(text = "secret", password = true))
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.openMenu()
        phone.tapMenu("Shopping")

        awaitAgentOutcome()
        assertFalse(fieldTextHeader in phone.openAi.agentRequests.single())
        assertFalse("secret" in phone.openAi.agentRequests.single())
    }

    @Test fun `without a field a phone button offers the agent commands and sends no text`() {
        phone.addAgentServer()
        phone.openAi.agentReply = "Milk is on the list."
        useMenu(polite, shopping, MenuItem.Action(MenuAction.AGENT_COMMAND))
        phone.bind(ButtonAction.MENU, LOG_BUTTON, ButtonGesture.PRESS)
        phone.screen.open("com.example.launcher")

        phone.press(LOG_BUTTON)
        phone.await("the menu to open") { phone.menu.isNotEmpty() }
        assertEquals(listOf("Shopping", phone.text(R.string.overlay_agent_command_description)), phone.menu)
        phone.tapMenu("Shopping")

        awaitAgentOutcome()
        assertTrue("The menu closes when the command starts", phone.menu.isEmpty())
        val request = phone.openAi.agentRequests.single()
        assertTrue("add this to my shopping list" in request)
        assertFalse(fieldTextHeader in request)
        assertEquals(0, phone.microphone.recordings)
    }

    @Test fun `each agent line shows in the menu the user placed it in`() {
        phone.addAgentServer()
        val lights = MenuItem.Prompt("lights", "Lights", "turn on the lights", PromptKind.AGENT, MenuPlacement.NO_FIELD)
        val notes = MenuItem.Prompt("notes", "Notes", "save this to my notes", PromptKind.AGENT, MenuPlacement.FIELD)
        useMenu(polite, lights, notes, shopping, MenuItem.Action(MenuAction.AGENT_COMMAND))
        phone.bind(ButtonAction.MENU, LOG_BUTTON, ButtonGesture.PRESS)
        phone.screen.focus(FakeField(text = "buy milk"))
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.openMenu()
        assertEquals("In a field: the lines placed there or anywhere", listOf("Polite", "Notes", "Shopping"), phone.menu)
        phone.openMenu()
        phone.await("the menu to close") { phone.menu.isEmpty() }

        phone.screen.open("com.example.launcher")
        phone.press(LOG_BUTTON)
        phone.await("the menu to open") { phone.menu.isNotEmpty() }
        assertEquals("Without a field: the lines placed there or anywhere",
            listOf("Lights", "Shopping", phone.text(R.string.overlay_agent_command_description)), phone.menu)
    }

    @Test fun `the menu without a field dims the screen, and a touch on it closes the menu`() {
        phone.addAgentServer()
        useMenu(shopping)
        phone.bind(ButtonAction.MENU, LOG_BUTTON, ButtonGesture.PRESS)
        phone.screen.open("com.example.launcher")

        phone.press(LOG_BUTTON)
        phone.await("the menu to open") { phone.menu.isNotEmpty() }
        assertTrue("The menu standing alone dims the screen", phone.screenDimmed)

        phone.touchOutsideMenu()
        assertTrue(phone.menu.isEmpty())
        assertFalse("The dimming goes with the menu", phone.screenDimmed)
        assertEquals(0, phone.openAi.requestCount)

        phone.screen.focus(FakeField(text = "buy milk"))
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)
        phone.openMenu()
        assertEquals(listOf("Shopping"), phone.menu)
        assertFalse("The menu beside the button leaves the app in view", phone.screenDimmed)
    }

    @Test fun `without the agent's tools the menu offers no agent command`() {
        useMenu(shopping, MenuItem.Action(MenuAction.PASTE_LAST))
        phone.screen.focus(FakeField(text = "buy milk"))
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.openMenu()

        assertEquals(listOf(phone.text(R.string.overlay_paste_last_description)), phone.menu)
    }
}
