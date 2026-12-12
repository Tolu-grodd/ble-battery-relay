package dev.batteryrelay.hub

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.UUID

/**
 * Keeps one Bluetooth LE connection to the inverter alive forever: connects, subscribes to
 * notifications, hands raw bytes to [onBytes], and reconnects whenever the link drops or goes silent.
 * Permissions (BLUETOOTH_CONNECT) are requested by the activity before the service starts.
 */
@SuppressLint("MissingPermission")
class BleLink(
    private val context: Context,
    private val address: String,
    private val onBytes: (ByteArray) -> Unit,
    private val onStatus: (String) -> Unit,
) {
    private val handler = Handler(Looper.getMainLooper())
    private var gatt: BluetoothGatt? = null
    private var lastDataAt = 0L
    private var running = false

    fun start() {
        running = true
        connect()
        handler.postDelayed(watchdog, WATCHDOG_MS)
    }

    fun stop() {
        running = false
        handler.removeCallbacksAndMessages(null)
        close()
    }

    private fun connect() {
        close()
        val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
        val device: BluetoothDevice = adapter.getRemoteDevice(address)
        onStatus("connecting")
        lastDataAt = System.currentTimeMillis()
        gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
    }

    private fun close() {
        gatt?.run { disconnect(); close() }
        gatt = null
    }

    private fun scheduleReconnect() {
        if (running) handler.postDelayed({ if (running) connect() }, RECONNECT_DELAY_MS)
    }

    /** If the link looks connected but no data has arrived for a while, rebuild it from scratch. */
    private val watchdog = object : Runnable {
        override fun run() {
            if (!running) return
            if (System.currentTimeMillis() - lastDataAt > SILENCE_LIMIT_MS) {
                onStatus("no data, reconnecting")
                connect()
            }
            handler.postDelayed(this, WATCHDOG_MS)
        }
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) g.discoverServices()
            else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                onStatus("disconnected")
                handler.post { close(); scheduleReconnect() }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val characteristic = g.getService(UUID.fromString(Protocol.SERVICE_UUID))
                ?.getCharacteristic(UUID.fromString(Protocol.NOTIFY_CHARACTERISTIC_UUID))
            if (characteristic == null) { onStatus("characteristic not found"); return }
            g.setCharacteristicNotification(characteristic, true)
            val descriptor = characteristic.getDescriptor(CCCD) ?: return
            @Suppress("DEPRECATION")
            descriptor.value = BluetoothGattDescriptorCompat.ENABLE_NOTIFICATION
            @Suppress("DEPRECATION")
            g.writeDescriptor(descriptor)
            onStatus("listening")
        }

        @Deprecated("Used on Android 12 and older")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            deliver(c.value)
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) = deliver(value)

        private fun deliver(bytes: ByteArray?) {
            if (bytes == null) return
            lastDataAt = System.currentTimeMillis()
            onBytes(bytes)
        }
    }

    private object BluetoothGattDescriptorCompat {
        val ENABLE_NOTIFICATION: ByteArray = byteArrayOf(0x01, 0x00)
    }

    private companion object {
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        const val RECONNECT_DELAY_MS = 5_000L
        const val WATCHDOG_MS = 15_000L
        const val SILENCE_LIMIT_MS = 60_000L
    }
}
