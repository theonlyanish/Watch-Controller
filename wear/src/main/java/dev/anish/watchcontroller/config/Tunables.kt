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

    // ---- clutched volume knob (hold screen + roll wrist) ------------------------------------

    /** A touch counts as a clutch hold (click, status) only after staying down this long. */
    const val CLUTCH_CONFIRM_MS = 120L

    /** Wrist roll per volume step, degrees. */
    const val KNOB_DEG_PER_STEP = 15f

    /** Extra margin past each half-detent boundary, as a fraction of a detent. */
    const val KNOB_HYSTERESIS = 0.15f

    /** A crossing must hold this long (or be followed by another) before it is sent. */
    const val KNOB_SETTLE_MS = 60L

    /**
     * Gyro axis that measures wrist roll (0 = x, 1 = y, 2 = z) and the sign that makes a
     * clockwise roll positive. X runs along the forearm; confirmed on Pixel Watch 4 worn on the
     * wrist (a clockwise roll logged +117 deg on x, under 25 deg on y and z).
     */
    const val KNOB_AXIS = 0
    const val KNOB_SIGN = 1f

    /** One Euro on the roll angle (degrees). */
    const val KNOB_MIN_CUTOFF_HZ = 1.0
    const val KNOB_BETA = 0.02

    // ---- wrist flick (previous / next) -----------------------------------------------------

    /**
     * Gyro axis for a left/right flick: z, out of the watch face (yaw). A different motion from
     * the system wrist turn, which is roll about x. Sign makes a flick to the right positive:
     * on the wrist, right flicks started with positive z (first test sent "previous" with -1).
     */
    const val FLICK_AXIS = 2
    const val FLICK_SIGN = 1f

    /**
     * Yaw rate that counts as a flick, rad/s (4.5 rad/s is about 260 deg/s). First wrist test:
     * deliberate flicks peaked 4.3-10, ordinary arm movement 3.1-4.3.
     */
    const val FLICK_THRESHOLD_RAD_S = 4.5f

    /** Rate the wrist must drop below before the next flick can fire. */
    const val FLICK_REARM_RAD_S = 1.5f

    /** Yaw swept in the last [FLICK_WINDOW_MS] in the flick's direction, degrees. */
    const val FLICK_MIN_SWEEP_DEG = 20f
    const val FLICK_WINDOW_MS = 200L

    /** Yaw must beat the larger of roll and pitch by this factor. */
    const val FLICK_DOMINANCE = 1.3f

    /** Nothing fires for this long after a flick. */
    const val FLICK_COOLDOWN_MS = 500L

    /** The opposite direction stays locked this long, so the return stroke can't counter-fire. */
    const val FLICK_LOCK_MS = 900L

    // ---- air pointer ----------------------------------------------------------------------

    /**
     * Mouse counts per radian of wrist rotation, rising with speed. The first version used a fixed
     * 2400 (1500 felt slow). Slow moves get less than that for precision, fast moves more.
     */
    const val POINTER_GAIN_SLOW = 1600f
    const val POINTER_GAIN_FAST = 4000f

    /** Wrist speeds (rad/s) where acceleration starts and where it reaches the fast gain. */
    const val POINTER_ACCEL_START = 0.3f
    const val POINTER_ACCEL_FULL = 2.0f

    /** Speeds under this (rad/s, about 3.4 deg/s) are treated as a resting hand. */
    const val POINTER_DEADBAND = 0.06f

    /** One Euro on the yaw and pitch rates: kills tremor when slow, stays out of the way when fast. */
    const val POINTER_MIN_CUTOFF_HZ = 2.0
    const val POINTER_BETA = 0.05

    /** After a tap, a second touch within this long becomes a drag (held) or a double-click (tapped). */
    const val POINTER_DOUBLE_TAP_MS = 250L

    // ---- one-handed click experiment ---------------------------------------------------------

    /** On a double-pinch click, undo the cursor motion of this long before the gesture arrived. */
    const val PINCH_REWIND_MS = 300L

    /** And hold the cursor still this long so the click lands where the rewind put it. */
    const val PINCH_FREEZE_MS = 150L

    /** Dwell click: cursor still for this long after moving... */
    const val DWELL_MS = 800L

    /** ...at least this many counts since the last dwell click. */
    const val DWELL_MIN_MOVE = 40

    /** Crown travel per scroll-wheel notch in pointer mode, rotary pixels. */
    const val CROWN_PX_PER_SCROLL = 30f

    /**
     * Signs for cursor x and y, applied to room-frame yaw and pitch (see WorldRates): yaw is
     * positive when the hand swings left and pitch when it tips down, so x = -yaw, y = +pitch.
     * Confirmed on the wrist: swinging right moved the cursor right, tipping down moved it down.
     */
    const val POINTER_X_SIGN = -1f
    const val POINTER_Y_SIGN = 1f

    /** A touch shorter than this is a click; longer, and the cursor follows the wrist. */
    const val POINTER_TAP_MS = 180L

    // ---- auto-off ----------------------------------------------------------------------------

    /**
     * Stop the link this long after the app leaves the screen. Long enough to survive a glance
     * at a notification or a screen timeout, short enough that nothing lingers on the watch.
     */
    const val APP_CLOSED_GRACE_MS = 30_000L

    /** Stop the link once the watch has been off the wrist this long (strap adjustments pass). */
    const val OFF_WRIST_GRACE_MS = 15_000L

    /** Gyro sample period while the clutch is held, microseconds (100 Hz). */
    const val GYRO_PERIOD_US = 10_000

    // ---- point to switch ----------------------------------------------------------------------

    /** Pointing within this many degrees of a computer's saved heading picks it. */
    const val AIM_TOLERANCE_DEG = 25f

    /** No heading while the forearm tips further than this up or down from level. */
    const val AIM_MAX_TILT_DEG = 45f

    /** Heading smoothing per sample at UI rate (about 15 Hz); higher follows faster. */
    const val AIM_SMOOTHING = 0.3f

    // ---- cursor flow between computers --------------------------------------------------------

    /** The arm must be this far past the current screen's edge to hop (compass noise is ~5). */
    const val FLOW_EXIT_MARGIN_DEG = 8f

    /** ...and within this much of the next screen's span. */
    const val FLOW_ENTRY_SLACK_DEG = 5f

    /** No second hop for this long, so a hop can't bounce straight back. */
    const val FLOW_COOLDOWN_MS = 1500L

    /** A screen narrower than this as seen from the user was probably two taps at one edge. */
    const val FLOW_MIN_SCREEN_DEG = 4f

    /** Full-speed reports sent after a hop to pin the cursor to the edge it came in from. */
    const val FLOW_PIN_REPORTS = 30
}
