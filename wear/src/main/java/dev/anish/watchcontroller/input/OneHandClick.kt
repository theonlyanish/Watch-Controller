package dev.anish.watchcontroller.input

import kotlin.math.abs

/**
 * Experiment: clicking without the other hand, while the cursor follows the wrist
 * hands-free.
 */

/**
 * Recent cursor reports, so a click can undo the motion that happened while it was being made.
 * A double pinch moves the wrist, and the system only reports the gesture a moment later, so
 * by then the cursor has drifted off target.
 */
class MotionHistory(private val capacity: Int = 128) {
    private val t = LongArray(capacity)
    private val dx = IntArray(capacity)
    private val dy = IntArray(capacity)
    private var head = 0
    private var count = 0

    fun clear() {
        count = 0
    }

    fun add(time: Long, x: Int, y: Int) {
        val i = (head + count) % capacity
        t[i] = time; dx[i] = x; dy[i] = y
        if (count < capacity) count++ else head = (head + 1) % capacity
    }

    /** Sum of motion reported at or after [since]. */
    fun sumSince(since: Long): IntArray {
        var sx = 0; var sy = 0
        for (k in 0 until count) {
            val i = (head + k) % capacity
            if (t[i] >= since) { sx += dx[i]; sy += dy[i] }
        }
        return intArrayOf(sx, sy)
    }
}

/**
 * Dwell to click: once the cursor is at least [minMove] counts away from where it last clicked
 * (net distance, not path length), holding it still for [dwellNanos] clicks. Wobbling in place
 * adds path but not distance, so resting never clicks twice in the same spot. The first test
 * counted path length and fired two clicks within 2-17 counts of the previous one.
 */
class DwellClicker(private val dwellNanos: Long, private val minMove: Int) {
    private var lastMove = 0L
    private var netX = 0
    private var netY = 0

    fun reset(now: Long) {
        lastMove = now; netX = 0; netY = 0
    }

    fun onMove(now: Long, dx: Int, dy: Int) {
        lastMove = now
        netX += dx; netY += dy
    }

    /** Call every sample; true when a dwell click should fire now. */
    fun onTick(now: Long): Boolean {
        if (abs(netX) + abs(netY) < minMove || now - lastMove < dwellNanos) return false
        netX = 0; netY = 0
        return true
    }
}
