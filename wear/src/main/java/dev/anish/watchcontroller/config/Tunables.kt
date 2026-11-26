package dev.anish.watchcontroller.config

/**
 * Every threshold and gain in one place. Plain constants, tuned by hand on
 * a Pixel Watch 4.
 */
object Tunables {
    /** How long a consumer key is held down before release. */
    const val KEY_HOLD_MS = 20L

    /** Quiet gap after each release, so the host sees separate presses. */
    const val KEY_GAP_MS = 25L

    /**
     * Volume steps allowed to wait in the send queue. Beyond this, extra detents are dropped
     * (and give no haptic tick), so a fast spin cannot keep changing volume after the crown stops.
     */
    const val MAX_QUEUED_VOLUME_STEPS = 3

    /**
     * Crown travel per volume step, in rotary scroll pixels. A first guess: tune on the watch
     * until one comfortable notch of travel equals one step.
     */
    const val CROWN_PX_PER_STEP = 60f
}
