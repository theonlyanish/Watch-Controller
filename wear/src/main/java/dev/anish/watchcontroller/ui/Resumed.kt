package dev.anish.watchcontroller.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleResumeEffect

/**
 * True while this screen is the one in front. SwipeDismissableNavHost keeps the screen
 * underneath composed (it shows during a swipe back), so without this its one-handed gesture
 * subscriptions stay registered and compete with the front screen's: testing saw
 * the pointer's double-pinch subscription drop in and out, and wrist turn fall back to system
 * back on the pointer screen.
 */
@Composable
internal fun rememberResumed(): Boolean {
    var resumed by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        resumed = true
        onPauseOrDispose { resumed = false }
    }
    return resumed
}

/** Applies [block] only when [condition] holds, e.g. a gesture subscription only while resumed. */
internal inline fun Modifier.thenIf(condition: Boolean, block: Modifier.() -> Modifier): Modifier =
    if (condition) this.block() else this
