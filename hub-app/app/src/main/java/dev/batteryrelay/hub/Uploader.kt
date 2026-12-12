package dev.batteryrelay.hub

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.ArrayDeque

/** Sends readings to the cloud and keeps the unsent ones so nothing is lost while the internet is down. */
class Uploader(private val settings: Settings) {
    private val pending = ArrayDeque<Reading>()

    @Synchronized
    fun enqueue(reading: Reading) {
        if (pending.size >= MAX_PENDING) pending.removeFirst()
        pending.addLast(reading)
    }

    /** Tries to deliver everything queued, oldest first. Stops at the first failure and returns false. */
    @Synchronized
    fun flush(): Boolean {
        while (pending.isNotEmpty()) {
            if (!post(pending.first)) return false
            pending.removeFirst()
        }
        return true
    }

    private fun post(reading: Reading): Boolean {
        val body = JSONObject().put("soc", reading.soc).put("ts", reading.timestampSeconds).toString()
        val connection = URL(settings.endpoint.trimEnd('/') + "/api/reading").openConnection() as HttpURLConnection
        return try {
            connection.requestMethod = "POST"
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.doOutput = true
            connection.setRequestProperty("content-type", "application/json")
            connection.setRequestProperty("x-hub-key", settings.hubKey)
            connection.outputStream.use { it.write(body.toByteArray()) }
            connection.responseCode in 200..299
        } catch (e: IOException) {
            false
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val MAX_PENDING = 2000
        const val TIMEOUT_MS = 8000
    }
}
