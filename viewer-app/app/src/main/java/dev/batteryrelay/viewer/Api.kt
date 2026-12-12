package dev.batteryrelay.viewer

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class Latest(val soc: Int, val ageSeconds: Long, val stale: Boolean)
data class Point(val t: Long, val soc: Int)

/** Talks to the relay API (see worker/). Blocking: call from a background thread. */
class Api(private val endpoint: String, private val viewKey: String) {

    fun latest(): Latest = parseLatest(get("/api/latest"))

    fun history(hours: Int = 24): List<Point> = parseHistory(get("/api/history?hours=$hours"))

    private fun get(path: String): String {
        val connection = URL(endpoint.trimEnd('/') + path).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.setRequestProperty("x-view-key", viewKey)
            check(connection.responseCode in 200..299) { "server answered ${connection.responseCode}" }
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val TIMEOUT_MS = 8000

        fun parseLatest(json: String): Latest = JSONObject(json).let {
            Latest(it.getInt("soc"), it.getLong("ageSeconds"), it.getBoolean("stale"))
        }

        fun parseHistory(json: String): List<Point> {
            val array = JSONObject(json).getJSONArray("readings")
            return List(array.length()) { i -> array.getJSONObject(i).let { Point(it.getLong("t"), it.getInt("soc")) } }
        }
    }
}
