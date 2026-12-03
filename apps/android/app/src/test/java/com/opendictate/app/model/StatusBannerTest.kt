package com.opendictate.app.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusBannerTest {
    @Test
    fun fieldStageFollowsTranscriptionThenTheTextModel() {
        assertEquals(StatusBanner(StatusBannerKind.DICTATION, StatusBannerStage.LISTENING),
            StatusBanner.field(voiceEdit = false, processing = false, textStage = false))
        assertEquals(StatusBanner(StatusBannerKind.DICTATION, StatusBannerStage.TRANSCRIBING),
            StatusBanner.field(voiceEdit = false, processing = true, textStage = false))
        assertEquals(StatusBanner(StatusBannerKind.VOICE_EDIT, StatusBannerStage.PROCESSING),
            StatusBanner.field(voiceEdit = true, processing = true, textStage = true))
    }

    @Test
    fun onlyListeningAcceptsAStop() {
        assertTrue(StatusBanner.field(voiceEdit = false, processing = false, textStage = false).acceptsStop)
        assertFalse(StatusBanner.field(voiceEdit = false, processing = true, textStage = false).acceptsStop)
        assertFalse(StatusBanner.field(voiceEdit = true, processing = true, textStage = true).acceptsStop)
    }

    @Test
    fun swipeArmsUpwardOrToEitherSide() {
        val density = 2f
        val threshold = StatusBannerSwipe.THRESHOLD_DP * density
        assertTrue(StatusBannerSwipe.isArmed(threshold, 0f, density))
        assertTrue(StatusBannerSwipe.isArmed(-threshold, 0f, density))
        assertTrue(StatusBannerSwipe.isArmed(0f, -threshold, density))
        assertFalse(StatusBannerSwipe.isArmed(threshold - 1f, 0f, density))
        assertTrue(StatusBannerSwipe.isSideways(-30f, -10f))
        assertFalse(StatusBannerSwipe.isSideways(10f, -30f))
    }

    @Test
    fun downwardDragNeverArms() {
        val density = 2f
        assertFalse(StatusBannerSwipe.isArmed(0f, 500f, density))
        assertEquals(0f, StatusBannerSwipe.progress(0f, 500f, density))
    }
}
