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
import androidx.compose.ui.platform.LocalContext
import dev.anish.watchcontroller.hid.Consumer
import dev.anish.watchcontroller.hid.LinkState
import dev.anish.watchcontroller.input.DetentAccumulator
import dev.anish.watchcontroller.output.Output
import kotlin.math.abs

@Composable
fun MediaScreen(state: LinkState, onHosts: () -> Unit) {
    val haptics = rememberHaptics()
    val ctx = LocalContext.current

    // Computer when connected, otherwise the watch's own media (phone / earbuds). See Output.
    fun send(usage: Int) {
        if (Output.tap(ctx, usage)) haptics.click() else haptics.fail()
    }

    // Crown = volume. Each detent that is accepted sends one step and one tick; detents dropped
    // by the queue cap give no tick, so tick count always equals steps sent.
    val detents = remember { DetentAccumulator(Tunables.CROWN_PX_PER_STEP) }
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

    ScreenScaffold {
        Box(Modifier.fillMaxSize().then(crown), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Says where the buttons go: the computer's name, or the watch's own media.
                // Link problems are shown on the Computers screen.
                Text(
                    if (state is LinkState.Connected) state.host.name else "Watch media",
                    modifier = Modifier.padding(horizontal = 36.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                        modifier = Modifier.size(72.dp),
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_play_pause), "Play or pause",
                            Modifier.size(36.dp),
                        )
                    }
                    FilledTonalIconButton(onClick = { send(Consumer.VOLUME_UP) }) {
                        Icon(painterResource(R.drawable.ic_volume_up), "Volume up")
                    }
                }
                IconButton(onClick = onHosts) {
                    Icon(painterResource(R.drawable.ic_bluetooth), "Computers")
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
