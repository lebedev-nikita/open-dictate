package com.opendictate.app.model

import com.opendictate.app.model.ButtonAction.AGENT_COMMAND
import com.opendictate.app.model.ButtonAction.DICTATION
import com.opendictate.app.model.ButtonAction.VOICE_EDIT
import com.opendictate.app.model.ButtonGesture.DOUBLE_PRESS
import com.opendictate.app.model.ButtonGesture.HOLD
import com.opendictate.app.model.ButtonGesture.PRESS
import com.opendictate.app.model.ButtonGesture.SWIPE_DOWN
import com.opendictate.app.model.ButtonGesture.SWIPE_LEFT
import com.opendictate.app.model.ButtonGesture.SWIPE_RIGHT
import com.opendictate.app.model.ButtonGesture.SWIPE_UP
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class ButtonBindingsTest {
    private val plusKey = PhoneButton.Log(LogButtonSignature("KEYLOG_OplusKeyEventUtil", "undefined keys", releaseLogged = true))
    private val pressOnly = PhoneButton.Log(LogButtonSignature("Hw", "press #", releaseLogged = false))
    private val volumeDown = PhoneButton.Key(DictationKeys.VOLUME_DOWN)
    private val camera = PhoneButton.Key(27)

    @Test
    fun buttonsOfferTheGesturesTheyCanTellApart() {
        assertEquals(setOf(PRESS, HOLD, DOUBLE_PRESS), plusKey.gestures)
        assertEquals(setOf(PRESS, DOUBLE_PRESS), pressOnly.gestures)
        assertEquals(setOf(HOLD), volumeDown.gestures)
        assertEquals(setOf(PRESS, HOLD, DOUBLE_PRESS), camera.gestures)
        // Android reports each use of its accessibility shortcut, never a release.
        assertEquals(setOf(PRESS, DOUBLE_PRESS), PhoneButton.AccessibilityShortcut.gestures)
        assertEquals(setOf(SWIPE_DOWN, SWIPE_UP, SWIPE_LEFT, SWIPE_RIGHT), PhoneButton.FingerprintSensor.gestures)
    }

    @Test
    fun onlyAndroidTriggersAreSystemTriggers() {
        assertTrue(PhoneButton.AccessibilityShortcut.isSystemTrigger)
        assertTrue(PhoneButton.FingerprintSensor.isSystemTrigger)
        assertFalse(plusKey.isSystemTrigger)
        assertFalse(camera.isSystemTrigger)
        assertFalse(PhoneButton.FingerprintSensor.keepsShortPress)
    }

    @Test
    fun eachSwipeRunsItsOwnAction() {
        val bindings = ButtonBindings()
            .bind(AGENT_COMMAND, PhoneButton.FingerprintSensor, SWIPE_DOWN)
            .bind(DICTATION, PhoneButton.FingerprintSensor, SWIPE_UP)
        assertEquals(AGENT_COMMAND, bindings.actionFor(PhoneButton.FingerprintSensor, SWIPE_DOWN))
        assertEquals(DICTATION, bindings.actionFor(PhoneButton.FingerprintSensor, SWIPE_UP))
        assertSame(bindings, bindings.bind(VOICE_EDIT, PhoneButton.FingerprintSensor, PRESS))
        assertSame(bindings, bindings.bind(VOICE_EDIT, PhoneButton.AccessibilityShortcut, HOLD))
        assertSame(bindings, bindings.bind(VOICE_EDIT, plusKey, SWIPE_LEFT))
        assertEquals(SWIPE_LEFT, bindings.freeGesture(VOICE_EDIT, PhoneButton.FingerprintSensor, PRESS))
        // Key and log buttons are not system triggers, so their key codes and log tags stay as they were.
        assertEquals(emptySet<Int>(), bindings.keyCodes)
        assertEquals(emptyList<LogButtonSignature>(), bindings.logSignatures)
    }

    @Test
    fun systemTriggersSurviveStorage() {
        val bindings = ButtonBindings()
            .bind(AGENT_COMMAND, PhoneButton.AccessibilityShortcut, PRESS)
            .bind(DICTATION, PhoneButton.FingerprintSensor, SWIPE_RIGHT)
            .bind(VOICE_EDIT, camera, HOLD)
        assertEquals(bindings, ButtonBindings.fromJson(bindings.toJson()))
        assertEquals(ButtonBindings(), ButtonBindings.fromJson("""[{"action":"DICTATION","gesture":"PRESS","system":"tap"}]"""))
        // A stored gesture the trigger cannot make is dropped.
        assertEquals(ButtonBindings(), ButtonBindings.fromJson(
            """[{"action":"DICTATION","gesture":"HOLD","system":"accessibilityShortcut"}]"""))
    }

    @Test
    fun eachActionRunsFromOneButtonAndGesture() {
        val bindings = ButtonBindings()
            .bind(DICTATION, plusKey, PRESS)
            .bind(AGENT_COMMAND, plusKey, HOLD)
            .bind(VOICE_EDIT, volumeDown, HOLD)
        assertEquals(DICTATION, bindings.actionFor(plusKey, PRESS))
        assertEquals(AGENT_COMMAND, bindings.actionFor(plusKey, HOLD))
        assertEquals(VOICE_EDIT, bindings.actionFor(volumeDown, HOLD))
        assertEquals(listOf(plusKey, volumeDown), bindings.buttons)
        // Moving an action replaces its binding.
        val moved = bindings.bind(DICTATION, camera, PRESS)
        assertNull(moved.actionFor(plusKey, PRESS))
        assertEquals(DICTATION, moved.actionFor(camera, PRESS))
        assertEquals(3, moved.bindings.size)
    }

    @Test
    fun takenOrMissingGesturesAreRefused() {
        val bindings = ButtonBindings().bind(DICTATION, plusKey, PRESS)
        assertSame(bindings, bindings.bind(AGENT_COMMAND, plusKey, PRESS))
        assertSame(bindings, bindings.bind(AGENT_COMMAND, pressOnly, HOLD))
        assertSame(bindings, bindings.bind(AGENT_COMMAND, volumeDown, PRESS))
        // An action can keep its own gesture.
        assertEquals(bindings, bindings.bind(DICTATION, plusKey, PRESS))
    }

    @Test
    fun freeGestureKeepsThePreferredOneWhenPossible() {
        val bindings = ButtonBindings().bind(DICTATION, plusKey, PRESS)
        assertEquals(HOLD, bindings.freeGesture(AGENT_COMMAND, plusKey, HOLD))
        assertEquals(HOLD, bindings.freeGesture(AGENT_COMMAND, plusKey, PRESS))
        assertEquals(HOLD, bindings.freeGesture(AGENT_COMMAND, volumeDown, PRESS))
        val full = bindings.bind(AGENT_COMMAND, plusKey, HOLD).bind(VOICE_EDIT, plusKey, DOUBLE_PRESS)
        assertNull(full.freeGesture(ButtonAction.ALTERNATE_DICTATION, plusKey, null))
        assertEquals(mapOf(PRESS to DICTATION, HOLD to AGENT_COMMAND), full.takenGestures(plusKey, VOICE_EDIT))
    }

    @Test
    fun jsonKeepsEveryBinding() {
        val bindings = ButtonBindings()
            .bind(DICTATION, plusKey, PRESS)
            .bind(AGENT_COMMAND, plusKey, HOLD)
            .bind(VOICE_EDIT, volumeDown, HOLD)
            .bind(ButtonAction.ALTERNATE_DICTATION, pressOnly, DOUBLE_PRESS)
        assertEquals(bindings, ButtonBindings.fromJson(bindings.toJson()))
    }

    @Test
    fun brokenStoredBindingsAreDropped() {
        assertEquals(ButtonBindings(), ButtonBindings.fromJson("not json"))
        assertEquals(ButtonBindings(), ButtonBindings.fromJson(null))
        val stored = """[{"action":"DICTATION","gesture":"PRESS","key":4},""" +
            """{"action":"VOICE_EDIT","gesture":"PRESS","key":25},""" +
            """{"action":"UNKNOWN","gesture":"PRESS","key":27},""" +
            """{"action":"AGENT_COMMAND","gesture":"HOLD","logTag":"a b","logMessage":"x","logRelease":true},""" +
            """{"action":"DICTATION","gesture":"HOLD","key":27}]"""
        // Back cannot be bound, volume cannot be pressed, and a tag with a space cannot filter logcat.
        assertEquals(ButtonBindings().bind(DICTATION, camera, HOLD), ButtonBindings.fromJson(stored))
    }

    @Test
    fun theSingleButtonBoundBeforeKeepsWhatItDid() {
        assertEquals(ButtonBindings().bind(DICTATION, plusKey, PRESS).bind(AGENT_COMMAND, plusKey, HOLD),
            ButtonBindings.fromLegacy(0, plusKey.signature))
        assertEquals(ButtonBindings().bind(DICTATION, pressOnly, PRESS).bind(AGENT_COMMAND, pressOnly, DOUBLE_PRESS),
            ButtonBindings.fromLegacy(0, pressOnly.signature))
        assertEquals(ButtonBindings().bind(DICTATION, volumeDown, HOLD), ButtonBindings.fromLegacy(DictationKeys.VOLUME_DOWN, null))
        assertEquals(ButtonBindings(), ButtonBindings.fromLegacy(0, null))
    }

    @Test
    fun aHiddenButtonKeepsItsNameWhileBound() {
        val bindings = ButtonBindings()
            .bind(DICTATION, plusKey, PRESS)
            .bind(AGENT_COMMAND, plusKey, HOLD)
            .rename(plusKey, "  Plus\n  Key ")
        assertEquals("Plus Key", bindings.nameOf(plusKey))
        // Moving one action away keeps the button and its name.
        assertEquals("Plus Key", bindings.unbind(DICTATION).nameOf(plusKey))
        // A name goes with the last action of its button, so binding it again starts unnamed.
        val unbound = bindings.unbind(DICTATION).unbind(AGENT_COMMAND)
        assertTrue(unbound.logNames.isEmpty())
        assertNull(unbound.bind(DICTATION, plusKey, PRESS).nameOf(plusKey))
    }

    @Test
    fun blankOrUnboundNamesAreRefused() {
        val bindings = ButtonBindings().bind(DICTATION, plusKey, PRESS).rename(plusKey, "Plus Key")
        assertNull(bindings.rename(plusKey, "   ").nameOf(plusKey))
        assertSame(bindings, bindings.rename(pressOnly, "Other"))
        assertEquals("x".repeat(ButtonBindings.MAX_NAME_LENGTH), bindings.rename(plusKey, "x".repeat(100)).nameOf(plusKey))
    }

    @Test
    fun removingAButtonDropsEveryActionAndItsName() {
        val bindings = ButtonBindings()
            .bind(DICTATION, plusKey, PRESS)
            .bind(AGENT_COMMAND, plusKey, HOLD)
            .bind(VOICE_EDIT, volumeDown, HOLD)
            .rename(plusKey, "Plus Key")
            .remove(plusKey)
        assertEquals(listOf(volumeDown), bindings.buttons)
        assertTrue(bindings.logNames.isEmpty())
    }

    @Test
    fun namesSurviveStorage() {
        val bindings = ButtonBindings()
            .bind(DICTATION, plusKey, PRESS)
            .bind(VOICE_EDIT, pressOnly, PRESS)
            .rename(plusKey, "Plus Key")
        val restored = ButtonBindings.fromJson(bindings.toJson())
        assertEquals(bindings, restored)
        assertNull(restored.nameOf(pressOnly))
        // Older settings without names still load.
        assertEquals(ButtonBindings(bindings.bindings), ButtonBindings.fromJson(ButtonBindings(bindings.bindings).toJson()))
    }
}
