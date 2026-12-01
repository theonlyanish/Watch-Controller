package dev.anish.watchcontroller.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButton
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.onehandedgesture.OneHandedGestureAction
import androidx.wear.compose.material3.onehandedgesture.oneHandedGesture
import androidx.wear.compose.material3.onehandedgesture.rememberOneHandedGestureConfiguration
import dev.anish.watchcontroller.R
import dev.anish.watchcontroller.config.Tunables
import dev.anish.watchcontroller.feedback.rememberHaptics
import dev.anish.watchcontroller.hid.HidLink
import dev.anish.watchcontroller.hid.LinkState
import androidx.compose.foundation.focusable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.onehandedgesture.OneHandedGesturePriority
import dev.anish.watchcontroller.input.AirPointer
import dev.anish.watchcontroller.input.DetentAccumulator
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import dev.anish.watchcontroller.input.SensorSource
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalContext
import dev.anish.watchcontroller.hid.HostStore
import dev.anish.watchcontroller.input.CursorFlow
import dev.anish.watchcontroller.input.Edge
import dev.anish.watchcontroller.input.HeadingSource
import dev.anish.watchcontroller.input.ScreenSpan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class Mode { IDLE, POINTING, DRAGGING }

/** Experiment: how to click with no free hand. */
private enum class OneHand(val label: String) { OFF("off"), PINCH("pinch"), DWELL("dwell") }

/**
 * Pointer mode. The whole screen is the touch surface:
 *   tap                 left click
 *   tap, tap            double-click
 *   hold + move         cursor follows the wrist (clutched, relative)
 *   tap, hold + move    drag
 *   crown               scroll wheel
 * Pointing needs a computer; there is no watch-media equivalent.
 */
@Composable
fun PointerScreen(state: LinkState, sensors: SensorSource, onMedia: () -> Unit) {
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(Mode.IDLE) }
    val pointer = remember { AirPointer(sensors) { buttons, dx, dy -> HidLink.mouse(buttons, dx, dy) } }
    DisposableEffect(Unit) { onDispose { pointer.release() } }

    // A tap's click waits briefly in case a second touch follows (touchpad style):
    //   tap                 click (after POINTER_DOUBLE_TAP_MS)
    //   tap, tap            double-click
    //   tap, hold + move    drag with the left button down
    //   hold + move         move the cursor
    val pendingClick = remember { arrayOfNulls<Job>(1) }

    // Experiment: one-handed. The cursor follows the wrist whenever the screen is on
    // (no hold needed), and clicks come from a double pinch or from holding the cursor still.
    var oneHand by remember { mutableStateOf(OneHand.OFF) }
    val connected = state is LinkState.Connected
    val resumed = rememberResumed()
    // Hands-free pointing has no touches to keep the screen awake, and the link now stops once
    // the app leaves the screen, so hold the screen on while a one-hand mode is active.
    val view = LocalView.current
    DisposableEffect(oneHand) {
        view.keepScreenOn = oneHand != OneHand.OFF
        onDispose { view.keepScreenOn = false }
    }
    LifecycleResumeEffect(oneHand, connected) {
        if (oneHand != OneHand.OFF && connected) {
            pointer.onDwellClick =
                if (oneHand == OneHand.DWELL) ({ if (HidLink.click()) haptics.click() }) else null
            pointer.engage()
            pointer.startMoving()
        }
        onPauseOrDispose {
            pointer.onDwellClick = null
            pointer.release()
        }
    }
    // Cursor flow: swinging the arm past the edge of this computer's screen toward another
    // computer's moves the pointer there. The compass runs only with two or more screens saved.
    val ctx = LocalContext.current
    val compass = remember { HeadingSource(ctx) }
    var spans by remember { mutableStateOf(emptyMap<String, ScreenSpan>()) }
    var hostNames by remember { mutableStateOf(emptyMap<String, String>()) }
    LifecycleResumeEffect(compass) {
        spans = HostStore.spans(ctx)
        hostNames = HostStore.paired(ctx).associate { it.address to it.name }
        if (spans.size >= 2) compass.start()
        onPauseOrDispose { compass.stop() }
    }
    val reading by compass.reading.collectAsState()
    val flow = remember {
        CursorFlow(Tunables.FLOW_EXIT_MARGIN_DEG, Tunables.FLOW_ENTRY_SLACK_DEG, Tunables.FLOW_COOLDOWN_MS)
    }
    var hop by remember { mutableStateOf<CursorFlow.Hop?>(null) }
    // When the current hop started (elapsedRealtime ms), for the "Flow" timing log.
    val hopStartedMs = remember { longArrayOf(0L) }
    LaunchedEffect(reading) {
        val heading = reading.degrees ?: return@LaunchedEffect
        val here = (state as? LinkState.Connected)?.host?.address ?: return@LaunchedEffect
        // Only while the cursor is following the arm, and never mid-drag (the button can't follow).
        val following = mode == Mode.POINTING || oneHand != OneHand.OFF
        if (!following || hop != null) return@LaunchedEffect
        val next = flow.check(heading, SystemClock.elapsedRealtime(), here, spans) ?: return@LaunchedEffect
        hop = next
        hopStartedMs[0] = SystemClock.elapsedRealtime()
        Log.i(
            "Flow",
            "hop start ${hostNames[here]} -> ${hostNames[next.target]} heading=%.0f enter=%s spans=%s".format(
                heading, next.enterFrom,
                spans.entries.joinToString { (a, s) -> "${hostNames[a]}[%.0f..%.0f]".format(s.left, s.right) },
            ),
        )
        haptics.click()
        HidLink.connect(next.target)
    }
    // Once the new computer is connected, pin the cursor to the edge it came in from.
    LaunchedEffect(state, hop) {
        val h = hop ?: return@LaunchedEffect
        if (state is LinkState.Connected && state.host.address == h.target) {
            val connectedMs = SystemClock.elapsedRealtime() - hopStartedMs[0]
            delay(150) // let the host settle on the new link
            val dx = if (h.enterFrom == Edge.LEFT) -127 else 127
            withContext(Dispatchers.IO) {
                repeat(Tunables.FLOW_PIN_REPORTS) { HidLink.mouse(0, dx, 0); delay(8) }
            }
            val pinnedMs = SystemClock.elapsedRealtime() - hopStartedMs[0]
            // Measurement log: `adb logcat -s Flow`. One line per hop, parsed by tools/hop-stats.ps1.
            Log.i(
                "Flow",
                "hop ok connected_ms=$connectedMs pinned_ms=$pinnedMs from=${h.enterFrom} to=${hostNames[h.target]}",
            )
            haptics.tick()
            flow.finished(SystemClock.elapsedRealtime())
            hop = null
        }
    }
    LaunchedEffect(hop) {
        if (hop != null) {
            delay(6_000) // the switch failed; stop waiting
            Log.i("Flow", "hop failed after_ms=${SystemClock.elapsedRealtime() - hopStartedMs[0]}")
            flow.finished(SystemClock.elapsedRealtime())
            hop = null
        }
    }

    val pinchConfig = rememberOneHandedGestureConfiguration(
        action = OneHandedGestureAction.Primary,
        gestureId = "pointer_click",
        priority = OneHandedGesturePriority.Clickable,
    )

    val touch = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
            if (down.isConsumed) return@awaitEachGesture
            if (!HidLink.isConnected) {
                haptics.fail()
                return@awaitEachGesture
            }
            suspend fun AwaitPointerEventScope.awaitAllUp() {
                do {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                } while (event.changes.any { it.pressed })
            }
            if (oneHand != OneHand.OFF) {
                // Already pointing hands-free: a tap is just a click, a hold does nothing extra.
                val lifted = withTimeoutOrNull(Tunables.POINTER_TAP_MS) { awaitAllUp(); true }
                if (lifted == true) { if (HidLink.click()) haptics.click() else haptics.fail() }
                else awaitAllUp()
                return@awaitEachGesture
            }
            val secondTouch = pendingClick[0]?.isActive == true
            pendingClick[0]?.cancel()
            pendingClick[0] = null

            pointer.engage()
            try {
                val lifted = withTimeoutOrNull(Tunables.POINTER_TAP_MS) { awaitAllUp(); true }
                if (lifted == true) {
                    if (secondTouch) {
                        if (HidLink.click(times = 2)) haptics.click() else haptics.fail()
                    } else {
                        pendingClick[0] = scope.launch {
                            delay(Tunables.POINTER_DOUBLE_TAP_MS)
                            if (HidLink.click()) haptics.click() else haptics.fail()
                        }
                    }
                } else {
                    if (secondTouch) {
                        pointer.startMoving(withButtons = HidLink.BUTTON_LEFT)
                        mode = Mode.DRAGGING
                        haptics.click()
                    } else {
                        pointer.startMoving()
                        mode = Mode.POINTING
                        haptics.tick()
                    }
                    awaitAllUp()
                }
            } finally {
                pointer.release()
                mode = Mode.IDLE
            }
        }
    }

    // Crown = scroll wheel. Clockwise (positive pixels) scrolls down, like a mouse wheel
    // turned toward you; HID wheel is positive for up.
    val notches = remember { DetentAccumulator(Tunables.CROWN_PX_PER_SCROLL) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val crown = Modifier
        .onRotaryScrollEvent { e ->
            val n = notches.add(e.verticalScrollPixels)
            if (n != 0) {
                if (HidLink.mouse(0, 0, 0, wheel = -n)) haptics.tick() else haptics.fail()
            }
            true
        }
        .focusRequester(focus)
        .focusable()

    // Moving the wrist around while pointing can look like a wrist turn; don't let it back out.
    val wristTurn = rememberOneHandedGestureConfiguration(
        action = OneHandedGestureAction.Dismiss,
        gestureId = "pointer_hold_screen",
    )

    ScreenScaffold {
        Box(
            Modifier
                .fillMaxSize()
                .then(crown)
                .then(touch)
                .thenIf(resumed) {
                    oneHandedGesture(gestureConfiguration = wristTurn, onGestureLabel = null, onGesture = {})
                }
                // Double pinch is only claimed in pinch mode, and only while this screen is in front.
                .thenIf(resumed && oneHand == OneHand.PINCH && connected) {
                    oneHandedGesture(
                        gestureConfiguration = pinchConfig,
                        onGestureLabel = "click",
                        onGesture = { pointer.pinchClick { if (HidLink.click()) haptics.click() } },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    when {
                        hop != null -> "→ ${hostNames[hop?.target] ?: "next computer"}"
                        state is LinkState.Connected -> state.host.name
                        else -> "No computer connected"
                    },
                    modifier = Modifier.padding(horizontal = 36.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    when {
                        oneHand == OneHand.PINCH -> "Move to point\nDouble pinch to click"
                        oneHand == OneHand.DWELL -> "Move to point\nHold still to click"
                        mode == Mode.POINTING -> "Pointing"
                        mode == Mode.DRAGGING -> "Dragging"
                        else -> "Hold and move to point\nTap to click"
                    },
                    modifier = Modifier.padding(horizontal = 28.dp),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IconButton(onClick = onMedia) {
                        Icon(painterResource(R.drawable.ic_music), "Media mode")
                    }
                    CompactButton(
                        onClick = { oneHand = OneHand.entries[(oneHand.ordinal + 1) % OneHand.entries.size] },
                        label = { Text("1 hand: ${oneHand.label}") },
                    )
                }
            }
        }
    }
}
