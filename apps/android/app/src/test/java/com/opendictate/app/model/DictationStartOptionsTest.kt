package com.opendictate.app.model

import org.junit.Assert.*
import org.junit.Test

class DictationStartOptionsTest {
    @Test fun `primary button keeps saved mode and processing policy`() {
        for (mode in TranscriptionModel.entries) for (enabled in listOf(false, true)) {
            val saved = PostProcessingSettings(enabled = enabled)
            val result = DictationStartOptions.resolve(mode, saved)
            assertEquals(mode, result.model)
            assertEquals(saved.forMode(mode), result.postProcessing)
        }
    }

    @Test fun `alternate choice enables processing once without changing saved settings`() {
        val saved = PostProcessingSettings(enabled = false)
        for (mode in TranscriptionModel.entries) {
            val result = DictationStartOptions.resolve(mode, saved, true)
            // Live has no final pass, so its one-time processing records for Accurate; the other modes keep theirs.
            assertEquals(if (mode == TranscriptionModel.LIVE) TranscriptionModel.ACCURATE else mode, result.model)
            assertTrue(result.postProcessing.shouldProcess)
            assertFalse(saved.enabled)
            assertEquals(saved.forMode(mode), DictationStartOptions.resolve(mode, saved).postProcessing)
        }
    }

    @Test fun `alternate choice disables only this session and preserves configured rules`() {
        val saved = PostProcessingSettings(enabled = true, formatValues = true,
            formats = ValueFormatting.systemDefaults(java.util.Locale.US))
        val result = DictationStartOptions.resolve(TranscriptionModel.ACCURATE, saved, false)
        assertFalse(result.postProcessing.shouldProcess)
        assertEquals(saved.formats, result.postProcessing.formats)
        assertTrue(DictationStartOptions.resolve(TranscriptionModel.ACCURATE, saved).postProcessing.shouldProcess)
    }

    @Test fun `on-device dictation post-processes and Live does not`() {
        val saved = PostProcessingSettings(enabled = true)
        assertTrue(DictationStartOptions.resolve(TranscriptionModel.ON_DEVICE, saved).postProcessing.shouldProcess)
        assertFalse(DictationStartOptions.resolve(TranscriptionModel.LIVE, saved).postProcessing.shouldProcess)
        val once = DictationStartOptions.resolve(TranscriptionModel.ON_DEVICE, saved, false)
        assertEquals(TranscriptionModel.ON_DEVICE, once.model)
        assertFalse(once.postProcessing.shouldProcess)
    }

    @Test fun `forced processing falls back to punctuation when all rule switches are off`() {
        val saved = PostProcessingSettings(enabled = false, punctuation = false)
        assertTrue(DictationStartOptions.resolve(TranscriptionModel.ACCURATE, saved, true).postProcessing.shouldProcess)
        assertFalse(saved.punctuation)
    }
}
