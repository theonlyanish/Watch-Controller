package dev.anish.watchcontroller.config

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The values a person tunes for their own wrist: set by the calibration wizard, editable live on
 * the Tuning screen, stored on the watch. Each gesture reads them when it starts (on engage, or
 * when its screen comes to the front), so a change applies to the next use with no redeploy.
 * Everything not listed here stays a constant in [Tunables].
 */
data class Tuned(
    val crownPxPerStep: Float = Tunables.CROWN_PX_PER_STEP,
    val knobDegPerStep: Float = Tunables.KNOB_DEG_PER_STEP,
    val flickThreshold: Float = Tunables.FLICK_THRESHOLD_RAD_S,
    val pointerDeadband: Float = Tunables.POINTER_DEADBAND,
    val pointerGainSlow: Float = Tunables.POINTER_GAIN_SLOW,
    val pointerGainFast: Float = Tunables.POINTER_GAIN_FAST,
    val dwellMs: Long = Tunables.DWELL_MS,
    /** True once the wizard has been completed or skipped, so it isn't offered again. */
    val calibrationOffered: Boolean = false,
)

object Settings {
    private const val PREFS = "tuned"
    private val _values = MutableStateFlow(Tuned())
    val values: StateFlow<Tuned> = _values

    /** Current values, for code off the main thread (sensor callbacks read this on engage). */
    val current: Tuned get() = _values.value

    fun load(ctx: Context) {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val d = Tuned()
        _values.value = Tuned(
            crownPxPerStep = p.getFloat("crownPxPerStep", d.crownPxPerStep),
            knobDegPerStep = p.getFloat("knobDegPerStep", d.knobDegPerStep),
            flickThreshold = p.getFloat("flickThreshold", d.flickThreshold),
            pointerDeadband = p.getFloat("pointerDeadband", d.pointerDeadband),
            pointerGainSlow = p.getFloat("pointerGainSlow", d.pointerGainSlow),
            pointerGainFast = p.getFloat("pointerGainFast", d.pointerGainFast),
            dwellMs = p.getLong("dwellMs", d.dwellMs),
            calibrationOffered = p.getBoolean("calibrationOffered", d.calibrationOffered),
        )
    }

    fun update(ctx: Context, change: (Tuned) -> Tuned) {
        val v = change(_values.value)
        _values.value = v
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putFloat("crownPxPerStep", v.crownPxPerStep)
            .putFloat("knobDegPerStep", v.knobDegPerStep)
            .putFloat("flickThreshold", v.flickThreshold)
            .putFloat("pointerDeadband", v.pointerDeadband)
            .putFloat("pointerGainSlow", v.pointerGainSlow)
            .putFloat("pointerGainFast", v.pointerGainFast)
            .putLong("dwellMs", v.dwellMs)
            .putBoolean("calibrationOffered", v.calibrationOffered)
            .apply()
    }

    /** Back to the built-in defaults, keeping the "wizard offered" flag. */
    fun reset(ctx: Context) = update(ctx) { Tuned(calibrationOffered = it.calibrationOffered) }
}
