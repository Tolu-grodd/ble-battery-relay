package dev.batteryrelay.hub

import android.content.Context

/** Everything the user types once: stored on the phone, never in the source code. */
data class Settings(
    val endpoint: String,     // e.g. https://battery-relay.example.workers.dev
    val hubKey: String,       // shared secret, sent as x-hub-key
    val deviceAddress: String // Bluetooth MAC of the inverter, e.g. AA:BB:CC:DD:EE:FF
) {
    val isComplete get() = endpoint.isNotBlank() && hubKey.isNotBlank() && deviceAddress.isNotBlank()

    fun save(context: Context) = prefs(context).edit()
        .putString("endpoint", endpoint).putString("hubKey", hubKey).putString("deviceAddress", deviceAddress).apply()

    companion object {
        private fun prefs(context: Context) = context.getSharedPreferences("relay", Context.MODE_PRIVATE)

        fun load(context: Context): Settings = prefs(context).let {
            Settings(it.getString("endpoint", "")!!, it.getString("hubKey", "")!!, it.getString("deviceAddress", "")!!)
        }
    }
}

/** Where the numbers live inside the inverter's Bluetooth frames. Change these to match your device. */
object Protocol {
    const val SERVICE_UUID = "0000abf0-0000-1000-8000-00805f9b34fb"
    const val NOTIFY_CHARACTERISTIC_UUID = "0000abf1-0000-1000-8000-00805f9b34fb"
    val FRAME_HEADER = byteArrayOf(0x57, 0x4C, 0x00, 0x10)
    const val SOC_FRAME_TYPE = 0x53
    const val SOC_PAYLOAD_OFFSET = 0
}
