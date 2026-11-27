package dev.anish.watchcontroller.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.OutlinedButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import dev.anish.watchcontroller.config.Settings
import dev.anish.watchcontroller.config.Tuned
import kotlin.math.roundToLong

/** One tunable: how to show it, how far a press moves it, and its limits. */
private class Knob(
    val label: String,
    val unit: String,
    val step: Double,
    val min: Double,
    val max: Double,
    val decimals: Int,
    val get: (Tuned) -> Double,
    val set: (Tuned, Double) -> Tuned,
)

private val KNOBS = listOf(
    Knob("Crown per volume step", "px", 5.0, 20.0, 150.0, 0, { it.crownPxPerStep.toDouble() }, { t, v -> t.copy(crownPxPerStep = v.toFloat()) }),
    Knob("Knob roll per step", "°", 1.0, 6.0, 40.0, 0, { it.knobDegPerStep.toDouble() }, { t, v -> t.copy(knobDegPerStep = v.toFloat()) }),
    Knob("Flick strength", "rad/s", 0.25, 2.5, 10.0, 2, { it.flickThreshold.toDouble() }, { t, v -> t.copy(flickThreshold = v.toFloat()) }),
    Knob("Pointer still zone", "rad/s", 0.01, 0.0, 0.2, 2, { it.pointerDeadband.toDouble() }, { t, v -> t.copy(pointerDeadband = v.toFloat()) }),
    Knob("Pointer speed, slow", "", 100.0, 500.0, 4000.0, 0, { it.pointerGainSlow.toDouble() }, { t, v -> t.copy(pointerGainSlow = v.toFloat()) }),
    Knob("Pointer speed, fast", "", 250.0, 1000.0, 8000.0, 0, { it.pointerGainFast.toDouble() }, { t, v -> t.copy(pointerGainFast = v.toFloat()) }),
    Knob("Dwell click time", "ms", 100.0, 300.0, 2000.0, 0, { it.dwellMs.toDouble() }, { t, v -> t.copy(dwellMs = v.roundToLong()) }),
)

/**
 * Live tuning: every value applies to the next use of its gesture, no reinstall. Calibrate
 * sets three of them from the wearer's movements; Reset restores the built-in defaults.
 */
@Composable
fun TuningScreen(onCalibrate: () -> Unit) {
    val ctx = LocalContext.current
    val tuned by Settings.values.collectAsState()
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
            item { ListHeader { Text("Tuning") } }
            items(KNOBS.size) { i ->
                val k = KNOBS[i]
                val value = k.get(tuned)
                fun nudge(dir: Int) {
                    val next = (value + dir * k.step).coerceIn(k.min, k.max)
                    Settings.update(ctx) { k.set(it, next) }
                }
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        k.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        CompactButton(onClick = { nudge(-1) }, label = { Text("−") })
                        Text(
                            "%.${k.decimals}f".format(value) + if (k.unit.isEmpty()) "" else " ${k.unit}",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        CompactButton(onClick = { nudge(+1) }, label = { Text("+") })
                    }
                }
            }
            item {
                FilledTonalButton(
                    onClick = onCalibrate,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    label = { Text("Calibrate again") },
                )
            }
            item {
                OutlinedButton(
                    onClick = { Settings.reset(ctx) },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    label = { Text("Reset to defaults") },
                )
            }
        }
    }
}
