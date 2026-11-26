package dev.anish.watchcontroller.hid

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context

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
