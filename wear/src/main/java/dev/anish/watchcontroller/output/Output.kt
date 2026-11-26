package dev.anish.watchcontroller.output

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import android.view.KeyEvent
import dev.anish.watchcontroller.hid.Consumer
import dev.anish.watchcontroller.hid.HidLink

/**
 * Where a media control goes. A connected computer gets it over HID; with no computer (away from
 * home, or the PC is off) it goes to whatever the watch itself controls: its own player, or the
 * phone's media and earbuds through Wear OS media controls.
 *
 * No setting to flip: the target follows the connection, so leaving home just works.
 */
object Output {
    enum class Target { COMPUTER, WATCH }

    val target get() = if (HidLink.isConnected) Target.COMPUTER else Target.WATCH

    /** Press one media key. Volume keys are routed through [volumeStep]. */
    fun tap(ctx: Context, usage: Int): Boolean = when (usage) {
        Consumer.VOLUME_UP -> volumeStep(ctx, up = true)
        Consumer.VOLUME_DOWN -> volumeStep(ctx, up = false)
        else -> if (HidLink.isConnected) HidLink.tap(usage) else localKey(ctx, usage)
    }

    /** One volume step. False only when the computer's send queue is full (fast crown spin). */
    fun volumeStep(ctx: Context, up: Boolean): Boolean {
        if (HidLink.isConnected) return HidLink.volumeStep(up)
        // Goes to the active media session's volume: the watch's own stream, or the phone's
        // remote session when Wear OS media controls are driving phone playback.
        audio(ctx).adjustSuggestedStreamVolume(
            if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
            AudioManager.USE_DEFAULT_STREAM_TYPE,
            0,
        )
        return true
    }

    private fun localKey(ctx: Context, usage: Int): Boolean {
        val code = when (usage) {
            Consumer.PLAY_PAUSE -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            Consumer.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
            Consumer.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            Consumer.MUTE -> KeyEvent.KEYCODE_MUTE
            else -> return false
        }
        val now = SystemClock.uptimeMillis()
        val a = audio(ctx)
        a.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0))
        a.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0))
        return true
    }

    private fun audio(ctx: Context) = ctx.getSystemService(AudioManager::class.java)
}
