package com.opendictate.app.scenario

import android.view.WindowManager
import com.opendictate.app.R
import com.opendictate.app.data.SecureApiKeyStore
import com.opendictate.app.model.ButtonAction
import com.opendictate.app.model.ButtonGesture
import com.opendictate.app.model.DictationCommand
import com.opendictate.app.model.MenuAction
import com.opendictate.app.model.MenuItem
import com.opendictate.app.model.OverlayMenu
import com.opendictate.app.model.PostProcessingSettings
import com.opendictate.app.model.TranscriptionModel
import com.opendictate.app.scenario.ScenarioPhone.Companion.SIDE_KEY
import com.opendictate.app.service.DictationPhase
import com.opendictate.app.service.DictationProcessingStage
import java.util.concurrent.CountDownLatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The screen stays awake for as long as a session is recording, transcribing, or processing text,
 * and returns to normal timeout behavior as soon as it finishes, fails, or is cancelled.
 */
internal class KeepScreenOnScenarioTest : PhoneScenario() {
    private val field = FakeField(text = "Note: ")

    @Test fun `idle button and open actions menu do not keep the screen awake`() {
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)
        assertFalse(phone.screenKeptAwake)

        phone.openMenu()
        assertFalse(phone.screenKeptAwake)
    }

    @Test fun `accurate dictation keeps the screen awake through recording, transcription, and post-processing`() {
        phone.settings.postProcessing = PostProcessingSettings(enabled = true)
        val postProcessingEntered = CountDownLatch(1)
        val postProcessingGate = CountDownLatch(1)
        phone.openAi.postProcess = { text ->
            postProcessingEntered.countDown()
            postProcessingGate.await()
            "$text."
        }
        phone.openAi.hold()
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)
        assertFalse(phone.screenKeptAwake)

        phone.tapButton()
        phone.say("buy milk")
        assertTrue("Recording keeps the screen awake", phone.screenKeptAwake)

        phone.tapButton()
        phone.await("transcription upload") { phone.openAi.uploads.size == 1 }
        assertEquals(DictationProcessingStage.TRANSCRIPTION, phone.state.activeProcessingStage)
        assertTrue("Transcription keeps the screen awake", phone.screenKeptAwake)

        phone.openAi.release()
        phone.await("post-processing request") { postProcessingEntered.count == 0L }
        assertEquals(DictationProcessingStage.POST_PROCESSING, phone.state.activeProcessingStage)
        assertTrue("Post-processing keeps the screen awake", phone.screenKeptAwake)

        postProcessingGate.countDown()
        awaitText(field, "Note: buy milk.")
        assertFalse("Screen timeout resumes once text is inserted", phone.screenKeptAwake)
        phone.awaitIdle()
        assertFalse(phone.screenKeptAwake)
    }

    @Test fun `live dictation keeps the screen awake while listening and finalizing`() {
        phone.settings.model = TranscriptionModel.LIVE
        phone.openAi.hold()
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.tapButton()
        phone.say("buy milk")
        assertTrue(phone.screenKeptAwake)

        phone.tapButton()
        phone.await("live commit") { phone.openAi.liveSessions.singleOrNull()?.committed == true }
        assertTrue(phone.screenKeptAwake)

        phone.openAi.release()
        phone.await("live completion") { phone.phase == DictationPhase.COMPLETED }
        assertFalse(phone.screenKeptAwake)
        phone.awaitIdle()
        assertFalse(phone.screenKeptAwake)
    }

    @Test fun `on-device dictation keeps the screen awake while listening`() {
        phone.settings.model = TranscriptionModel.ON_DEVICE
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.tapButton()
        phone.say("buy milk")
        assertTrue(phone.screenKeptAwake)

        phone.tapButton()
        phone.await("on-device completion") { phone.phase == DictationPhase.COMPLETED }
        assertEquals("Note: buy milk", field.value)
        assertFalse(phone.screenKeptAwake)
        phone.awaitIdle()
    }

    @Test fun `voice editing keeps the screen awake through recording and transformation`() {
        phone.openAi.edit = { text, instruction -> "$text [$instruction]" }
        phone.openAi.hold()
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.openMenu()
        phone.tapMenu(R.string.overlay_start_transformation)
        phone.say("make it urgent")
        assertTrue(phone.screenKeptAwake)

        phone.tapButton()
        phone.await("instruction upload") { phone.openAi.uploads.size == 1 }
        assertTrue(phone.screenKeptAwake)

        val editGate = CountDownLatch(1)
        val editEntered = CountDownLatch(1)
        phone.openAi.edit = { text, instruction ->
            editEntered.countDown()
            editGate.await()
            "$text [$instruction]"
        }
        phone.openAi.release()
        phone.await("transformation request") { editEntered.count == 0L }
        assertEquals(DictationProcessingStage.TRANSFORMATION, phone.state.activeProcessingStage)
        assertTrue(phone.screenKeptAwake)

        editGate.countDown()
        awaitText(field, "Note:  [make it urgent]")
        assertFalse(phone.screenKeptAwake)
        phone.awaitIdle()
    }

    @Test fun `a written request from the menu keeps the screen awake while transforming`() {
        val polite = MenuItem.Prompt("polite", "Polite", "make it polite")
        phone.settings.overlayMenu = OverlayMenu(listOf(polite))
        phone.openAi.edit = { text, instruction -> "$text [$instruction]" }
        phone.openAi.hold()
        val draft = FakeField(text = "buy milk")
        phone.screen.focus(draft)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.openMenu()
        phone.tapMenu("Polite")
        phone.await("request to reach the model") { phone.openAi.edits.isNotEmpty() }
        assertTrue(phone.screenKeptAwake)

        phone.openAi.release()
        awaitText(draft, "buy milk [make it polite]")
        assertFalse(phone.screenKeptAwake)
        phone.awaitIdle()
    }

    @Test fun `retrying the last dictation keeps the screen awake during processing`() {
        phone.settings.overlayMenu = OverlayMenu(listOf(MenuItem.Action(MenuAction.LAST_DICTATION)))
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)
        phone.tapButton()
        phone.say("buy milk")
        phone.tapButton()
        awaitText(field, "Note: buy milk")
        phone.awaitIdle()
        assertFalse(phone.screenKeptAwake)

        phone.openAi.hearLastRecordingAs("buy bread")
        phone.openAi.hold()
        phone.openMenu()
        phone.tapMenu(R.string.overlay_last_dictation_description)
        phone.await("retry upload") { phone.openAi.uploads.size == 2 }
        assertTrue(phone.screenKeptAwake)

        phone.openAi.release()
        awaitText(field, "Note: buy milkbuy bread")
        assertFalse(phone.screenKeptAwake)
        phone.awaitIdle()
    }

    @Test fun `status banner of a hidden button keeps the screen awake and releases on completion and cancel`() {
        phone.settings.floatingButtonVisible = false
        phone.bind(ButtonAction.DICTATION, SIDE_KEY, ButtonGesture.PRESS)
        phone.openAi.hold()
        phone.screen.focus(field)
        phone.advance(200)
        assertFalse(phone.screenKeptAwake)

        phone.press(SIDE_KEY)
        phone.awaitBanner(R.string.status_banner_dictation_listening)
        assertTrue("Banner keeps screen awake while recording", phone.screenKeptAwake)
        phone.say("buy milk")

        phone.press(SIDE_KEY)
        phone.await("transcription upload") { phone.openAi.uploads.size == 1 }
        assertTrue("Banner keeps screen awake while processing", phone.screenKeptAwake)

        phone.openAi.release()
        awaitText(field, "Note: buy milk")
        assertFalse("Banner releases keep-screen-on as soon as text is inserted", phone.screenKeptAwake)
        phone.awaitIdle()
        phone.await("banner to leave") { phone.banner == null }

        phone.press(SIDE_KEY)
        phone.awaitBanner(R.string.status_banner_dictation_listening)
        assertTrue(phone.screenKeptAwake)

        phone.swipeBannerUp()
        phone.awaitIdle()
        assertFalse("Cancelling from the banner releases keep-screen-on", phone.screenKeptAwake)
    }

    @Test fun `cancelling or failing a dictation releases keep-screen-on immediately`() {
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.tapButton()
        phone.say("buy milk")
        assertTrue(phone.screenKeptAwake)

        phone.cancelFromButton()
        phone.awaitIdle()
        assertFalse(phone.screenKeptAwake)

        phone.openAi.transcriptionStatus = 500
        phone.tapButton()
        phone.say("buy milk")
        assertTrue(phone.screenKeptAwake)
        phone.tapButton()
        phone.await("error state") { phone.phase == DictationPhase.ERROR }
        assertFalse("Error releases keep-screen-on without waiting for idle", phone.screenKeptAwake)
        phone.awaitIdle()
        assertFalse(phone.screenKeptAwake)
    }

    @Test fun `rebuilding the overlay for Liquid Glass during dictation keeps the screen awake on the button only`() {
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.tapButton()
        phone.say("buy milk")
        assertTrue(phone.screenKeptAwake)

        phone.settings.liquidGlass = true
        phone.await("glass button") { phone.overlayWindows == listOf("blur", "button") }
        assertTrue(phone.screenKeptAwake)
        assertTrue(
            "Blur windows must not hold FLAG_KEEP_SCREEN_ON",
            phone.blurs.none { it.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0 },
        )

        phone.tapButton()
        phone.await("on-device completion") { phone.phase == DictationPhase.COMPLETED }
        assertEquals("Note: buy milk", field.value)
        assertFalse(phone.screenKeptAwake)
        phone.awaitIdle()
    }

    @Test fun `external dictation panel keeps the screen awake only while active, never during consent`() {
        val pendingConsent = phone.requestSpeech(caller = "com.example.unapproved", allowed = false)
        assertFalse("Consent prompt must not keep the screen awake", pendingConsent.screenKeptAwake)

        phone.openAi.hold()
        val request = phone.requestSpeech()
        phone.await("external recording") { phone.state.external && phone.phase == DictationPhase.LISTENING }
        assertTrue("External recording keeps the screen awake", request.screenKeptAwake)
        phone.say("buy milk")

        phone.broadcast(DictationCommand.STOP)
        phone.await("external upload") { phone.openAi.uploads.size == 1 }
        assertTrue("External processing keeps the screen awake", request.screenKeptAwake)

        phone.openAi.release()
        phone.await("external answer") { request.answered }
        assertFalse("Completed external dictation releases keep-screen-on", request.screenKeptAwake)
        phone.awaitIdle()
    }

    @Test fun `a command that fails to start does not leave the screen kept awake`() {
        SecureApiKeyStore(phone.app).clear()
        phone.settings.floatingButtonVisible = false
        phone.bind(ButtonAction.DICTATION, SIDE_KEY, ButtonGesture.PRESS)
        phone.screen.focus(field)

        phone.press(SIDE_KEY)
        phone.advance(300)

        assertFalse(phone.screenKeptAwake)
        assertEquals(DictationPhase.IDLE, phone.phase)
    }
}
