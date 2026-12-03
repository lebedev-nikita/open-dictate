package com.opendictate.app.model

import kotlin.math.abs
import kotlin.math.max

/** The session a status banner reports. */
enum class StatusBannerKind { DICTATION, VOICE_EDIT }

enum class StatusBannerStage {
    /** Recording, or about to record; a tap finishes it. */
    LISTENING,
    TRANSCRIBING,
    /** Post-processing or voice editing. */
    PROCESSING,
}

/**
 * The banner at the top of the screen. It shows dictation into a field while the button above the
 * keyboard is off; the text itself appears in the field. A swipe away cancels the session.
 */
data class StatusBanner(val kind: StatusBannerKind, val stage: StatusBannerStage) {
    val acceptsStop: Boolean get() = stage == StatusBannerStage.LISTENING

    companion object {
        /** [textStage] is true once transcription is done and the text model works on the result. */
        fun field(voiceEdit: Boolean, processing: Boolean, textStage: Boolean): StatusBanner = StatusBanner(
            if (voiceEdit) StatusBannerKind.VOICE_EDIT else StatusBannerKind.DICTATION,
            when {
                !processing -> StatusBannerStage.LISTENING
                textStage -> StatusBannerStage.PROCESSING
                else -> StatusBannerStage.TRANSCRIBING
            },
        )
    }
}

/**
 * The banner sits at the top of the screen, so it is flicked away upward or to either side, like
 * a notification. Downward drags are ignored: they belong to the status bar.
 */
object StatusBannerSwipe {
    const val THRESHOLD_DP = 56f

    /** The distance that counts toward the swipe, in pixels. */
    fun distancePx(dxPx: Float, dyPx: Float): Float = max(abs(dxPx), -dyPx).coerceAtLeast(0f)

    fun isArmed(dxPx: Float, dyPx: Float, density: Float): Boolean =
        distancePx(dxPx, dyPx) >= THRESHOLD_DP * density

    fun progress(dxPx: Float, dyPx: Float, density: Float): Float =
        (distancePx(dxPx, dyPx) / (THRESHOLD_DP * density)).coerceIn(0f, 1f)

    /** A sideways swipe follows the finger sideways; otherwise the banner moves up. */
    fun isSideways(dxPx: Float, dyPx: Float): Boolean = abs(dxPx) >= -dyPx
}
