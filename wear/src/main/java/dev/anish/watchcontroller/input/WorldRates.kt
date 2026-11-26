package dev.anish.watchcontroller.input

import kotlin.math.sqrt

/**
 * Turns the gyro's device-frame rate into the two rates a pointer cares about, measured against
 * the room instead of the watch, so the wrist's roll doesn't matter:
 *
 *  - yaw: rotation about true vertical (gravity). Positive = counter-clockwise seen from above,
 *    i.e. the hand swinging left.
 *  - pitch: rotation about the level axis across the forearm (up x forearm). Positive = the
 *    hand tipping down.
 *
 * With the watch face up these reduce to the raw z and y rates, so the signs match the old
 * device-frame mapping.
 */
object WorldRates {
    /**
     * [w] gyro rad/s (device x, y, z); [up] gravity in device coords pointing up (any length).
     * Writes (yaw, pitch) into [out]. Falls back to raw (z, y) if the forearm points almost
     * straight up or down, where "across the forearm" is undefined.
     */
    fun project(w: FloatArray, up: FloatArray, out: FloatArray) {
        val un = norm(up)
        if (un < 1e-3f) { out[0] = w[2]; out[1] = w[1]; return }
        val ux = up[0] / un; val uy = up[1] / un; val uz = up[2] / un

        out[0] = w[0] * ux + w[1] * uy + w[2] * uz

        // p = up x forearm, forearm = device x = (1, 0, 0)  ->  (0, uz, -uy)
        val pn = sqrt(uz * uz + uy * uy)
        if (pn < 0.3f) { out[1] = w[1]; return }
        out[1] = (w[1] * uz - w[2] * uy) / pn
    }

    private fun norm(v: FloatArray) = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
}
