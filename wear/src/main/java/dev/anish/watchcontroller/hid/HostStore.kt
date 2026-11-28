package dev.anish.watchcontroller.hid

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import dev.anish.watchcontroller.input.ScreenSpan

data class Host(val address: String, val name: String)

/** Paired computers and the one used last. Pairing itself lives in the system Bluetooth stack. */
object HostStore {
    private const val PREFS = "hosts"
    private const val KEY_LAST = "last_address"

    fun last(ctx: Context): String? =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LAST, null)

    fun setLast(ctx: Context, address: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_LAST, address).apply()
    }

    /** Saved compass heading of each computer, for point to switch. */
    fun headings(ctx: Context): Map<String, Float> =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all
            .filterKeys { it.startsWith(HEADING_PREFIX) }
            .mapNotNull { (k, v) -> (v as? Float)?.let { k.removePrefix(HEADING_PREFIX) to it } }
            .toMap()

    /** Saved screen edges of each computer, for cursor flow. */
    fun spans(ctx: Context): Map<String, ScreenSpan> {
        val all = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all
        return all.keys.filter { it.startsWith(LEFT_PREFIX) }.mapNotNull { k ->
            val address = k.removePrefix(LEFT_PREFIX)
            val left = all[k] as? Float ?: return@mapNotNull null
            val right = all[RIGHT_PREFIX + address] as? Float ?: return@mapNotNull null
            address to ScreenSpan(left, right)
        }.toMap()
    }

    /** Saves the screen's edges, and its centre as the point-to-switch direction. */
    fun setSpan(ctx: Context, address: String, span: ScreenSpan) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putFloat(LEFT_PREFIX + address, span.left)
            .putFloat(RIGHT_PREFIX + address, span.right)
            .putFloat(HEADING_PREFIX + address, span.center)
            .apply()
    }

    private const val HEADING_PREFIX = "heading_"
    private const val LEFT_PREFIX = "edge_left_"
    private const val RIGHT_PREFIX = "edge_right_"

    /** Bonded devices, last-used first. Includes the phone; the picker shows them all. */
    @SuppressLint("MissingPermission") // callers only reach this after BLUETOOTH_CONNECT is granted
    fun paired(ctx: Context): List<Host> {
        val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter ?: return emptyList()
        val last = last(ctx)
        return runCatching { adapter.bondedDevices }.getOrNull().orEmpty()
            .map { Host(it.address, it.name ?: it.address) }
            .sortedWith(compareBy({ it.address != last }, { it.name.lowercase() }))
    }
}
