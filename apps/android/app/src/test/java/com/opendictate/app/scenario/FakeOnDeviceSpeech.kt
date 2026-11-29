package com.opendictate.app.scenario

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.opendictate.app.audio.PcmAudioRecorder
import com.opendictate.app.model.DictationError
import com.opendictate.app.ondevice.OnDeviceTranscriber
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * The phone's own speech recognition, in place of ML Kit, which needs a real phone. It records
 * through the app's recorder and reports what the scenario says as cumulative text, as ML Kit does.
 */
internal class FakeOnDeviceSpeech : OnDeviceTranscriber {
    private var heard = StringBuilder()
    private var onPartial: ((String) -> Unit)? = null

    /** How many dictations the phone recognized itself. */
    var sessions = 0
        private set

    fun say(words: String) {
        heard.append(words)
        onPartial?.invoke(heard.toString())
    }

    override suspend fun transcribe(
        locale: String,
        scope: CoroutineScope,
        recorder: PcmAudioRecorder,
        waitForStop: suspend () -> Unit,
        onReady: () -> Unit,
        onPartial: (String) -> Unit,
        onAudio: (ByteArray) -> Unit,
    ): Either<DictationError, String> {
        sessions++
        heard = StringBuilder()
        try {
            recorder.start(scope, onAudio)
            this.onPartial = onPartial
            onReady()
            waitForStop()
            recorder.stop()
            return heard.toString().trim().takeIf(String::isNotEmpty)?.right() ?: DictationError.EmptyResult.left()
        } finally {
            this.onPartial = null
            withContext(NonCancellable) { recorder.stop() }
        }
    }
}
