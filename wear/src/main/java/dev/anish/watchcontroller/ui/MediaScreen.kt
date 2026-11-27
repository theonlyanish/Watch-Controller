package dev.anish.watchcontroller.ui

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButton
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import dev.anish.watchcontroller.R
import dev.anish.watchcontroller.config.Tunables
import dev.anish.watchcontroller.feedback.rememberHaptics
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import android.util.Log
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.runtime.collectAsState
import dev.anish.watchcontroller.config.Settings
import dev.anish.watchcontroller.input.Clutch
import dev.anish.watchcontroller.input.FlickDetector
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import dev.anish.watchcontroller.input.SensorSource
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.wear.compose.material3.onehandedgesture.OneHandedGestureAction
import androidx.wear.compose.material3.onehandedgesture.OneHandedGestureClickIndicator
import androidx.wear.compose.material3.onehandedgesture.OneHandedGestureClickIndicatorState
import androidx.wear.compose.material3.onehandedgesture.OneHandedGesturePriority
import androidx.wear.compose.material3.onehandedgesture.oneHandedGesture
import androidx.wear.compose.material3.onehandedgesture.rememberOneHandedGestureConfiguration
import kotlinx.coroutines.launch
import dev.anish.watchcontroller.hid.Consumer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.collectAsState
import dev.anish.watchcontroller.hid.HidLink
import dev.anish.watchcontroller.hid.Host
import dev.anish.watchcontroller.hid.HostStore
import dev.anish.watchcontroller.input.HeadingSource
import dev.anish.watchcontroller.hid.LinkState
import dev.anish.watchcontroller.input.DetentAccumulator
import dev.anish.watchcontroller.output.Output
import kotlin.math.abs

@Composable
fun MediaScreen(state: LinkState, sensors: SensorSource, onHosts: () -> Unit, onPointer: () -> Unit) {
    val haptics = rememberHaptics()
    val ctx = LocalContext.current
    val resumed = rememberResumed()

    // Computer when connected, otherwise the watch's own media (phone / earbuds). See Output.
    fun send(usage: Int) {
        if (Output.tap(ctx, usage)) haptics.click() else haptics.fail()
    }

    // Crown = volume. Each detent that is accepted sends one step and one tick; detents dropped
    // by the queue cap give no tick, so tick count always equals steps sent.
    val tuned by Settings.values.collectAsState()
    val detents = remember(tuned.crownPxPerStep) { DetentAccumulator(tuned.crownPxPerStep) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val crown = Modifier
        .onRotaryScrollEvent { e ->
            val steps = detents.add(e.verticalScrollPixels)
            repeat(abs(steps)) {
                if (Output.volumeStep(ctx, up = steps > 0)) haptics.tick()
            }
            true
        }
        .focusRequester(focus)
        .focusable()

    // Volume knob: hold anywhere off the buttons and roll the wrist. Steps arrive on the sensor
    // thread; Output and Haptics are both safe to call from there.
    var knobHeld by remember { mutableStateOf(false) }
    val clutch = remember {
        Clutch(sensors) { steps ->
            repeat(abs(steps)) { if (Output.volumeStep(ctx, up = steps > 0)) haptics.tick() }
        }
    }
    DisposableEffect(Unit) {
        onDispose { clutch.release() }
    }
    val knob = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            // Final pass: the buttons have had their turn, so a press on one is already consumed.
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
            if (down.isConsumed || !clutch.engage()) return@awaitEachGesture
            suspend fun AwaitPointerEventScope.awaitAllUp() {
                do {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                } while (event.changes.any { it.pressed })
            }
            try {
                // The gyro starts at once so no roll is lost, but the clutch only counts as
                // engaged (click, status) once the finger has stayed down. A brief touch, or the
                // bounce as a finger lifts, ends silently.
                val lifted = withTimeoutOrNull(Tunables.CLUTCH_CONFIRM_MS) { awaitAllUp(); true }
                if (lifted == null) {
                    knobHeld = true
                    haptics.click()
                    awaitAllUp()
                }
            } finally {
                clutch.release()
                knobHeld = false
            }
        }
    }

    // Wrist flick right/left = next/previous. Listens only while this screen is resumed (screen
    // on, app in front) and stands down while the knob is held, since a knob roll isn't a flick.
    val scope = rememberCoroutineScope()
    var flickLabel by remember { mutableStateOf<String?>(null) }
    var flickLabelJob by remember { mutableStateOf<Job?>(null) }
    val flick = remember(tuned.flickThreshold) {
        FlickDetector(
            thresholdRad = tuned.flickThreshold,
            rearmRad = Tunables.FLICK_REARM_RAD_S,
            minSweepRad = Math.toRadians(Tunables.FLICK_MIN_SWEEP_DEG.toDouble()).toFloat(),
            dominance = Tunables.FLICK_DOMINANCE,
            windowNanos = Tunables.FLICK_WINDOW_MS * 1_000_000,
            cooldownNanos = Tunables.FLICK_COOLDOWN_MS * 1_000_000,
            lockNanos = Tunables.FLICK_LOCK_MS * 1_000_000,
            sign = Tunables.FLICK_SIGN,
            onEpisode = { peak, sweep, ratio, fired ->
                if (abs(peak) >= 3f) Log.d(
                    "Flick",
                    "motion peak=${"%.1f".format(peak)} rad/s sweep=${Math.toDegrees(sweep.toDouble()).toInt()} deg " +
                        "yaw/other=${"%.1f".format(ratio)} fired=$fired",
                )
            },
        )
    }
    LifecycleResumeEffect(flick) {
        val listener = SensorSource.GyroListener { t, x, y, z ->
            if (clutch.isEngaged) {
                flick.reset()
                return@GyroListener
            }
            val axes = floatArrayOf(x, y, z)
            val others = axes.filterIndexed { i, _ -> i != Tunables.FLICK_AXIS }
            val dir = flick.update(t, others[0], others[1], axes[Tunables.FLICK_AXIS])
            if (dir != 0) scope.launch {
                send(if (dir > 0) Consumer.NEXT else Consumer.PREVIOUS)
                flickLabel = if (dir > 0) "Next ›" else "‹ Previous"
                flickLabelJob?.cancel()
                flickLabelJob = launch { delay(900); flickLabel = null }
            }
        }
        sensors.add(listener)
        onPauseOrDispose {
            sensors.remove(listener)
            sensors.post { flick.reset() }
        }
    }

    // Point to switch: while this screen is in front, and only if some computer has a saved
    // direction, the compass runs and the status line offers the computer the arm is aimed at.
    val compass = remember { HeadingSource(ctx) }
    var hosts by remember { mutableStateOf(emptyList<Host>()) }
    var headings by remember { mutableStateOf(emptyMap<String, Float>()) }
    LifecycleResumeEffect(compass) {
        hosts = HostStore.paired(ctx)
        headings = HostStore.headings(ctx) // may have changed on the Computers screen
        if (headings.isNotEmpty()) compass.start()
        onPauseOrDispose { compass.stop() }
    }
    val reading by compass.reading.collectAsState()
    val linkedAddress = when (state) {
        is LinkState.Connected -> state.host.address
        is LinkState.Connecting -> state.host.address
        else -> null
    }
    val switchTo = aimedHost(reading.degrees, headings, hosts)?.takeIf { it.address != linkedAddress }
    // A light tick each time a different computer comes into aim, so the offer is noticed
    // without looking at the watch.
    LaunchedEffect(switchTo?.address) { if (switchTo != null) haptics.tick() }

    // One-handed gestures (Wear OS 7+; the library no-ops on older watches, leaving the buttons).
    // Double pinch = the play/pause button. Wrist turn is claimed with a no-op so a flick (the
    // next/previous gesture) never backs out of the app.
    val pinchConfig = rememberOneHandedGestureConfiguration(
        action = OneHandedGestureAction.Primary,
        gestureId = "media_play_pause",
        priority = OneHandedGesturePriority.Clickable,
    )
    val wristTurnConfig = rememberOneHandedGestureConfiguration(
        action = OneHandedGestureAction.Dismiss,
        gestureId = "media_hold_screen",
    )
    val pinchHint = remember { OneHandedGestureClickIndicatorState() }
    val playInteraction = remember { MutableInteractionSource() }

    ScreenScaffold {
        Box(
            Modifier
                .fillMaxSize()
                .then(crown)
                .then(knob)
                .thenIf(resumed) {
                    oneHandedGesture(
                        gestureConfiguration = wristTurnConfig,
                        onGestureLabel = null,
                        onGesture = {},
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Says where the buttons go: the computer's name, or the watch's own media.
                // Link problems are shown on the Computers screen. While the arm is aimed at
                // another computer, it offers that one instead: tap to switch.
                val offer = switchTo.takeIf { !knobHeld && flickLabel == null }
                Text(
                    when {
                        knobHeld -> "Roll to change volume"
                        flickLabel != null -> flickLabel!!
                        offer != null -> "Tap: → ${offer.name}"
                        state is LinkState.Connected -> state.host.name
                        else -> "Watch media"
                    },
                    modifier = Modifier
                        .padding(horizontal = 36.dp)
                        .thenIf(offer != null) {
                            // Drawn as a chip so it reads as something to tap.
                            clip(RoundedCornerShape(50))
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .clickable(onClickLabel = "Switch computer") {
                                    offer?.let {
                                        haptics.click()
                                        HidLink.connect(it.address)
                                    }
                                }
                                .padding(horizontal = 10.dp)
                        }
                        .padding(vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (offer != null) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalIconButton(onClick = { send(Consumer.VOLUME_DOWN) }) {
                        Icon(painterResource(R.drawable.ic_volume_down), "Volume down")
                    }
                    FilledIconButton(
                        onClick = { send(Consumer.PLAY_PAUSE) },
                        interactionSource = playInteraction,
                        modifier = Modifier
                            .size(72.dp)
                            .thenIf(resumed) {
                                oneHandedGesture(
                                    gestureConfiguration = pinchConfig,
                                    onGestureLabel = "play or pause",
                                    interactionSource = playInteraction,
                                    onGestureAvailable = { scope.launch { pinchHint.showIndicator() } },
                                    onGesture = { send(Consumer.PLAY_PAUSE) },
                                )
                            },
                    ) {
                        OneHandedGestureClickIndicator(
                            gestureConfiguration = pinchConfig,
                            state = pinchHint,
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_play_pause), "Play or pause",
                                Modifier.size(36.dp),
                            )
                        }
                    }
                    FilledTonalIconButton(onClick = { send(Consumer.VOLUME_UP) }) {
                        Icon(painterResource(R.drawable.ic_volume_up), "Volume up")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(onClick = onHosts) {
                        Icon(painterResource(R.drawable.ic_bluetooth), "Computers")
                    }
                    IconButton(onClick = onPointer) {
                        Icon(painterResource(R.drawable.ic_mouse), "Pointer mode")
                    }
                }
            }
        }
    }
}

internal fun statusText(state: LinkState) = when (state) {
    is LinkState.Connected -> state.host.name
    is LinkState.Connecting -> "Connecting…"
    LinkState.Ready -> "Not connected"
    LinkState.BluetoothOff -> "Bluetooth off"
    LinkState.NoPermission -> "Needs Bluetooth permission"
    is LinkState.Failed -> state.reason
    LinkState.Starting, LinkState.Off -> "Starting…"
}
