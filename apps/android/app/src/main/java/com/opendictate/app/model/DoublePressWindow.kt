package com.opendictate.app.model

import kotlin.math.roundToLong

/**
 * How long after a press the next press of the same button still makes a double press. A longer
 * window is easier to hit, but a second press within it replaces the session instead of stopping it.
 */
object DoublePressWindow {
    const val DEFAULT_MS = 500L
    const val MIN_MS = 300L
    const val MAX_MS = 1_500L
    const val STEP_MS = 100L

    /** Slider stops between [MIN_MS] and [MAX_MS], excluding both ends. */
    const val STEPS = ((MAX_MS - MIN_MS) / STEP_MS - 1).toInt()

    fun isValid(ms: Long): Boolean = ms in MIN_MS..MAX_MS && (ms - MIN_MS) % STEP_MS == 0L

    /** An invalid stored value uses the default. */
    fun fromStored(ms: Long): Long = if (isValid(ms)) ms else DEFAULT_MS

    /** The nearest valid window to [ms]. */
    fun snap(ms: Float): Long =
        (MIN_MS + ((ms - MIN_MS) / STEP_MS).roundToLong() * STEP_MS).coerceIn(MIN_MS, MAX_MS)
}
