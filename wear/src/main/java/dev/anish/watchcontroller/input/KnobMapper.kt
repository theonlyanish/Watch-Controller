package dev.anish.watchcontroller.input

/**
 * Roll angle since the clutch engaged -> volume steps.
 *
 * Detent boundaries sit halfway between detents, widened by [hysteresis] (a fraction of a
 * detent) on each side, so jitter at a boundary can't fire a step and then take it back.
 *
 * Releasing never adds a step: a crossing is only committed once it has held for [settleNanos],
 * or once a later crossing in the same direction confirms it. A twitch as the finger lifts
 * lands inside the settle window and is dropped with the release.
 */
class KnobMapper(
    private val size: Float,
    private val hysteresis: Float,
    private val settleNanos: Long,
) {
    private var detent = 0     // where the knob is, per hysteresis
    private var committed = 0  // steps already sent
    private var changedAt = 0L

    fun reset() {
        detent = 0; committed = 0; changedAt = 0L
    }

    /** [angle] in the same unit as [size]; returns signed steps to send now. */
    fun update(tNanos: Long, angle: Float): Int {
        val p = angle / size
        var moved = false
        while (p > detent + 0.5f + hysteresis) { detent++; moved = true }
        while (p < detent - 0.5f - hysteresis) { detent--; moved = true }
        if (moved) changedAt = tNanos

        var target = committed
        // Every crossing except the newest is confirmed by the one after it.
        if (detent - committed >= 2) target = detent - 1
        if (committed - detent >= 2) target = detent + 1
        // The newest one is confirmed by holding still long enough.
        if (detent != committed && tNanos - changedAt >= settleNanos) target = detent

        val out = target - committed
        committed = target
        return out
    }
}
