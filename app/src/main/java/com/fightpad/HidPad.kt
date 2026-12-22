package com.fightpad

import android.annotation.SuppressLint
import android.bluetooth.*
import android.content.Context

@SuppressLint("MissingPermission")
class HidPad(private val context: Context, private val status: (String) -> Unit) {
    private val adapter = context.getSystemService(BluetoothManager::class.java).adapter
    private var hid: BluetoothHidDevice? = null
    private var host: BluetoothDevice? = null
    private val reports = hashMapOf(1 to byteArrayOf(0, 0, 8, 0, 0, 0, 0),
        2 to ByteArray(8), 3 to ByteArray(4))
    private var active = false

    // Report 1 gamepad, report 2 keyboard, report 3 mouse
    private val descriptor = (
        "05010905A101850105091901291015002501750195108102" +
        "05010939150025073500463B016514750495018142" + "6500750495018103" +
        "05010930093109320935158125 7F35004500750895048102C0" +
        "05010906A1018502050719E029E715002501750195088102950175088103" +
        "95067508150025650507190029658100C0" +
        "05010902A10185030901A10005091901290315002501750195038102750595018103" +
        "05010930093109381581257F750895038106C0C0")
        .replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private val callback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(device: BluetoothDevice?, registered: Boolean) {
            status(if (registered) "Ready. Pair a new device or connect." else "Gamepad not registered")
        }
        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            if (state == BluetoothProfile.STATE_CONNECTED) {
                host = device
                status("Connected to ${device.name}")
                send(1, reports.getValue(1))
            } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                host = null
                status("Disconnected")
            }
        }
        override fun onGetReport(device: BluetoothDevice, type: Byte, id: Byte, bufferSize: Int) {
            reports[id.toInt()]?.let { hid?.replyReport(device, type, id, it) }
        }
    }

    fun start() {
        if (active) return
        if (adapter == null || !adapter.isEnabled) return status("Turn on Bluetooth, then reopen the app")
        active = true
        val asked = adapter.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                val device = proxy as BluetoothHidDevice
                if (!active) return adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, device)
                hid = device
                val sdp = BluetoothHidDeviceAppSdpSettings("Pushuuu Pad", "Gamepad", "Pushuuu Pad",
                    BluetoothHidDevice.SUBCLASS1_COMBO, descriptor)
                if (!device.registerApp(sdp, null, null, context.mainExecutor, callback))
                    status("Could not register. Close other Bluetooth keyboard or gamepad apps.")
            }
            override fun onServiceDisconnected(profile: Int) { hid = null; host = null }
        }, BluetoothProfile.HID_DEVICE)
        if (!asked) status("This phone does not support HID Device")
    }

    fun stop() {
        active = false
        send(1, byteArrayOf(0, 0, 8, 0, 0, 0, 0))
        send(2, ByteArray(8))
        send(3, ByteArray(4))
        hid?.let {
            host?.let { h -> it.disconnect(h) }
            it.unregisterApp()
            adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, it)
        }
        hid = null
        host = null
    }

    fun paired(): List<BluetoothDevice> = adapter?.bondedDevices?.toList() ?: emptyList()

    fun connect(device: BluetoothDevice) {
        status("Connecting to ${device.name}…")
        if (hid?.connect(device) != true) status("Connection failed. Try again.")
    }

    fun send(id: Int, data: ByteArray) {
        reports[id] = data
        host?.let { hid?.sendReport(it, id, data) }
    }
}
