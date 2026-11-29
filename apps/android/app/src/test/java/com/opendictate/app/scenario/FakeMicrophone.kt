package com.opendictate.app.scenario

import android.media.AudioRecord
import java.util.concurrent.CopyOnWriteArraySet
import org.robolectric.shadows.ShadowAudioRecord

/**
 * The phone's microphone: the app's own recorder reads steady sound from it at a recorder's pace,
 * so a scenario can tell whether the app is recording.
 */
internal class FakeMicrophone : ShadowAudioRecord.AudioRecordSourceProvider {
    private val records = CopyOnWriteArraySet<AudioRecord>()

    /** How many times the app opened the microphone. */
    val recordings: Int get() = records.size

    val isRecording: Boolean
        get() = records.any { it.recordingState == AudioRecord.RECORDSTATE_RECORDING }

    private val source = object : ShadowAudioRecord.AudioRecordSource {
        override fun readInByteArray(audioData: ByteArray, offsetInBytes: Int, sizeInBytes: Int, isBlocking: Boolean): Int {
            Thread.sleep(CHUNK_MILLIS)
            audioData.fill(1, offsetInBytes, offsetInBytes + sizeInBytes)
            return sizeInBytes
        }
    }

    override fun get(audioRecord: AudioRecord): ShadowAudioRecord.AudioRecordSource {
        records += audioRecord
        return source
    }

    private companion object {
        /** Faster than the real 40 ms chunks, so a recording has audio after a moment. */
        const val CHUNK_MILLIS = 5L
    }
}
