package com.opendictate.app.scenario

import android.accessibilityservice.FingerprintGestureController
import android.view.KeyEvent
import com.opendictate.app.R
import com.opendictate.app.model.ButtonAction
import com.opendictate.app.model.ButtonGesture
import com.opendictate.app.model.DictationCommand
import com.opendictate.app.model.PhoneButton
import com.opendictate.app.scenario.ScenarioPhone.Companion.LOG_BUTTON
import com.opendictate.app.scenario.ScenarioPhone.Companion.SIDE_KEY
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every way to start and finish dictation into the focused field ends with the words at the cursor. */
internal class DictationTriggerScenarioTest : PhoneScenario() {
    private val field = FakeField(text = "Note: ")

    @Test fun `a tap on the button above the keyboard starts dictation and a second tap finishes it`() {
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.tapButton()
        phone.say("buy milk")
        assertEquals(phone.text(R.string.overlay_active_dictation_description), phone.buttonLabel)
        assertEquals("Accurate dictation writes nothing while the user speaks", "Note: ", field.value)

        phone.tapButton()
        awaitText(field, "Note: buy milk")
        assertEquals("The cursor follows the dictated words", 14, field.selectionStart)
        phone.awaitIdle()
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)
        assertEquals(1, phone.microphone.recordings)
        assertEquals("buy milk", phone.lastTranscript)
    }

    @Test fun `dictation replaces the selected text`() {
        val selected = FakeField(text = "buy milk today", cursor = 4, selectionEnd = 8)
        phone.screen.focus(selected)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.tapButton()
        phone.say("bread")
        phone.tapButton()

        awaitText(selected, "buy bread today")
        assertEquals(9, selected.selectionStart)
    }

    @Test fun `a press of a bound key starts dictation and the next press finishes it`() {
        phone.bind(ButtonAction.DICTATION, SIDE_KEY, ButtonGesture.PRESS)
        phone.screen.focus(field)

        assertTrue("The app keeps a key it acts on from Android", phone.keyDown(SIDE_KEY.keyCode))
        phone.keyUp(SIDE_KEY.keyCode)
        phone.say("buy milk")
        phone.press(SIDE_KEY)

        awaitText(field, "Note: buy milk")
        phone.awaitIdle()
    }

    @Test fun `a held key dictates until it is released`() {
        phone.bind(ButtonAction.DICTATION, SIDE_KEY, ButtonGesture.HOLD)
        phone.screen.focus(field)

        phone.down(SIDE_KEY)
        phone.say("buy milk")
        phone.up(SIDE_KEY)

        awaitText(field, "Note: buy milk")
        phone.awaitIdle()
    }

    @Test fun `one key dictates on a press and edits by voice while held`() {
        phone.bind(ButtonAction.DICTATION, SIDE_KEY, ButtonGesture.PRESS)
        phone.bind(ButtonAction.VOICE_EDIT, SIDE_KEY, ButtonGesture.HOLD)
        phone.openAi.edit = { text, instruction -> "$text, $instruction" }
        phone.screen.focus(field)

        phone.press(SIDE_KEY)
        phone.say("buy milk")
        phone.press(SIDE_KEY)
        awaitText(field, "Note: buy milk")
        phone.awaitIdle()

        phone.hold(SIDE_KEY)
        phone.say("urgent")
        phone.up(SIDE_KEY)
        awaitText(field, "Note: buy milk, urgent")
        phone.awaitIdle()
    }

    @Test fun `a double press replaces the dictation its first press started with its own action`() {
        phone.bind(ButtonAction.DICTATION, LOG_BUTTON, ButtonGesture.PRESS)
        phone.bind(ButtonAction.ALTERNATE_DICTATION, LOG_BUTTON, ButtonGesture.DOUBLE_PRESS)
        phone.openAi.postProcess = { "$it." }
        phone.screen.focus(field)

        phone.press(LOG_BUTTON)
        phone.advance(100)
        phone.press(LOG_BUTTON)
        phone.await("the alternate dictation to record") { phone.state.postProcessingEnabled && phone.microphone.isRecording }
        phone.say("buy milk")
        phone.advance(600)
        phone.press(LOG_BUTTON)

        awaitText(field, "Note: buy milk.")
        phone.awaitIdle()
        assertEquals("The replaced dictation sends nothing", 1, phone.openAi.uploads.size)
    }

    @Test fun `a longer double press interval catches a slower second press`() {
        phone.bind(ButtonAction.DICTATION, LOG_BUTTON, ButtonGesture.PRESS)
        phone.bind(ButtonAction.ALTERNATE_DICTATION, LOG_BUTTON, ButtonGesture.DOUBLE_PRESS)
        phone.openAi.postProcess = { "$it." }
        phone.screen.focus(field)

        phone.press(LOG_BUTTON)
        phone.awaitListening()
        phone.say("buy milk")
        phone.advance(700)
        phone.press(LOG_BUTTON)
        awaitText(field, "Note: buy milk")
        phone.awaitIdle()
        assertEquals("With the default interval the slow second press finishes dictation", 1, phone.openAi.uploads.size)

        phone.setDoublePressWindow(1_000)
        phone.press(LOG_BUTTON)
        phone.advance(700)
        phone.press(LOG_BUTTON)
        phone.await("the alternate dictation to record") { phone.state.postProcessingEnabled && phone.microphone.isRecording }
        phone.say("eggs")
        phone.advance(1_100)
        phone.press(LOG_BUTTON)
        phone.awaitIdle()
        assertTrue("The alternate dictation writes its words: ${field.value}", field.value.endsWith("eggs."))
        assertEquals("The replaced dictation sends nothing", 2, phone.openAi.uploads.size)
    }

    @Test fun `a volume key dictates only while held and keeps its short press`() {
        val volumeDown = PhoneButton.Key(KeyEvent.KEYCODE_VOLUME_DOWN)
        phone.bind(ButtonAction.DICTATION, volumeDown, ButtonGesture.HOLD)
        phone.screen.focus(field)

        phone.press(volumeDown)
        phone.advance(600)
        assertEquals("A short press changes the volume and records nothing", 0, phone.microphone.recordings)

        phone.hold(volumeDown)
        phone.say("buy milk")
        phone.up(volumeDown)
        awaitText(field, "Note: buy milk")
    }

    @Test fun `a button found in the system log starts dictation and its next press finishes it`() {
        phone.bind(ButtonAction.DICTATION, LOG_BUTTON, ButtonGesture.PRESS)
        phone.screen.focus(field)

        phone.press(LOG_BUTTON)
        phone.say("buy milk")
        phone.press(LOG_BUTTON)

        awaitText(field, "Note: buy milk")
        phone.awaitIdle()
    }

    @Test fun `the accessibility shortcut starts dictation and its next use finishes it`() {
        phone.bind(ButtonAction.DICTATION, PhoneButton.AccessibilityShortcut, ButtonGesture.PRESS)
        phone.screen.focus(field)

        phone.press(PhoneButton.AccessibilityShortcut)
        phone.say("buy milk")
        phone.press(PhoneButton.AccessibilityShortcut)

        awaitText(field, "Note: buy milk")
        phone.awaitIdle()
    }

    @Test fun `a swipe on the fingerprint sensor starts dictation and the next swipe finishes it`() {
        phone.bind(ButtonAction.DICTATION, PhoneButton.FingerprintSensor, ButtonGesture.SWIPE_DOWN)
        phone.screen.focus(field)

        phone.swipeFingerprint(FingerprintGestureController.FINGERPRINT_GESTURE_SWIPE_UP)
        phone.advance(200)
        assertEquals("A swipe that is not bound does nothing", 0, phone.microphone.recordings)

        phone.swipeFingerprint(FingerprintGestureController.FINGERPRINT_GESTURE_SWIPE_DOWN)
        phone.say("buy milk")
        phone.swipeFingerprint(FingerprintGestureController.FINGERPRINT_GESTURE_SWIPE_DOWN)

        awaitText(field, "Note: buy milk")
        phone.awaitIdle()
    }

    @Test fun `another app starts and finishes dictation with broadcasts`() {
        phone.screen.focus(field)

        phone.broadcast(DictationCommand.START)
        phone.say("buy milk")
        phone.broadcast(DictationCommand.STOP)
        awaitText(field, "Note: buy milk")
        phone.awaitIdle()

        phone.broadcast(DictationCommand.TOGGLE)
        phone.say(" and bread")
        phone.broadcast(DictationCommand.TOGGLE)
        awaitText(field, "Note: buy milkand bread")
        phone.awaitIdle()
    }

    @Test fun `another app cancels dictation with a broadcast and nothing is transcribed`() {
        phone.screen.focus(field)

        phone.broadcast(DictationCommand.START)
        phone.say("buy milk")
        phone.broadcast(DictationCommand.CANCEL)

        phone.awaitIdle()
        assertEquals("Note: ", field.value)
        assertEquals(0, phone.openAi.requestCount)
    }

    @Test fun `a command activity dictates into the focused field although opening it closes the keyboard`() {
        phone.screen.focus(field)

        phone.openCommandActivity(DictationCommand.START)
        assertFalse(phone.screen.keyboardShown)
        phone.say("buy milk")
        phone.openCommandActivity(DictationCommand.STOP)

        awaitText(field, "Note: buy milk")
        phone.awaitIdle()
    }

    @Test fun `dictation from a command activity is cancelled when its field loses focus`() {
        phone.screen.focus(field)
        phone.openCommandActivity(DictationCommand.START)
        phone.say("buy milk")

        phone.screen.open("com.example.launcher")
        phone.advance(1_500)

        phone.awaitIdle()
        assertEquals("Note: ", field.value)
        assertEquals(0, phone.openAi.requestCount)
    }

    @Test fun `dictation started by a key finishes with a tap on the button above the keyboard`() {
        phone.bind(ButtonAction.DICTATION, SIDE_KEY, ButtonGesture.PRESS)
        phone.screen.focus(field)

        phone.press(SIDE_KEY)
        phone.say("buy milk")
        phone.awaitButton(R.string.overlay_active_dictation_description)
        phone.tapButton()

        awaitText(field, "Note: buy milk")
    }

    @Test fun `with the button above the keyboard turned off a key dictates under the banner at the top`() {
        phone.settings.floatingButtonVisible = false
        phone.bind(ButtonAction.DICTATION, SIDE_KEY, ButtonGesture.PRESS)
        phone.screen.focus(field)
        phone.advance(200)
        assertNull("The button stays hidden without a session", phone.buttonLabel)

        phone.press(SIDE_KEY)
        phone.awaitBanner(R.string.status_banner_dictation_listening)
        phone.say("buy milk")
        assertNull(phone.buttonLabel)
        phone.press(SIDE_KEY)

        awaitText(field, "Note: buy milk")
        phone.awaitIdle()
        phone.await("the banner to leave") { phone.banner == null }
    }

    @Test fun `the button swiped away stays hidden until the keyboard opens again`() {
        phone.bind(ButtonAction.DICTATION, SIDE_KEY, ButtonGesture.PRESS)
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.dismissButton()
        phone.advance(300)
        assertNull(phone.buttonLabel)

        phone.screen.hideKeyboard()
        phone.advance(300)
        phone.screen.showKeyboard()
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)
    }

    @Test fun `a key without a text field stays with Android`() {
        phone.bind(ButtonAction.DICTATION, SIDE_KEY, ButtonGesture.PRESS)
        phone.screen.open("com.example.launcher")

        assertFalse(phone.keyDown(SIDE_KEY.keyCode))
        assertFalse(phone.keyUp(SIDE_KEY.keyCode))
        phone.advance(200)
        assertEquals(0, phone.microphone.recordings)
    }

    @Test fun `a button without a text field explains what it needs`() {
        phone.bind(ButtonAction.DICTATION, LOG_BUTTON, ButtonGesture.PRESS)
        phone.screen.open("com.example.launcher")

        phone.press(LOG_BUTTON)
        phone.advance(200)

        assertEquals(phone.text(R.string.command_no_field), phone.toast)
        assertEquals(0, phone.microphone.recordings)
    }
}
