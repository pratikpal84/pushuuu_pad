package com.fightpad

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.hardware.*
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.Surface
import android.view.View
import android.view.WindowManager
import android.widget.*

@SuppressLint("MissingPermission")
@Suppress("DEPRECATION")
class MainActivity : Activity(), SensorEventListener {
    private lateinit var pad: HidPad
    private lateinit var view: PadView
    private lateinit var status: TextView
    private val prefs by lazy { getPreferences(MODE_PRIVATE) }
    private val permissions = if (Build.VERSION.SDK_INT >= 31)
        arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE) else emptyArray()

    private fun allowed() = permissions.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    private fun onOff(b: Boolean) = if (b) "ON" else "OFF"
    private fun list(title: String, items: List<String>, pick: (Int) -> Unit) =
        AlertDialog.Builder(this).setTitle(title).setItems(items.toTypedArray()) { _, i -> pick(i) }.show()

    private fun ask(title: String, ok: (String) -> Unit) {
        val box = EditText(this).apply { hint = "Layout name" }
        AlertDialog.Builder(this).setTitle(title).setView(box)
            .setPositiveButton("OK") { _, _ ->
                val n = box.text.toString().trim().replace(";", "")
                if (n.isNotEmpty()) ok(n)
            }.setNegativeButton("Cancel", null).show()
    }

    private fun use(name: String) {
        view.show(name)
        prefs.edit().putString("layout", name).apply()
    }

    private fun myLayouts() {
        val saved = view.customNames()
        list("My layouts", listOf("＋ New blank layout", "＋ Copy current layout") + saved) { i ->
            when (i) {
                0 -> ask("Name your layout") { view.create(it, false) }
                1 -> ask("Name your layout") { view.create(it, true) }
                else -> list(saved[i - 2], listOf("Use", "Edit", "Delete")) { j ->
                    when (j) {
                        0 -> use(saved[i - 2])
                        1 -> view.editLayout(saved[i - 2])
                        else -> { view.delete(saved[i - 2]); use(view.layoutNames()[0]) }
                    }
                }
            }
        }
    }

    private fun menu() = list("Pushuuu Pad", listOf("Pair new device", "Connect to paired device", "Layouts",
        "My layouts (create / edit)", "Theme", "Gyro steering: ${onOff(view.gyro)}",
        "Gyro invert: ${onOff(view.gyroInvert)}", "Gyro range: ${view.gyroRange}°",
        "Haptics: ${onOff(view.haptics)}")) { i ->
        when (i) {
            0 -> if (allowed()) startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE))
            1 -> if (!allowed()) requestPermissions(permissions, 1) else {
                val d = pad.paired()
                list("Paired devices", d.map { it.name ?: it.address }) { pad.connect(d[it]) }
            }
            2 -> list("Layouts", view.layoutNames()) { use(view.layoutNames()[it]) }
            3 -> myLayouts()
            4 -> view.themeMenu()
            5 -> view.gyro = !view.gyro
            6 -> view.gyroInvert = !view.gyroInvert
            7 -> view.gyroRange = when (view.gyroRange) { 25 -> 35; 35 -> 50; else -> 25 }
            8 -> view.haptics = !view.haptics
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val d = resources.displayMetrics.density
        status = TextView(this).apply { setTextColor(Color.WHITE); textSize = 12f; setPadding((8 * d).toInt(), 0, 0, 0) }
        pad = HidPad(this) { status.text = it }
        view = PadView(this, pad::send)

        val burger = TextView(this).apply {
            text = "☰"; textSize = 22f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            background = GradientDrawable().apply { setColor(0x99000000.toInt()); cornerRadius = 40 * d }
            setOnClickListener { menu() }
        }
        val top = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(burger, LinearLayout.LayoutParams((44 * d).toInt(), (44 * d).toInt()))
            addView(status)
        }
        val slider = SeekBar(this).apply {
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, user: Boolean) { if (user) view.setSize(p) }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        }
        fun btn(t: String, a: () -> Unit) = Button(this).apply { text = t; setOnClickListener { a() } }
        val editBar = LinearLayout(this).apply {
            visibility = View.GONE
            setBackgroundColor(0xCC000000.toInt())
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(context).apply { text = " Size "; setTextColor(Color.WHITE) })
            addView(slider, LinearLayout.LayoutParams(0, -2, 1f))
            addView(btn("Add") { view.addMenu() })
            addView(btn("Delete") { view.removeSelected() })
            addView(btn("Done") { view.done() })
        }
        view.onEdit = { on -> editBar.visibility = if (on) View.VISIBLE else View.GONE }
        view.onSize = { slider.progress = it }
        use(prefs.getString("layout", null) ?: view.layoutNames()[0])

        setContentView(FrameLayout(this).apply {
            addView(view)
            addView(top, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply { setMargins((8 * d).toInt(), (6 * d).toInt(), 0, 0) })
            addView(editBar, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        })
        if (!allowed()) requestPermissions(permissions, 1)
    }

    override fun onWindowFocusChanged(focus: Boolean) {
        super.onWindowFocusChanged(focus)
        if (focus) window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
    }

    override fun onSensorChanged(e: SensorEvent) {
        val flip = windowManager.defaultDisplay.rotation == Surface.ROTATION_270
        view.tilt(if (flip) e.values[1] else -e.values[1], if (flip) -e.values[0] else e.values[0])
    }
    override fun onAccuracyChanged(s: Sensor?, a: Int) {}

    override fun onStart() { super.onStart(); if (allowed()) pad.start() }
    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) { if (allowed()) pad.start() }

    override fun onResume() {
        super.onResume()
        val sm = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        sm.registerListener(this, sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER), SensorManager.SENSOR_DELAY_GAME)
    }

    override fun onPause() {
        (getSystemService(Context.SENSOR_SERVICE) as SensorManager).unregisterListener(this)
        view.release()
        super.onPause()
    }

    override fun onStop() { pad.stop(); super.onStop() }
}
