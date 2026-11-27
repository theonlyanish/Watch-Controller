package dev.anish.watchcontroller.input

/**
 * Turns a short recording of the wearer's own movements into tuned values. Each result is
 * clamped to a sane range so one odd recording can't make a gesture unusable.
 */
object Calibration {
    /** Steps the knob should give across the wearer's full comfortable roll. */
    const val KNOB_STEPS_ACROSS_RANGE = 8f

    /**
     * Pointer deadband from rest: the 95th percentile of the hand's (smoothed) rotation speed
     * while holding still in the air, kept within 0.04-0.08 rad/s around the hand-tuned 0.06.
     *
     * The window is narrow on purpose. Three wizard runs minutes apart on the same wrist gave a
     * p95 of 0.018 in one and over 0.067 in another: a 3 second hold says more about how still
     * the arm happened to be than about the wearer's tremor. Below 0.04 the cursor jitters at
     * rest; above 0.08 slow precise moves get swallowed. Tuning can still go outside it.
     */
    fun deadband(restSpeeds: FloatArray): Float? {
        if (restSpeeds.size < 50) return null
        return percentile(restSpeeds, 0.95f).coerceIn(0.04f, 0.08f)
    }

    fun percentile(values: FloatArray, p: Float): Float {
        val sorted = values.sorted()
        return sorted[(sorted.size * p).toInt().coerceAtMost(sorted.size - 1)]
    }

    /** Knob degrees per step from the comfortable roll range (max minus min, degrees). */
    fun knobDegPerStep(rangeDeg: Float): Float? {
        if (rangeDeg < 20f) return null // didn't really roll
        return (rangeDeg / KNOB_STEPS_ACROSS_RANGE).coerceIn(8f, 30f)
    }

    /**
     * Flick threshold from practice flicks' peak yaw rates (rad/s, outward): 70% of the median,
     * so a slightly lazier flick still counts. Floor of 4.0 because ordinary arm movement
     * reached 3.1-4.3 rad/s on the wrist; 60% with a 3.5 floor gave 3.99 there.
     */
    fun flickThreshold(peaks: List<Float>): Float? {
        if (peaks.size < 3) return null
        val sorted = peaks.sorted()
        val median = sorted[sorted.size / 2]
        return (median * 0.7f).coerceIn(4.0f, 8f)
    }
}
