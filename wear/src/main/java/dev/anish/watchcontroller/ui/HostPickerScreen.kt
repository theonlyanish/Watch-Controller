package dev.anish.watchcontroller.ui

import android.bluetooth.BluetoothAdapter
import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import dev.anish.watchcontroller.config.Tunables
import dev.anish.watchcontroller.feedback.rememberHaptics
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import dev.anish.watchcontroller.hid.BatterySession
import dev.anish.watchcontroller.hid.HidLink
import dev.anish.watchcontroller.hid.Host
import dev.anish.watchcontroller.hid.HostStore
import dev.anish.watchcontroller.hid.LinkState
import dev.anish.watchcontroller.input.Aim
import dev.anish.watchcontroller.input.HeadingReading
import dev.anish.watchcontroller.input.HeadingSource
import dev.anish.watchcontroller.input.ScreenSpan

/**
 * Paired devices (computers and the phone alike; Android doesn't say which is which), plus the
 * controls for adding a new computer and shutting the link down.
 *
 * Point to switch: each computer can have a saved compass direction ("Set directions", then tap
 * a computer while pointing at it). "Point to switch" then shows which computer the forearm is
 * aimed at, live, and connects to it on tap.
 */
@Composable
fun HostPickerScreen(
    state: LinkState,
    onPicked: () -> Unit,
    onTuning: () -> Unit,
    onQuit: () -> Unit,
) {
    val ctx = LocalContext.current
    val haptics = rememberHaptics()
    val battery by BatterySession.summary.collectAsState()
    // Re-read on state changes so a computer that just paired shows up.
    val hosts = remember(state) { HostStore.paired(ctx) }
    val current = when (state) {
        is LinkState.Connected -> state.host.address
        is LinkState.Connecting -> state.host.address
        else -> null
    }

    // Point to switch: the compass runs only while this screen is open.
    val compass = remember { HeadingSource(ctx) }
    DisposableEffect(compass) {
        compass.start()
        onDispose { compass.stop() }
    }
    val reading by compass.reading.collectAsState()
    var headings by remember { mutableStateOf(HostStore.headings(ctx)) }
    var spans by remember { mutableStateOf(HostStore.spans(ctx)) }
    var settingDirections by remember { mutableStateOf(false) }
    // Screen capture for one computer: its left edge, then its right edge.
    var capturing by remember { mutableStateOf<Host?>(null) }
    var leftEdge by remember { mutableStateOf<Float?>(null) }
    val target = aimedHost(reading.degrees, headings, hosts)
    val aimed = target?.address
    val aimedName = target?.name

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
            if (compass.available && !settingDirections && hosts.isNotEmpty()) item {
                Button(
                    onClick = {
                        if (aimed == null) { haptics.fail(); return@Button }
                        haptics.click()
                        if (aimed != current) HidLink.connect(aimed)
                        onPicked()
                    },
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                    label = { Text("Point to switch") },
                    secondaryLabel = {
                        Text(
                            aimStatus(headings.isEmpty(), reading, aimedName),
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
            val capture = capturing
            if (capture != null) {
                val side = if (leftEdge == null) "left" else "right"
                item {
                    Text(
                        if (reading.degrees == null) "Hold your arm level"
                        else "Point at the $side edge of ${capture.name}'s screen",
                        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        textAlign = TextAlign.Center,
                    )
                }
                item {
                    Button(
                        onClick = {
                            val deg = reading.degrees
                            if (deg == null) { haptics.fail(); return@Button }
                            val left = leftEdge
                            if (left == null) {
                                leftEdge = deg
                                haptics.click()
                                return@Button
                            }
                            val span = ScreenSpan.of(left, deg)
                            if (span.width < Tunables.FLOW_MIN_SCREEN_DEG) { haptics.fail(); return@Button }
                            HostStore.setSpan(ctx, capture.address, span)
                            headings = HostStore.headings(ctx)
                            spans = HostStore.spans(ctx)
                            capturing = null; leftEdge = null
                            haptics.click()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Save $side edge") },
                    )
                }
                item {
                    OutlinedButton(
                        onClick = { capturing = null; leftEdge = null },
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        label = { Text("Cancel") },
                    )
                }
                return@TransformingLazyColumn
            }
            if (settingDirections) item {
                Text(
                    "Tap a computer to set where its screen is",
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                )
            }
            items(hosts.size) { i ->
                val h = hosts[i]
                val isCurrent = h.address == current
                val colors = when {
                    settingDirections -> ButtonDefaults.filledTonalButtonColors()
                    isCurrent -> ButtonDefaults.buttonColors()
                    else -> ButtonDefaults.filledTonalButtonColors()
                }
                Button(
                    onClick = {
                        if (settingDirections) {
                            capturing = h; leftEdge = null
                            return@Button
                        }
                        if (!isCurrent) HidLink.connect(h.address)
                        onPicked()
                    },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    colors = colors,
                    label = { Text(h.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    secondaryLabel = when {
                        settingDirections -> ({
                            Text(
                                when (h.address) {
                                    in spans -> "Screen set"
                                    in headings -> "Direction only"
                                    else -> "Not set"
                                },
                            )
                        })
                        state is LinkState.Connected && isCurrent -> ({ Text("Connected") })
                        state is LinkState.Connecting && isCurrent -> ({ Text("Connecting…") })
                        h.address == HostStore.last(ctx) -> ({ Text("Last used") })
                        else -> null
                    },
                )
            }
            if (compass.available && hosts.isNotEmpty()) item {
                OutlinedButton(
                    onClick = { settingDirections = !settingDirections },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    label = { Text(if (settingDirections) "Done" else "Set directions") },
                    secondaryLabel =
                        if (settingDirections) null else ({ Text("Point to switch, cursor flow") }),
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
            battery?.let { b ->
                item {
                    Text(
                        "Battery this session: $b",
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            item {
                FilledTonalButton(
                    onClick = onTuning,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    label = { Text("Tuning") },
                    secondaryLabel = { Text("Calibrate, adjust gestures") },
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

/** The paired computer whose saved direction is nearest [degrees], within the tolerance. */
internal fun aimedHost(degrees: Float?, headings: Map<String, Float>, hosts: List<Host>): Host? {
    if (degrees == null) return null
    val paired = headings.filterKeys { a -> hosts.any { it.address == a } }
    val address = Aim.nearest(degrees, paired, Tunables.AIM_TOLERANCE_DEG) ?: return null
    return hosts.firstOrNull { it.address == address }
}

private fun aimStatus(noneSet: Boolean, reading: HeadingReading, aimedName: String?): String = when {
    noneSet -> "Set directions first"
    reading.degrees == null -> "Hold your arm level"
    aimedName != null -> aimedName
    reading.needsCalibration -> "Wave watch in a figure 8"
    else -> "No computer that way"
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
