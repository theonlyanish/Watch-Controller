package dev.anish.watchcontroller.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import dev.anish.watchcontroller.hid.HidLink
import dev.anish.watchcontroller.hid.HidService
import androidx.compose.runtime.LaunchedEffect
import dev.anish.watchcontroller.config.Settings
import dev.anish.watchcontroller.input.SensorSource

// One activity, five screens:
//   media      play/pause, volume, knob, flick, crown = volume (start destination)
//   pointer    air mouse: hold + move to point, tap to click
//   hosts      pick a paired computer, make the watch discoverable, tuning, stop
//   tuning     live-edit the per-wearer values
//   calibrate  wizard that sets them from the wearer's movements (first launch too)
class MainActivity : ComponentActivity() {
    companion object {
        /** "media" or "pointer": the screen to open (from the tile). */
        const val EXTRA_MODE = "mode"
    }

    private var permitted by mutableStateOf(false)

    // nonce re-triggers navigation when the same mode is requested again from the tile
    private data class ModeRequest(val mode: String, val nonce: Int)
    private var request by mutableStateOf(ModeRequest(LastMode.MEDIA, 0))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Settings.load(this)
        permitted = HidLink.hasConnectPermission(this)
        // A cold launch from the launcher also goes back to the last mode.
        request = ModeRequest(intent?.getStringExtra(EXTRA_MODE) ?: LastMode.get(this), 0)
        setContent {
            MaterialTheme {
                AppScaffold {
                    if (permitted) ControllerApp(request.mode, request.nonce, onQuit = ::quit)
                    else PermissionScreen(onGranted = { permitted = true; onStart() })
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_MODE)?.let { request = ModeRequest(it, request.nonce + 1) }
    }

    override fun onStart() {
        super.onStart()
        HidLink.uiVisible = true
        if (!HidLink.hasConnectPermission(this)) return
        HidService.start(this)
        HidLink.ensureConnected()
    }

    override fun onStop() {
        HidLink.uiVisible = false
        HidLink.touch() // the link stops APP_CLOSED_GRACE_MS from now unless the app returns
        super.onStop()
    }

    private fun quit() {
        HidService.stop(this)
        finish()
    }
}

@Composable
private fun ControllerApp(mode: String, nonce: Int, onQuit: () -> Unit) {
    val nav = rememberSwipeDismissableNavController()
    val state by HidLink.state.collectAsState()
    // One gyro source for every screen; it only runs while some screen has a listener on it.
    val ctx = LocalContext.current
    val sensors = remember { SensorSource(ctx) }
    DisposableEffect(Unit) { onDispose { sensors.close() } }

    SwipeDismissableNavHost(navController = nav, startDestination = "media") {
        composable("media") {
            RememberAsLastMode(LastMode.MEDIA)
            MediaScreen(
                state, sensors,
                onHosts = { nav.navigate("hosts") },
                onPointer = { nav.navigate("pointer") { launchSingleTop = true } },
            )
        }
        composable("pointer") {
            RememberAsLastMode(LastMode.POINTER)
            PointerScreen(state, sensors, onMedia = { nav.popBackStack("media", inclusive = false) })
        }
        composable("hosts") {
            HostPickerScreen(
                state,
                onPicked = { nav.popBackStack() },
                onTuning = { nav.navigate("tuning") },
                onQuit = onQuit,
            )
        }
        composable("tuning") {
            TuningScreen(onCalibrate = { nav.navigate("calibrate") })
        }
        composable("calibrate") {
            CalibrateScreen(sensors, onDone = { nav.popBackStack() })
        }
    }

    // A fresh install starts with the calibration wizard (it can be skipped with "Not now").
    // Otherwise open the requested mode: the tile's choice, or the last mode on a cold launch.
    // Pointer sits on top of media so swiping back from it still lands on media.
    LaunchedEffect(mode, nonce) {
        if (!Settings.current.calibrationOffered) {
            nav.navigate("calibrate")
            return@LaunchedEffect
        }
        when (mode) {
            LastMode.POINTER -> nav.navigate("pointer") { popUpTo("media"); launchSingleTop = true }
            LastMode.MEDIA -> nav.popBackStack("media", inclusive = false)
        }
    }
}

/** Records [mode] as the last mode whenever this screen is in front. */
@Composable
private fun RememberAsLastMode(mode: String) {
    val ctx = LocalContext.current
    val resumed = rememberResumed()
    LaunchedEffect(resumed) { if (resumed) LastMode.set(ctx, mode) }
}

private val RUNTIME_PERMISSIONS = buildList {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        add(Manifest.permission.BLUETOOTH_CONNECT)
        add(Manifest.permission.BLUETOOTH_ADVERTISE)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        add(Manifest.permission.POST_NOTIFICATIONS)
    }
}.toTypedArray()

@Composable
private fun PermissionScreen(onGranted: () -> Unit) {
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        // Only CONNECT is essential. ADVERTISE is for "make discoverable", notifications for the
        // link notification while the app is open; both degrade gracefully.
        val connect = result[Manifest.permission.BLUETOOTH_CONNECT] ?: true
        if (connect) onGranted()
    }
    ScreenScaffold {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                "Lets the watch act as a Bluetooth keyboard and mouse for your computer.",
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodySmall,
            )
            Button(
                onClick = { launcher.launch(RUNTIME_PERMISSIONS) },
                modifier = Modifier.padding(top = 8.dp),
                label = { Text("Allow Bluetooth") },
            )
        }
    }
}
