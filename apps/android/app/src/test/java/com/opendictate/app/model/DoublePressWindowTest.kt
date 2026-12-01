package com.opendictate.app.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DoublePressWindowTest {
    @Test fun storedValuesOutsideTheRangeOrOffTheStepUseTheDefault() {
        assertEquals(800L, DoublePressWindow.fromStored(800))
        assertEquals(DoublePressWindow.DEFAULT_MS, DoublePressWindow.fromStored(0))
        assertEquals(DoublePressWindow.DEFAULT_MS, DoublePressWindow.fromStored(5_000))
        assertEquals(DoublePressWindow.DEFAULT_MS, DoublePressWindow.fromStored(812))
    }

    @Test fun theSliderSnapsToTheNearestStepWithinTheRange() {
        assertEquals(800L, DoublePressWindow.snap(812f))
        assertEquals(900L, DoublePressWindow.snap(870f))
        assertEquals(DoublePressWindow.MIN_MS, DoublePressWindow.snap(0f))
        assertEquals(DoublePressWindow.MAX_MS, DoublePressWindow.snap(9_000f))
    }

    @Test fun everySliderStopIsAValidWindow() {
        val stops = (0..DoublePressWindow.STEPS + 1).map { DoublePressWindow.MIN_MS + it * DoublePressWindow.STEP_MS }
        assertEquals(DoublePressWindow.MAX_MS, stops.last())
        assertTrue(stops.all(DoublePressWindow::isValid))
        assertTrue(DoublePressWindow.isValid(DoublePressWindow.DEFAULT_MS))
        assertFalse(DoublePressWindow.isValid(DoublePressWindow.MAX_MS + DoublePressWindow.STEP_MS))
    }
}
