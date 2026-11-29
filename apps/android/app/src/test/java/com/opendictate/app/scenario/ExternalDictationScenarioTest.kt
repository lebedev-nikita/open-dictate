package com.opendictate.app.scenario

import android.app.Activity
import com.opendictate.app.R
import com.opendictate.app.model.DictationCommand
import com.opendictate.app.model.TranscriptionModel
import com.opendictate.app.service.DictationPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Another app asks for speech with RECOGNIZE_SPEECH and gets the text back instead of a field. */
internal class ExternalDictationScenarioTest : PhoneScenario() {
    private val field = FakeField(text = "Note: ")

    @Test fun `an app that asked for speech receives the text and no field is touched`() {
        phone.screen.focus(field)

        val request = phone.requestSpeech()
        phone.await("the request to record") { phone.state.external && phone.phase == DictationPhase.LISTENING }
        phone.say("buy milk")
        phone.broadcast(DictationCommand.STOP)

        phone.await("the answer") { request.answered }
        assertEquals(Activity.RESULT_OK, request.resultCode)
        assertEquals("buy milk", request.text)
        assertEquals("Note: ", field.value)
        phone.awaitIdle()
    }

    @Test fun `a Live user's request from another app is transcribed with the Accurate model`() {
        phone.settings.model = TranscriptionModel.LIVE

        val request = phone.requestSpeech()
        phone.say("buy milk")
        phone.broadcast(DictationCommand.STOP)

        phone.await("the answer") { request.answered }
        assertEquals("buy milk", request.text)
        assertEquals("gpt-transcribe", phone.openAi.uploads.single().model)
        assertTrue(phone.openAi.liveSessions.isEmpty())
    }

    @Test fun `a cancelled request returns no text`() {
        val request = phone.requestSpeech()
        phone.say("buy milk")
        phone.broadcast(DictationCommand.CANCEL)

        phone.await("the answer") { request.answered }
        assertEquals(Activity.RESULT_CANCELED, request.resultCode)
        assertNull(request.text)
        assertEquals(0, phone.openAi.requestCount)
        phone.awaitIdle()
    }

    @Test fun `a request while a dictation runs is refused and the dictation goes on`() {
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)
        phone.tapButton()
        phone.say("buy milk")

        val request = phone.requestSpeech()

        phone.await("the answer") { request.answered }
        assertNull(request.text)
        assertEquals(phone.text(R.string.external_dictation_busy), phone.toast)
        phone.tapButton()
        awaitText(field, "Note: buy milk")
    }
}
