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
import dev.anish.watchcontroller.input.AirPointer
import dev.anish.watchcontroller.input.SensorSource

/**
 * Pointer mode. The whole screen is the touch surface:
 *   tap            left click
 *   hold + move    cursor follows the wrist (clutched, relative)
 * Pointing needs a computer; there is no watch-media equivalent.
 */
@Composable
fun PointerScreen(state: LinkState, sensors: SensorSource, onMedia: () -> Unit) {
    val haptics = rememberHaptics()
    var pointing by remember { mutableStateOf(false) }
    val pointer = remember { AirPointer(sensors) { dx, dy -> HidLink.mouse(0, dx, dy) } }
    DisposableEffect(Unit) { onDispose { pointer.release() } }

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
            pointer.engage()
            try {
                val lifted = withTimeoutOrNull(Tunables.POINTER_TAP_MS) { awaitAllUp(); true }
                if (lifted == true) {
                    if (HidLink.click()) haptics.click() else haptics.fail()
                } else {
                    pointer.startMoving()
                    pointing = true
                    haptics.tick()
                    awaitAllUp()
                }
            } finally {
                pointer.release()
                pointing = false
            }
        }
    }

    // Moving the wrist around while pointing can look like a wrist turn; don't let it back out.
    val wristTurn = rememberOneHandedGestureConfiguration(
        action = OneHandedGestureAction.Dismiss,
        gestureId = "pointer_hold_screen",
    )

    ScreenScaffold {
        Box(
            Modifier
                .fillMaxSize()
                .then(touch)
                .oneHandedGesture(gestureConfiguration = wristTurn, onGestureLabel = null, onGesture = {}),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    if (state is LinkState.Connected) state.host.name else "No computer connected",
                    modifier = Modifier.padding(horizontal = 36.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (pointing) "Pointing" else "Hold and move to point\nTap to click",
                    modifier = Modifier.padding(horizontal = 28.dp),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
                IconButton(onClick = onMedia) {
                    Icon(painterResource(R.drawable.ic_music), "Media mode")
                }
            }
        }
    }
}
