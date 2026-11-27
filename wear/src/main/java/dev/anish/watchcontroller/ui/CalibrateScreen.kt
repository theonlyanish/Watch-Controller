package dev.anish.watchcontroller.ui

import android.util.Log
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.onehandedgesture.OneHandedGestureAction
import androidx.wear.compose.material3.onehandedgesture.oneHandedGesture
import androidx.wear.compose.material3.onehandedgesture.rememberOneHandedGestureConfiguration
import dev.anish.watchcontroller.config.Settings
import dev.anish.watchcontroller.config.Tunables
import dev.anish.watchcontroller.feedback.rememberHaptics
import dev.anish.watchcontroller.input.Calibration
import dev.anish.watchcontroller.input.FlickDetector
import dev.anish.watchcontroller.input.OneEuro
import dev.anish.watchcontroller.input.SensorSource
import dev.anish.watchcontroller.input.WorldRates
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Collections
import kotlin.math.hypot

private enum class Step { INTRO, REST, KNOB, FLICK, DONE }

private const val REST_SETTLE_S = 1.0 // the tap on Start jolts the wrist
private const val REST_RECORD_S = 3.0
private const val FLICKS_NEEDED = 5
private const val KNOB_MIN_HOLD_MS = 300L

/**
 * Three short steps that tune the gestures to the wearer, about 30 seconds in all:
 *   rest   hold still while pointing     -> pointer deadband (tremor level)
 *   knob   hold the screen, roll fully   -> knob degrees per step (comfortable range)
 *   flick  five outward flicks           -> flick threshold (how hard this person flicks)
 * Every step can be skipped, keeping the current value. Nothing is saved until "Save".
 */
@Composable
fun CalibrateScreen(sensors: SensorSource, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val current by Settings.values.collectAsState()
    var step by remember { mutableStateOf(Step.INTRO) }
    var deadband by remember { mutableStateOf<Float?>(null) }
    var knob by remember { mutableStateOf<Float?>(null) }
    var flick by remember { mutableStateOf<Float?>(null) }
    var hint by remember { mutableStateOf<String?>(null) }
    var flicksSeen by remember { mutableIntStateOf(0) }
    var countdown by remember { mutableIntStateOf(0) }

    fun advance(to: Step) {
        hint = null
        step = to
        haptics.click()
    }

    // ---- rest: record room-frame rotation speed while holding still -------------------------
    if (step == Step.REST) {
        LaunchedEffect(Unit) {
            for (s in 3 downTo 1) { countdown = s; delay(1000) }
        }
        DisposableEffect(Unit) {
            val speeds = Collections.synchronizedList(ArrayList<Float>())
            val w = FloatArray(3)
            val yp = FloatArray(2)
            val yawFilter = OneEuro(Tunables.POINTER_MIN_CUTOFF_HZ, Tunables.POINTER_BETA)
            val pitchFilter = OneEuro(Tunables.POINTER_MIN_CUTOFF_HZ, Tunables.POINTER_BETA)
            var start = 0L
            var finished = false
            val listener = SensorSource.GyroListener { t, x, y, z ->
                if (finished) return@GyroListener
                if (start == 0L) start = t
                val elapsed = (t - start) / 1e9
                w[0] = x; w[1] = y; w[2] = z
                val up = sensors.gravity
                if (up != null) WorldRates.project(w, up, yp) else { yp[0] = z; yp[1] = y }
                // Same smoothing the pointer applies before its deadband, so like is compared
                // with like (raw tremor reads several times higher and pinned the result at max).
                val yaw = yawFilter.filter(t, yp[0].toDouble()).toFloat()
                val pitch = pitchFilter.filter(t, yp[1].toDouble()).toFloat()
                // Filters run from the start so they're settled; only record after the settle.
                if (elapsed >= REST_SETTLE_S) speeds += hypot(yaw, pitch)
                if (elapsed >= REST_SETTLE_S + REST_RECORD_S) {
                    finished = true
                    val arr = speeds.toFloatArray()
                    val d = Calibration.deadband(arr)
                    Log.i(
                        TAG,
                        "rest: ${arr.size} samples, p50=%.3f p90=%.3f p95=%.3f rad/s -> deadband $d".format(
                            Calibration.percentile(arr, 0.5f), Calibration.percentile(arr, 0.9f),
                            Calibration.percentile(arr, 0.95f),
                        ),
                    )
                    scope.launch { deadband = d; advance(Step.KNOB) }
                }
            }
            sensors.add(listener)
            onDispose { sensors.remove(listener) }
        }
    }

    // ---- knob: integrate roll while the screen is held, keep the extremes -------------------
    val knobTouch = Modifier.pointerInput(step) {
        if (step != Step.KNOB) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
            if (down.isConsumed) return@awaitEachGesture
            var roll = 0.0; var min = 0.0; var max = 0.0; var lastT = 0L
            val listener = SensorSource.GyroListener { t, x, y, z ->
                if (lastT != 0L) {
                    roll += Math.toDegrees(listOf(x, y, z)[Tunables.KNOB_AXIS] * (t - lastT) / 1e9) * Tunables.KNOB_SIGN
                    min = minOf(min, roll); max = maxOf(max, roll)
                }
                lastT = t
            }
            sensors.add(listener)
            haptics.tick()
            val downAt = down.uptimeMillis
            var upAt = downAt
            try {
                do {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                    upAt = event.changes.maxOf { it.uptimeMillis }
                } while (event.changes.any { it.pressed })
            } finally {
                sensors.remove(listener)
                // A lift bounce (or the touch that ended the step) is not a knob attempt.
                val real = upAt - downAt >= KNOB_MIN_HOLD_MS
                sensors.post {
                    val range = (max - min).toFloat()
                    val k = Calibration.knobDegPerStep(range)
                    if (real) Log.i(TAG, "knob: roll range ${range.toInt()} deg -> $k deg/step")
                    scope.launch {
                        if (!real || step != Step.KNOB) return@launch
                        if (k != null) { knob = k; advance(Step.FLICK) }
                        else { hint = "Roll further each way"; haptics.fail() }
                    }
                }
            }
        }
    }

    // ---- flick: collect outward peak yaw rates; the detector never fires (huge threshold) ----
    if (step == Step.FLICK) {
        DisposableEffect(Unit) {
            val peaks = Collections.synchronizedList(ArrayList<Float>())
            val recorder = FlickDetector(
                thresholdRad = Float.MAX_VALUE, rearmRad = Tunables.FLICK_REARM_RAD_S,
                minSweepRad = 0f, dominance = 0f, windowNanos = Tunables.FLICK_WINDOW_MS * 1_000_000,
                cooldownNanos = 0, lockNanos = 0, sign = Tunables.FLICK_SIGN,
                onEpisode = { peak, _, _, _ ->
                    if (peak >= 3f && peaks.size < FLICKS_NEEDED) {
                        peaks += peak
                        val n = peaks.size
                        scope.launch {
                            flicksSeen = n
                            haptics.tick()
                            if (n >= FLICKS_NEEDED) {
                                flick = Calibration.flickThreshold(peaks.toList())
                                Log.i(TAG, "flick: peaks $peaks -> threshold $flick")
                                advance(Step.DONE)
                            }
                        }
                    }
                },
            )
            val listener = SensorSource.GyroListener { t, x, y, z ->
                val axes = floatArrayOf(x, y, z)
                val others = axes.filterIndexed { i, _ -> i != Tunables.FLICK_AXIS }
                recorder.update(t, others[0], others[1], axes[Tunables.FLICK_AXIS])
            }
            sensors.add(listener)
            onDispose { sensors.remove(listener) }
        }
    }

    // Practice flicks and big rolls can look like a wrist turn; don't let it back out.
    val resumed = rememberResumed()
    val wristTurn = rememberOneHandedGestureConfiguration(
        action = OneHandedGestureAction.Dismiss,
        gestureId = "calibrate_hold_screen",
    )

    ScreenScaffold {
        Box(
            Modifier
                .fillMaxSize()
                .then(knobTouch)
                .thenIf(resumed) { oneHandedGesture(wristTurn, onGestureLabel = null, onGesture = {}) },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier.padding(horizontal = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val (title, body) = when (step) {
                    Step.INTRO -> "Calibrate" to "Three quick steps tune the gestures to your wrist. Wear the watch."
                    Step.REST -> "1 · Hold still" to "Point at the screen and keep your hand still… $countdown"
                    Step.KNOB -> "2 · Knob range" to (hint ?: "Hold the screen and roll your wrist as far as is comfortable each way, then let go.")
                    Step.FLICK -> "3 · Flicks" to "Flick your forearm outward $FLICKS_NEEDED times. $flicksSeen of $FLICKS_NEEDED"
                    Step.DONE -> "Done" to summary(current.pointerDeadband, deadband, current.knobDegPerStep, knob, current.flickThreshold, flick)
                }
                Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                Text(body, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)

                when (step) {
                    Step.INTRO -> {
                        Button(onClick = { advance(Step.REST) }, label = { Text("Start") })
                        CompactButton(
                            onClick = {
                                Settings.update(ctx) { it.copy(calibrationOffered = true) }
                                onDone()
                            },
                            label = { Text("Not now") },
                        )
                    }
                    Step.REST -> {}
                    Step.KNOB -> CompactButton(onClick = { advance(Step.FLICK) }, label = { Text("Skip") })
                    Step.FLICK -> CompactButton(onClick = { advance(Step.DONE) }, label = { Text("Skip") })
                    Step.DONE -> Button(
                        onClick = {
                            Settings.update(ctx) {
                                it.copy(
                                    pointerDeadband = deadband ?: it.pointerDeadband,
                                    knobDegPerStep = knob ?: it.knobDegPerStep,
                                    flickThreshold = flick ?: it.flickThreshold,
                                    calibrationOffered = true,
                                )
                            }
                            haptics.click()
                            onDone()
                        },
                        label = { Text("Save") },
                    )
                }
            }
        }
    }
}

private fun summary(oldDead: Float, dead: Float?, oldKnob: Float, knob: Float?, oldFlick: Float, flick: Float?): String {
    fun line(name: String, old: Float, new: Float?, fmt: String) =
        if (new == null) "$name: kept ${fmt.format(old)}" else "$name: ${fmt.format(old)} → ${fmt.format(new)}"
    return listOf(
        line("Still zone", oldDead, dead, "%.2f"),
        line("Knob °/step", oldKnob, knob, "%.0f"),
        line("Flick", oldFlick, flick, "%.1f"),
    ).joinToString("\n")
}

private const val TAG = "Calibrate"
