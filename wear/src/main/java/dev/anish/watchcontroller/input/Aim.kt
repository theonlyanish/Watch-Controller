package dev.anish.watchcontroller.input

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Point at a computer to pick it. Each computer gets a saved compass heading; pointing the
 * forearm picks the one whose heading is closest, if it is within a tolerance.
 *
 * Headings come from the magnetometer-backed rotation vector. Indoors the field is bent by
 * steel and electronics, so the heading isn't true north, but it is repeatable from the same
 * spot, which is all matching needs.
 */
object Aim {
    /**
     * Compass heading of the forearm in degrees, 0 until 360 clockwise from north, from a 3x3
     * row-major rotation matrix mapping device to world coordinates (x east, y north, z up), as
     * SensorManager.getRotationMatrixFromVector gives. The forearm is the device x axis.
     * Returns null when the forearm tilts more than [maxTiltDeg] up or down, where the
     * horizontal direction is too short to trust.
     */
    fun forearmHeading(r: FloatArray, maxTiltDeg: Float): Float? {
        val east = r[0]; val north = r[3]; val up = r[6]
        val level = sqrt(east * east + north * north)
        val tiltDeg = Math.toDegrees(atan2(abs(up), level).toDouble())
        if (tiltDeg > maxTiltDeg) return null
        return normalize(Math.toDegrees(atan2(east, north).toDouble()).toFloat())
    }

    /** Smallest angle between two headings, 0 to 180. */
    fun diff(a: Float, b: Float): Float {
        val d = abs(a - b) % 360f
        return if (d > 180f) 360f - d else d
    }

    /** The target whose heading is closest to [heading], or null if none is within [toleranceDeg]. */
    fun <K> nearest(heading: Float, targets: Map<K, Float>, toleranceDeg: Float): K? {
        val best = targets.minByOrNull { diff(heading, it.value) } ?: return null
        return if (diff(heading, best.value) <= toleranceDeg) best.key else null
    }

    fun normalize(deg: Float): Float = ((deg % 360f) + 360f) % 360f
}

/**
 * Exponential smoothing for a heading. Averages unit vectors rather than angles, so passing
 * through north (359 to 1) doesn't swing the average the long way round.
 */
class HeadingSmoother(private val alpha: Float) {
    private var x = 0.0
    private var y = 0.0
    private var primed = false

    fun reset() { primed = false }

    fun update(deg: Float): Float {
        val rad = Math.toRadians(deg.toDouble())
        val sx = sin(rad); val cy = cos(rad)
        if (!primed) { x = sx; y = cy; primed = true }
        else { x += alpha * (sx - x); y += alpha * (cy - y) }
        return Aim.normalize(Math.toDegrees(atan2(x, y)).toFloat())
    }
}
