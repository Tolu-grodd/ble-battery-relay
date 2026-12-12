package dev.batteryrelay.viewer

import android.content.Context

/** Typed once by the user and kept on the phone; nothing secret lives in the source code. */
data class Settings(val endpoint: String, val viewKey: String, val lowBatteryPercent: Int) {
    val isComplete get() = endpoint.isNotBlank() && viewKey.isNotBlank()

    fun save(context: Context) = prefs(context).edit()
        .putString("endpoint", endpoint).putString("viewKey", viewKey).putInt("low", lowBatteryPercent).apply()

    companion object {
        const val DEFAULT_LOW_PERCENT = 20
        private fun prefs(context: Context) = context.getSharedPreferences("viewer", Context.MODE_PRIVATE)

        fun load(context: Context): Settings = prefs(context).let {
            Settings(it.getString("endpoint", "")!!, it.getString("viewKey", "")!!, it.getInt("low", DEFAULT_LOW_PERCENT))
        }

        fun alertedKey(context: Context) = prefs(context).getString("alerted", "")!!
        fun setAlerted(context: Context, key: String) = prefs(context).edit().putString("alerted", key).apply()
    }
}
