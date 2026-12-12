package dev.batteryrelay.viewer

import android.Manifest
import android.app.Activity
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import java.util.concurrent.Executors

/** Shows the live battery percentage; first run asks for the server address and the view key. */
class MainActivity : Activity() {
    private val ui = Handler(Looper.getMainLooper())
    private val network = Executors.newSingleThreadExecutor()
    private lateinit var percent: TextView
    private lateinit var status: TextView
    private lateinit var chart: ChartView
    private var polling = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        if (Settings.load(this).isComplete) showLive() else showSetup()
    }

    override fun onResume() { super.onResume(); if (Settings.load(this).isComplete) startPolling() }
    override fun onPause() { super.onPause(); polling = false }

    private fun pad() = (16 * resources.displayMetrics.density).toInt()

    private fun showSetup() {
        val endpoint = EditText(this).apply { hint = "Server address (https://...)"; isSingleLine = true }
        val key = EditText(this).apply { hint = "View key"; isSingleLine = true }
        val low = EditText(this).apply { hint = "Alert below (%), default ${Settings.DEFAULT_LOW_PERCENT}"; inputType = android.text.InputType.TYPE_CLASS_NUMBER }
        val save = Button(this).apply {
            text = "Save"
            setOnClickListener {
                val s = Settings(endpoint.text.toString().trim(), key.text.toString().trim(),
                    low.text.toString().toIntOrNull()?.coerceIn(1, 99) ?: Settings.DEFAULT_LOW_PERCENT)
                if (!s.isComplete) { endpoint.error = "Required"; return@setOnClickListener }
                s.save(this@MainActivity); showLive(); startPolling()
            }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(pad(), pad(), pad(), pad())
            addView(endpoint); addView(key); addView(low); addView(save)
        })
    }

    private fun showLive() {
        percent = TextView(this).apply { textSize = 88f; gravity = Gravity.CENTER; text = "--" }
        status = TextView(this).apply { gravity = Gravity.CENTER; text = "loading" }
        chart = ChartView(this)
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(pad(), pad(), pad(), pad())
            addView(percent); addView(status)
            addView(chart, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        })
        AlertJob.schedule(this)
    }

    private fun startPolling() {
        if (polling) return
        polling = true
        val settings = Settings.load(this)
        val api = Api(settings.endpoint, settings.viewKey)
        val tick = object : Runnable {
            override fun run() {
                if (!polling) return
                network.execute {
                    runCatching { api.latest() to api.history() }
                        .onSuccess { (latest, history) -> ui.post { render(latest, history) } }
                        .onFailure { e -> ui.post { status.text = "cannot reach the server (${e.message})" } }
                }
                ui.postDelayed(this, REFRESH_MS)
            }
        }
        ui.post(tick)
    }

    private fun render(latest: Latest, history: List<Point>) {
        percent.text = "${latest.soc}%"
        percent.setTextColor(if (latest.stale) Color.RED else Color.BLACK)
        status.text = if (latest.stale) "hub offline - last reading ${ago(latest.ageSeconds)}" else "updated ${ago(latest.ageSeconds)}"
        chart.show(history)
    }

    private fun ago(seconds: Long) = when {
        seconds < 90 -> "$seconds s ago"
        seconds < 5400 -> "${(seconds + 30) / 60} min ago"
        else -> "${(seconds + 1800) / 3600} h ago"
    }

    private companion object { const val REFRESH_MS = 5_000L }
}
