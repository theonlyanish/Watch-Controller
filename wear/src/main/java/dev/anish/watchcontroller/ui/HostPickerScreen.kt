package dev.anish.watchcontroller.ui

import android.bluetooth.BluetoothAdapter
import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.OutlinedButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import dev.anish.watchcontroller.hid.HidLink
import dev.anish.watchcontroller.hid.HostStore
import dev.anish.watchcontroller.hid.LinkState

/**
 * Paired devices (computers and the phone alike; Android doesn't say which is which), plus the
 * controls for adding a new computer and shutting the link down.
 */
@Composable
fun HostPickerScreen(state: LinkState, onPicked: () -> Unit, onQuit: () -> Unit) {
    val ctx = LocalContext.current
    // Re-read on state changes so a computer that just paired shows up.
    val hosts = remember(state) { HostStore.paired(ctx) }
    val current = when (state) {
        is LinkState.Connected -> state.host.address
        is LinkState.Connecting -> state.host.address
        else -> null
    }

    val listState = rememberTransformingLazyColumnState()
    val pad = (LocalConfiguration.current.screenWidthDp * 0.10f).dp
    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                start = pad, end = pad,
                top = contentPadding.calculateTopPadding(),
                bottom = contentPadding.calculateBottomPadding(),
            ),
        ) {
            item { ListHeader { Text("Computers") } }
            item {
                Text(
                    statusText(state),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            items(hosts.size) { i ->
                val h = hosts[i]
                val isCurrent = h.address == current
                val colors =
                    if (isCurrent) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors()
                Button(
                    onClick = {
                        if (!isCurrent) HidLink.connect(h.address)
                        onPicked()
                    },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    colors = colors,
                    label = { Text(h.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    secondaryLabel = when {
                        state is LinkState.Connected && isCurrent -> ({ Text("Connected") })
                        state is LinkState.Connecting && isCurrent -> ({ Text("Connecting…") })
                        h.address == HostStore.last(ctx) -> ({ Text("Last used") })
                        else -> null
                    },
                )
            }
            item {
                FilledTonalButton(
                    onClick = { makeDiscoverable(ctx) },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    label = { Text("Add computer") },
                    secondaryLabel = { Text("Make watch visible") },
                )
            }
            if (current != null) item {
                OutlinedButton(
                    onClick = { HidLink.disconnect() },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    label = { Text("Disconnect") },
                )
            }
            item {
                OutlinedButton(
                    onClick = onQuit,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    label = { Text("Stop and quit") },
                )
            }
        }
    }
}

/**
 * Pairing is started from the computer, so the watch only has to be visible. The app must be
 * running (HID registered) while the computer pairs, or the computer never sees the HID service.
 */
private fun makeDiscoverable(ctx: android.content.Context) {
    val discoverable = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
        .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120)
    try {
        ctx.startActivity(discoverable)
    } catch (e: Exception) {
        when (e) {
            is ActivityNotFoundException, is SecurityException ->
                // The watch's own Bluetooth settings page also makes it visible while open.
                runCatching { ctx.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
            else -> throw e
        }
    }
}
