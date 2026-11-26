package dev.anish.watchcontroller.input

import kotlin.math.sign

/**
 * Turns a continuous signed travel (crown pixels now, wrist roll later) into whole detents.
 *
 * Keeps the remainder between calls so slow turns still add up. A reversal throws the remainder
 * away, so turning back always takes a full detent and a wobble at rest never fires a step.
 */
class DetentAccumulator(private val size: Float) {
    private var remainder = 0f

    /** Add travel; returns detents crossed (signed). */
    fun add(delta: Float): Int {
        if (delta == 0f) return 0
        if (remainder != 0f && delta.sign != remainder.sign) remainder = 0f
        remainder += delta
        val steps = (remainder / size).toInt() // truncates toward zero
        remainder -= steps * size
        return steps
    }

    fun reset() {
        remainder = 0f
    }
}
