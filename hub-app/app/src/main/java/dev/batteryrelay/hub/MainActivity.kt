package dev.batteryrelay.hub

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/** One screen: enter the three settings, grant permissions, press Start. */
class MainActivity : Activity() {
    private lateinit var endpoint: EditText
    private lateinit var hubKey: EditText
    private lateinit var address: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val saved = Settings.load(this)
        val pad = (16 * resources.displayMetrics.density).toInt()

        endpoint = field("Server address (https://...)", saved.endpoint)
        hubKey = field("Hub key", saved.hubKey)
        address = field("Inverter Bluetooth address (AA:BB:CC:DD:EE:FF)", saved.deviceAddress)

        val start = Button(this).apply { text = "Save and start"; setOnClickListener { startRelay() } }
        val stop = Button(this).apply { text = "Stop"; setOnClickListener { stopService(Intent(this@MainActivity, RelayService::class.java)) } }

        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            addView(TextView(context).apply { text = "Battery Relay Hub"; textSize = 22f })
            addView(endpoint); addView(hubKey); addView(address); addView(start); addView(stop)
        })
    }

    private fun field(hintText: String, value: String) = EditText(this).apply { hint = hintText; setText(value); isSingleLine = true }

    private fun startRelay() {
        val settings = Settings(endpoint.text.toString().trim(), hubKey.text.toString().trim(), address.text.toString().trim().uppercase())
        if (!settings.isComplete) { endpoint.error = "Fill in all three fields"; return }
        settings.save(this)

        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 31) needed += Manifest.permission.BLUETOOTH_CONNECT else needed += Manifest.permission.ACCESS_FINE_LOCATION
        if (Build.VERSION.SDK_INT >= 33) needed += Manifest.permission.POST_NOTIFICATIONS
        val missing = needed.filter { checkSelfPermission(it) != android.content.pm.PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) { requestPermissions(missing.toTypedArray(), REQUEST_PERMISSIONS); return }

        startForegroundService(Intent(this, RelayService::class.java))
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (requestCode == REQUEST_PERMISSIONS && grantResults.all { it == android.content.pm.PackageManager.PERMISSION_GRANTED }) startRelay()
    }

    private companion object { const val REQUEST_PERMISSIONS = 1 }
}
