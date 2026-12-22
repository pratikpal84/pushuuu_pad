package com.fightpad

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.*

@SuppressLint("MissingPermission")
class MainActivity : Activity() {
    private lateinit var pad: HidPad
    private lateinit var view: PadView

    private val permissions =
        if (Build.VERSION.SDK_INT >= 31)
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE)
        else emptyArray()

    private fun allowed() = permissions.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val status = TextView(this).apply { setTextColor(-1); gravity = Gravity.CENTER }
        pad = HidPad(this) { status.text = it }
        view = PadView(this, pad::send)

        val pair = Button(this).apply {
            text = "Pair new"
            setOnClickListener {
                if (allowed()) startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE))
            }
        }
        val connect = Button(this).apply {
            text = "Connect"
            setOnClickListener {
                if (!allowed()) return@setOnClickListener requestPermissions(permissions, 1)
                val devices = pad.paired()
                AlertDialog.Builder(this@MainActivity).setTitle("Paired devices")
                    .setItems(devices.map { it.name ?: it.address }.toTypedArray()) { _, i ->
                        pad.connect(devices[i])
                    }.show()
            }
        }
        val prefs = getPreferences(MODE_PRIVATE)
        view.show(prefs.getString("layout", null) ?: view.names[0])
        val layout = Button(this).apply {
            text = "Layout"
            setOnClickListener {
                view.release()
                AlertDialog.Builder(this@MainActivity).setTitle("Choose layout")
                    .setItems(view.names) { _, i ->
                        view.show(view.names[i])
                        prefs.edit().putString("layout", view.names[i]).apply()
                    }.show()
            }
        }
        val edit = Button(this).apply {
            text = "Edit"
            setOnClickListener {
                view.editMenu { prefs.edit().putString("layout", "Custom").apply() }
            }
        }
        val skin = Button(this).apply {
            text = "Theme"
            setOnClickListener { view.themeMenu() }
        }
        val bar = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            addView(pair); addView(connect); addView(layout); addView(edit); addView(skin)
        }
        bar.addView(status)
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(bar)
            addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
        })
        if (!allowed()) requestPermissions(permissions, 1)
    }

    override fun onStart() {
        super.onStart()
        if (allowed()) pad.start()
    }

    override fun onRequestPermissionsResult(code: Int, p: Array<out String>, results: IntArray) {
        if (allowed()) pad.start()
    }

    override fun onPause() {
        view.release()
        super.onPause()
    }

    override fun onStop() {
        pad.stop()
        super.onStop()
    }
}
