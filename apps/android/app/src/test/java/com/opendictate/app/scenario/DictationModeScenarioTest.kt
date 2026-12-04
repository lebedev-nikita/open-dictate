package com.opendictate.app.scenario

import com.opendictate.app.R
import com.opendictate.app.data.SecureApiKeyStore
import com.opendictate.app.model.ButtonAction
import com.opendictate.app.model.ButtonGesture
import com.opendictate.app.model.DictationLanguage
import com.opendictate.app.model.PostProcessingSettings
import com.opendictate.app.model.TranscriptionModel
import com.opendictate.app.scenario.ScenarioPhone.Companion.LOG_BUTTON
import com.opendictate.app.scenario.ScenarioPhone.Companion.SIDE_KEY
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Each way to turn speech into text, and the actions menu's actions on a transcript. */
internal class DictationModeScenarioTest : PhoneScenario() {
    private val field = FakeField(text = "Note: ")

    private fun dictate(words: String) {
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)
        phone.tapButton()
        phone.say(words)
        phone.tapButton()
    }

    @Test fun `Accurate dictation uploads one recording after the user stops`() {
        phone.screen.focus(field)

        dictate("buy milk")

        awaitText(field, "Note: buy milk")
        val upload = phone.openAi.uploads.single()
        assertEquals("gpt-transcribe", upload.model)
        assertTrue("The recording carries audio after its WAV header", upload.audioBytes > 44)
        assertTrue(phone.openAi.liveSessions.isEmpty())
        assertTrue("Post-processing is off", phone.openAi.postProcessed.isEmpty())
    }

    @Test fun `post-processing punctuates Accurate dictation before it reaches the field`() {
        phone.settings.postProcessing = PostProcessingSettings(enabled = true)
        phone.openAi.postProcess = { "Buy milk." }
        phone.screen.focus(field)

        dictate("buy milk")

        awaitText(field, "Note: Buy milk.")
        assertEquals(listOf("buy milk"), phone.openAi.postProcessed)
        phone.awaitIdle()
        assertEquals("Buy milk.", phone.lastTranscript)
    }

    @Test fun `a failed post-processing keeps the transcript and tells the user`() {
        phone.settings.postProcessing = PostProcessingSettings(enabled = true)
        phone.openAi.textStatus = 500
        phone.screen.focus(field)

        dictate("buy milk")

        awaitText(field, "Note: buy milk")
        phone.await("the post-processing notice") { phone.text(R.string.postprocessing_failed) in phone.notifications("errors") }
    }

    @Test fun `post-processing that changes the words is rejected`() {
        phone.settings.postProcessing = PostProcessingSettings(enabled = true)
        phone.openAi.postProcess = { "Buy oat milk." }
        phone.screen.focus(field)

        dictate("buy milk")

        awaitText(field, "Note: buy milk")
    }

    @Test fun `Live dictation writes the words into the field while they are spoken`() {
        phone.settings.model = TranscriptionModel.LIVE
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.tapButton()
        phone.say("buy ")
        awaitText(field, "Note: buy ")
        phone.say("milk")
        awaitText(field, "Note: buy milk")
        phone.tapButton()
        phone.awaitIdle()

        assertEquals("Note: buy milk", field.value)
        assertEquals(14, field.selectionStart)
        val session = phone.openAi.liveSessions.single()
        assertEquals("gpt-live-transcribe", session.model)
        assertTrue("The microphone streams to the session", session.audioChunks > 0)
        assertTrue("The app commits the audio when the user stops", session.committed)
        assertTrue(phone.openAi.uploads.isEmpty())
        assertEquals("buy milk", phone.lastTranscript)
    }

    @Test fun `dictation continues an unfinished sentence in lowercase`() {
        val unfinished = FakeField(text = "Buy bread, ")
        phone.screen.focus(unfinished)

        dictate("Milk and eggs")

        awaitText(unfinished, "Buy bread, milk and eggs")
    }

    @Test fun `Live dictation after a finished sentence starts with a capital`() {
        phone.settings.model = TranscriptionModel.LIVE
        val finished = FakeField(text = "Done. ")
        phone.screen.focus(finished)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.tapButton()
        phone.say("next ")
        awaitText(finished, "Done. Next ")
        phone.say("step")
        phone.tapButton()
        phone.awaitIdle()

        assertEquals("Done. Next step", finished.value)
        assertEquals("next step", phone.lastTranscript)
    }

    @Test fun `cancelling Live dictation takes its words back out of the field`() {
        phone.settings.model = TranscriptionModel.LIVE
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.tapButton()
        phone.say("buy milk")
        awaitText(field, "Note: buy milk")
        phone.cancelFromButton()

        awaitText(field, "Note: ")
        phone.awaitIdle()
        assertFalse(phone.openAi.liveSessions.single().committed)
        assertEquals(null, phone.lastTranscript)
    }

    @Test fun `on-device dictation needs no key and sends nothing to OpenAI`() {
        SecureApiKeyStore(phone.app).clear()
        phone.settings.model = TranscriptionModel.ON_DEVICE
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.tapButton()
        phone.say("buy ")
        awaitText(field, "Note: buy ")
        phone.say("milk")
        phone.tapButton()
        phone.awaitIdle()

        assertEquals("Note: buy milk", field.value)
        assertEquals(1, phone.onDevice.sessions)
        assertEquals(0, phone.openAi.requestCount)
        assertEquals("buy milk", phone.lastTranscript)
    }

    @Test fun `post-processing punctuates on-device dictation after the user stops`() {
        phone.settings.model = TranscriptionModel.ON_DEVICE
        phone.settings.postProcessing = PostProcessingSettings(enabled = true)
        phone.openAi.postProcess = { "Buy milk." }
        phone.screen.focus(field)

        dictate("buy milk")

        awaitText(field, "Note: Buy milk.")
        assertEquals(listOf("buy milk"), phone.openAi.postProcessed)
        assertTrue("The phone recognized the speech", phone.openAi.uploads.isEmpty())
        phone.awaitIdle()
        assertEquals("Buy milk.", phone.lastTranscript)
    }

    @Test fun `on-device dictation without a text model keeps its words and tells the user`() {
        SecureApiKeyStore(phone.app).clear()
        phone.settings.model = TranscriptionModel.ON_DEVICE
        phone.settings.postProcessing = PostProcessingSettings(enabled = true)
        phone.screen.focus(field)

        dictate("buy milk")

        awaitText(field, "Note: buy milk")
        phone.await("the post-processing notice") { phone.text(R.string.postprocessing_failed) in phone.notifications("errors") }
        assertEquals(0, phone.openAi.requestCount)
    }

    @Test fun `the menu dictates on the phone once without post-processing`() {
        phone.settings.model = TranscriptionModel.ON_DEVICE
        phone.settings.postProcessing = PostProcessingSettings(enabled = true)
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.openMenu()
        phone.tapMenu(R.string.overlay_without_postprocessing)
        phone.say("buy milk")
        phone.tapButton()
        phone.awaitIdle()

        assertEquals("Note: buy milk", field.value)
        assertEquals(1, phone.onDevice.sessions)
        assertEquals("Nothing reached OpenAI", 0, phone.openAi.requestCount)
    }

    @Test fun `the dictionary and the chosen languages go with every transcription`() {
        phone.settings.prompt = "OpenDictate\nKoog"
        phone.settings.languages = setOf(DictationLanguage.RUSSIAN, DictationLanguage.ENGLISH)
        phone.screen.focus(field)

        dictate("buy milk")
        phone.awaitIdle()
        phone.settings.model = TranscriptionModel.LIVE
        dictate("and bread")
        phone.awaitIdle()

        val upload = phone.openAi.uploads.single()
        assertEquals(listOf("OpenDictate", "Koog"), upload.keywords)
        assertEquals(listOf("ru", "en"), upload.languages)
        val session = phone.openAi.liveSessions.single()
        assertEquals(listOf("OpenDictate", "Koog"), session.keywords)
        assertEquals(listOf("ru", "en"), session.languages)
    }

    @Test fun `word replacements apply to the text that reaches the field`() {
        phone.app.replacementStore.save(null, "milk", "oat milk")
        phone.screen.focus(field)

        dictate("buy milk")

        awaitText(field, "Note: buy oat milk")
    }

    @Test fun `the menu adds the selected word to the dictionary`() {
        val selected = FakeField(text = "ask Koog today", cursor = 4, selectionEnd = 8)
        phone.screen.focus(selected)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.openMenu()
        phone.tapMenu(R.string.dictionary_add_action)

        assertTrue("Koog" in phone.settings.prompt.lines())
        assertEquals("ask Koog today", selected.value)
    }

    @Test fun `the menu dictates once with post-processing set the other way`() {
        phone.openAi.postProcess = { "Buy milk." }
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.openMenu()
        phone.tapMenu(R.string.overlay_with_postprocessing)
        phone.say("buy milk")
        phone.tapButton()
        awaitText(field, "Note: Buy milk.")
        phone.awaitIdle()
        assertFalse("The saved setting stays as it was", phone.settings.postProcessing.enabled)

        dictate(" today")
        awaitText(field, "Note: Buy milk.Today")
        assertEquals("The next ordinary dictation is not post-processed", 1, phone.openAi.postProcessed.size)
    }

    @Test fun `the menu transcribes the last recording again with the Accurate model`() {
        phone.settings.model = TranscriptionModel.LIVE
        phone.screen.focus(field)
        dictate("by milk")
        phone.awaitIdle()
        assertEquals("Note: by milk", field.value)

        // The saved recording, as the Accurate model hears it.
        phone.openAi.hearLastRecordingAs("buy milk")
        phone.openMenu()
        phone.tapMenu(R.string.overlay_last_dictation_description)

        awaitText(field, "Note: by milkbuy milk")
        phone.awaitIdle()
        val upload = phone.openAi.uploads.single()
        assertEquals("gpt-transcribe", upload.model)
        assertTrue(upload.audioBytes > 44)
        assertEquals("Nothing is recorded again", 1, phone.microphone.recordings)
    }

    @Test fun `the menu pastes the last transcript into another field`() {
        phone.screen.focus(field)
        dictate("buy milk")
        awaitText(field, "Note: buy milk")
        phone.awaitIdle()

        val other = FakeField(app = "com.example.chat")
        phone.screen.focus(other)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)
        phone.openMenu()
        phone.tapMenu(R.string.overlay_paste_last_description)

        awaitText(other, "buy milk")
        assertEquals("Pasting transcribes nothing", 1, phone.openAi.requestCount)
    }

    // A phone button opens the same menu

    private val menuOpen get() = phone.text(R.string.overlay_paste_last_description) in phone.menu

    @Test fun `a double press of the Plus Key opens the menu instead of dictating and the next one closes it`() {
        phone.bind(ButtonAction.DICTATION, LOG_BUTTON, ButtonGesture.PRESS)
        phone.bind(ButtonAction.MENU, LOG_BUTTON, ButtonGesture.DOUBLE_PRESS)
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.press(LOG_BUTTON)
        phone.advance(100)
        phone.press(LOG_BUTTON)
        phone.await("the menu to open") { menuOpen }
        phone.awaitIdle()
        assertEquals("Note: ", field.value)
        assertEquals("The replaced press sends nothing", 0, phone.openAi.requestCount)

        phone.press(LOG_BUTTON)
        phone.advance(100)
        phone.press(LOG_BUTTON)
        phone.await("the menu to close") { phone.menu.isEmpty() }
        phone.awaitIdle()
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)
        phone.advance(600)
        assertTrue("The menu stays closed", phone.menu.isEmpty())
        assertEquals(0, phone.openAi.requestCount)
    }

    @Test fun `a press opens the menu with its button even where the button is turned off`() {
        phone.settings.floatingButtonVisible = false
        phone.bind(ButtonAction.MENU, SIDE_KEY, ButtonGesture.PRESS)
        val selected = FakeField(text = "ask Koog today", cursor = 4, selectionEnd = 8)
        phone.screen.focus(selected)
        phone.advance(200)
        assertNull(phone.buttonLabel)

        phone.press(SIDE_KEY)
        phone.await("the menu to open") { menuOpen }
        phone.tapMenu(R.string.dictionary_add_action)

        assertTrue("Koog" in phone.settings.prompt.lines())
        phone.await("the button to leave with its menu") { phone.buttonLabel == null && phone.menu.isEmpty() }
    }

    @Test fun `without a field a button bound to the menu opens nothing`() {
        phone.bind(ButtonAction.MENU, LOG_BUTTON, ButtonGesture.PRESS)

        phone.press(LOG_BUTTON)

        assertEquals(phone.text(R.string.menu_no_field), phone.toast)
        assertTrue(phone.menu.isEmpty())
    }
}
