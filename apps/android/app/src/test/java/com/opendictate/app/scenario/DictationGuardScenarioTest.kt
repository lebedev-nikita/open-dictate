package com.opendictate.app.scenario

import android.Manifest
import com.opendictate.app.R
import com.opendictate.app.data.SecureApiKeyStore
import com.opendictate.app.model.AppFilter
import com.opendictate.app.model.ButtonAction
import com.opendictate.app.model.ButtonGesture
import com.opendictate.app.model.DictationCommand
import com.opendictate.app.model.TranscriptionModel
import com.opendictate.app.scenario.ScenarioPhone.Companion.SIDE_KEY
import com.opendictate.app.service.DictationPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/** What dictation must not do: write after a cancel, into another app, or record when it cannot finish. */
internal class DictationGuardScenarioTest : PhoneScenario() {
    private val field = FakeField(text = "Note: ")

    private fun startDictating(words: String) {
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)
        phone.tapButton()
        phone.say(words)
    }

    @Test fun `cancelling a recording sends nothing and frees the microphone`() {
        startDictating("buy milk")

        phone.cancelFromButton()

        phone.awaitIdle()
        assertEquals("Note: ", field.value)
        assertEquals(0, phone.openAi.requestCount)
        assertFalse(phone.microphone.isRecording)
        assertNull(phone.lastTranscript)
    }

    @Test fun `a transcript that arrives after cancelling is not inserted`() {
        phone.openAi.hold()
        startDictating("buy milk")
        phone.tapButton()
        phone.await("the recording to be uploaded") { phone.openAi.uploads.size == 1 }
        phone.awaitButton(R.string.overlay_processing_description)

        phone.cancelFromButton()
        phone.awaitIdle()
        phone.openAi.release()
        phone.advance(2_000)

        assertEquals("Note: ", field.value)
        assertNull(phone.lastTranscript)
    }

    @Test fun `closing the keyboard cancels the recording without transcribing it`() {
        startDictating("buy milk")

        phone.screen.hideKeyboard()

        phone.awaitIdle()
        assertNull("The button leaves with the keyboard", phone.buttonLabel)
        assertEquals("Note: ", field.value)
        assertEquals(0, phone.openAi.requestCount)
    }

    @Test fun `a new dictation can start right after the keyboard reopens`() {
        startDictating("first")
        phone.screen.hideKeyboard()
        phone.awaitIdle()

        phone.screen.showKeyboard()
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)
        phone.tapButton()
        phone.say("buy milk")
        phone.tapButton()

        awaitText(field, "Note: buy milk")
    }

    @Test fun `a transcript is copied to the clipboard when the user has moved to another app`() {
        phone.openAi.hold()
        startDictating("buy milk")
        phone.tapButton()
        phone.await("the recording to be uploaded") { phone.openAi.uploads.size == 1 }

        val chat = FakeField(app = "com.example.chat", text = "Hi ")
        phone.screen.focus(chat)
        phone.openAi.release()

        phone.await("the transcript on the clipboard") { phone.clipboard == "buy milk" }
        assertEquals(phone.text(R.string.transcript_copied_to_clipboard), phone.toast)
        assertEquals("Hi ", chat.value)
        assertEquals("Note: ", field.value)
    }

    @Test fun `Live words stop following the user into another app`() {
        phone.settings.model = TranscriptionModel.LIVE
        startDictating("buy ")
        awaitText(field, "Note: buy ")

        val chat = FakeField(app = "com.example.chat", text = "Hi ")
        phone.screen.focus(chat)
        phone.say("milk")
        phone.advance(500)

        assertEquals("Hi ", chat.value)
    }

    @Test fun `an excluded app gets no button and its keys stay with Android`() {
        phone.settings.appFilter = AppFilter(excludedPackages = setOf("com.example.notes"))
        phone.bind(ButtonAction.DICTATION, SIDE_KEY, ButtonGesture.PRESS)

        phone.screen.focus(field)
        phone.advance(300)

        assertNull(phone.buttonLabel)
        assertFalse(phone.keyDown(SIDE_KEY.keyCode))
        phone.advance(300)
        assertEquals(0, phone.microphone.recordings)
    }

    @Test fun `excluding the app during dictation stops its words from reaching the field`() {
        phone.openAi.hold()
        startDictating("buy milk")
        phone.tapButton()
        phone.await("the recording to be uploaded") { phone.openAi.uploads.size == 1 }

        phone.settings.appFilter = AppFilter(excludedPackages = setOf("com.example.notes"))
        phone.advance(300)
        phone.openAi.release()
        phone.advance(2_000)

        assertEquals("Note: ", field.value)
    }

    @Test fun `without an API key a tap opens the app instead of recording`() {
        SecureApiKeyStore(phone.app).clear()
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.tapButton()
        phone.advance(300)

        assertTrue(phone.openedApp())
        assertEquals(0, phone.microphone.recordings)
        assertEquals(DictationPhase.IDLE, phone.phase)
    }

    @Test fun `without the microphone permission a tap opens the app instead of recording`() {
        shadowOf(phone.app).denyPermissions(Manifest.permission.RECORD_AUDIO)
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.tapButton()
        phone.advance(300)

        assertTrue(phone.openedApp())
        assertEquals(0, phone.microphone.recordings)
    }

    @Test fun `a failed transcription leaves the field alone and the next dictation works`() {
        phone.openAi.transcriptionStatus = 500
        startDictating("buy milk")
        phone.tapButton()

        phone.await("the error") { phone.phase == DictationPhase.ERROR }
        assertEquals(phone.app.getString(R.string.error_openai_code, 500), phone.state.message)
        assertEquals("Note: ", field.value)
        phone.awaitIdle()

        phone.openAi.transcriptionStatus = 200
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)
        phone.tapButton()
        phone.say("buy milk")
        phone.tapButton()
        awaitText(field, "Note: buy milk")
    }

    @Test fun `silence inserts nothing and is reported as unrecognized speech`() {
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.tapButton()
        phone.awaitListening()
        phone.tapButton()

        phone.await("the error") { phone.phase == DictationPhase.ERROR }
        assertEquals(phone.text(R.string.error_speech_not_recognized), phone.state.message)
        assertEquals("Note: ", field.value)
        assertNull(phone.lastTranscript)
    }

    @Test fun `a second start while a dictation runs does not record twice`() {
        phone.bind(ButtonAction.DICTATION, SIDE_KEY, ButtonGesture.HOLD)
        startDictating("buy milk")

        phone.broadcast(DictationCommand.START)
        phone.advance(300)

        assertEquals(1, phone.microphone.recordings)
        phone.tapButton()
        awaitText(field, "Note: buy milk")
    }
}
