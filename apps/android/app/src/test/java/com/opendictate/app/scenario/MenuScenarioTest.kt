package com.opendictate.app.scenario

import com.opendictate.app.R
import com.opendictate.app.model.MenuAction
import com.opendictate.app.model.MenuItem
import com.opendictate.app.model.OverlayMenu
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** The actions menu as the user arranged it, and the requests they wrote for it. */
internal class MenuScenarioTest : PhoneScenario() {
    private val polite = MenuItem.Prompt("polite", "Polite", "make it polite")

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
}
