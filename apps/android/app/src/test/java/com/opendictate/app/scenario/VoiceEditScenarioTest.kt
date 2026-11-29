package com.opendictate.app.scenario

import com.opendictate.app.R
import com.opendictate.app.model.ButtonAction
import com.opendictate.app.model.ButtonGesture
import com.opendictate.app.model.TranscriptionModel
import com.opendictate.app.scenario.ScenarioPhone.Companion.SIDE_KEY
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Voice editing: the user speaks an instruction and the text model rewrites the field's text. */
internal class VoiceEditScenarioTest : PhoneScenario() {
    init {
        phone.openAi.edit = { text, instruction -> "$text [$instruction]" }
    }

    @Test fun `voice editing from the menu rewrites the whole text by a spoken instruction`() {
        val field = FakeField(text = "buy milk")
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.openMenu()
        phone.tapMenu(R.string.overlay_start_transformation)
        phone.awaitButton(R.string.overlay_active_transformation_description)
        phone.say("make it a list")
        phone.tapButton()

        awaitText(field, "buy milk [make it a list]")
        phone.awaitIdle()
        assertEquals(listOf("buy milk" to "make it a list"), phone.openAi.edits)
        assertEquals("An instruction is not a dictation to keep", null, phone.lastTranscript)
    }

    @Test fun `voice editing changes only the selected text`() {
        val field = FakeField(text = "buy milk today", cursor = 4, selectionEnd = 8)
        phone.bind(ButtonAction.VOICE_EDIT, SIDE_KEY, ButtonGesture.PRESS)
        phone.screen.focus(field)

        phone.press(SIDE_KEY)
        phone.say("plural")
        phone.press(SIDE_KEY)

        awaitText(field, "buy milk [plural] today")
        assertEquals(listOf("milk" to "plural"), phone.openAi.edits)
    }

    @Test fun `a held key edits by voice until it is released`() {
        val field = FakeField(text = "buy milk")
        phone.bind(ButtonAction.VOICE_EDIT, SIDE_KEY, ButtonGesture.HOLD)
        phone.screen.focus(field)

        phone.down(SIDE_KEY)
        phone.say("shorter")
        phone.up(SIDE_KEY)

        awaitText(field, "buy milk [shorter]")
        phone.awaitIdle()
    }

    @Test fun `the instruction is never written into the field while it is spoken`() {
        val field = FakeField(text = "buy milk")
        phone.settings.model = TranscriptionModel.LIVE
        phone.bind(ButtonAction.VOICE_EDIT, SIDE_KEY, ButtonGesture.PRESS)
        phone.screen.focus(field)

        phone.press(SIDE_KEY)
        phone.say("shorter")
        phone.advance(300)
        assertEquals("buy milk", field.value)
        phone.press(SIDE_KEY)

        awaitText(field, "buy milk [shorter]")
    }

    @Test fun `cancelling a voice edit leaves the text as it was`() {
        val field = FakeField(text = "buy milk")
        phone.bind(ButtonAction.VOICE_EDIT, SIDE_KEY, ButtonGesture.PRESS)
        phone.screen.focus(field)

        phone.press(SIDE_KEY)
        phone.say("shorter")
        phone.cancelFromButton()

        phone.awaitIdle()
        assertEquals("buy milk", field.value)
        assertEquals(0, phone.openAi.requestCount)
    }

    @Test fun `an empty field has nothing to edit and no recording starts`() {
        val field = FakeField(text = "")
        phone.bind(ButtonAction.VOICE_EDIT, SIDE_KEY, ButtonGesture.PRESS)
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.openMenu()
        assertFalse("The menu offers no voice edit", phone.text(R.string.overlay_start_transformation) in phone.menu)
        phone.press(SIDE_KEY)
        phone.advance(200)

        assertEquals(phone.text(R.string.error_nothing_to_transform), phone.toast)
        assertEquals(0, phone.microphone.recordings)
    }

    @Test fun `a password is never sent for voice editing`() {
        val field = FakeField(text = "secret", password = true)
        phone.bind(ButtonAction.VOICE_EDIT, SIDE_KEY, ButtonGesture.PRESS)
        phone.screen.focus(field)

        phone.press(SIDE_KEY)
        phone.advance(200)

        assertEquals(phone.text(R.string.error_password_field_transformation), phone.toast)
        assertEquals(0, phone.microphone.recordings)
        assertEquals(0, phone.openAi.requestCount)
    }
}
