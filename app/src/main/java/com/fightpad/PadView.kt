package com.fightpad

import android.app.AlertDialog
import android.content.Context
import android.graphics.*
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import kotlin.math.*

private enum class Kind { BUTTON, DPAD, STICK, KEY, CLICK, TOUCH, WHEEL }

// x, w are fractions of width, y, h of height. For round controls h is the radius.
private class C(val kind: Kind, val label: String, val code: Int,
                var x: Float, var y: Float, var w: Float, var h: Float) {
    val round get() = kind == Kind.BUTTON || kind == Kind.DPAD || kind == Kind.STICK
}

private fun b(l: String, bit: Int, x: Float, y: Float, r: Float = .11f) = C(Kind.BUTTON, l, bit, x, y, 0f, r)
private fun dpad(x: Float, y: Float, r: Float = .24f) = C(Kind.DPAD, "", 0, x, y, 0f, r)
private fun stick(side: Int, x: Float, y: Float, r: Float = .2f) = C(Kind.STICK, "", side, x, y, 0f, r)
private fun face(a: String, bb: String, x: String, y: String, cx: Float, cy: Float) = listOf(
    b(a, 0, cx, cy + .16f, .09f), b(bb, 1, cx + .08f, cy, .09f),
    b(x, 2, cx - .08f, cy, .09f), b(y, 3, cx, cy - .16f, .09f))
private fun menu(y: Float) = listOf(b("Select", 8, .43f, y, .07f), b("Start", 9, .57f, y, .07f))

private fun keyboard(): List<C> {
    val rows = listOf(
        "Esc:41 F1:58 F2:59 F3:60 F4:61 F5:62 F6:63 F7:64 F8:65 F9:66 F10:67 F11:68 F12:69 Del:76",
        "`:53 1:30 2:31 3:32 4:33 5:34 6:35 7:36 8:37 9:38 0:39 -:45 =:46 ⌫:42",
        "Tab:43 q:20 w:26 e:8 r:21 t:23 y:28 u:24 i:12 o:18 p:19 [:47 ]:48 \\:49",
        "Caps:57 a:4 s:22 d:7 f:9 g:10 h:11 j:13 k:14 l:15 ;:51 ':52 Enter:40",
        "Shift:225 z:29 x:27 c:6 v:25 b:5 n:17 m:16 ,:54 .:55 /:56 ↑:82 Shift:229",
        "Ctrl:224 Win:227 Alt:226 Space:44 Alt:230 Ctrl:228 ←:80 ↓:81 →:79")
    return rows.flatMapIndexed { r, row ->
        val keys = row.split(" ")
        val ws = keys.map { k ->
            when (k.substringBeforeLast(":")) {
                "Space" -> 5f
                "Shift", "Enter", "Caps", "Tab", "⌫" -> 1.7f
                else -> 1f
            }
        }
        var acc = 0f
        keys.mapIndexed { i, k ->
            val x = acc / ws.sum()
            acc += ws[i]
            C(Kind.KEY, k.substringBeforeLast(":"), k.substringAfterLast(":").toInt(), x,
                .1f + r * .9f / rows.size, ws[i] / ws.sum(), .9f / rows.size)
        }
    }
}

private val layouts: Map<String, List<C>> = linkedMapOf(
    "Fighting" to listOf(dpad(.2f, .6f, .3f), b("1 □", 2, .66f, .50f), b("2 △", 3, .76f, .36f),
        b("3 ✕", 0, .76f, .68f), b("4 ○", 1, .86f, .54f), b("LB", 4, .08f, .15f, .08f),
        b("LT", 6, .22f, .15f, .08f), b("RB", 5, .80f, .13f, .08f), b("RT", 7, .92f, .18f, .08f)) + menu(.13f),
    "Xbox style" to listOf(stick(0, .13f, .42f), dpad(.3f, .75f, .2f), stick(1, .67f, .75f),
        b("LT", 6, .07f, .1f, .08f), b("LB", 4, .2f, .1f, .08f), b("RB", 5, .8f, .1f, .08f),
        b("RT", 7, .93f, .1f, .08f), b("L3", 10, .38f, .45f, .07f), b("R3", 11, .62f, .45f, .07f)) +
        face("A", "B", "X", "Y", .86f, .5f) + menu(.2f),
    "PSP style" to listOf(dpad(.14f, .38f), stick(0, .25f, .78f, .17f), b("L", 4, .08f, .09f, .08f),
        b("R", 5, .92f, .09f, .08f)) + face("✕", "○", "□", "△", .84f, .55f) + menu(.88f),
    "Retro handheld" to listOf(dpad(.2f, .5f, .3f), b("B", 1, .72f, .6f, .14f),
        b("A", 0, .87f, .42f, .14f)) + menu(.86f),
    "Racing (gyro)" to listOf(stick(0, .2f, .7f, .15f), b("Brake", 6, .38f, .74f, .14f),
        b("Gas", 7, .88f, .70f, .18f), b("Drift", 0, .68f, .52f, .11f), b("Nitro", 2, .88f, .30f, .09f),
        b("Cam", 3, .5f, .13f, .07f), b("▼", 4, .1f, .15f, .08f), b("▲", 5, .9f, .12f, .08f)) + menu(.35f),
    "Keyboard" to keyboard(),
    "Mouse" to listOf(C(Kind.TOUCH, "Touchpad", 0, 0f, 0f, .9f, .75f),
        C(Kind.WHEEL, "Scroll", 0, .9f, 0f, .1f, .75f), C(Kind.CLICK, "Left", 1, 0f, .75f, .4f, .25f),
        C(Kind.CLICK, "Middle", 4, .4f, .75f, .2f, .25f), C(Kind.CLICK, "Right", 2, .6f, .75f, .4f, .25f))
)

private class Theme(val name: String, val top: Long, val bottom: Long, val fill: Long,
                    val edge: Long, val icon: String)

private val themes = listOf(
    Theme("Classic", 0xFF191C22, 0xFF191C22, 0xFF3A4252, 0xFF6B7280, ""),
    Theme("Neon", 0xFF05010F, 0xFF140A33, 0xFF120B2E, 0xFF00F6FF, "⚡"),
    Theme("Bunny", 0xFF5B2A4E, 0xFF9C4A78, 0xFFC96A9B, 0xFFFFD6EC, "🐰"),
    Theme("Devil", 0xFF120000, 0xFF4A0505, 0xFF6E0B0B, 0xFFFF3B2F, "😈"),
    Theme("Doom", 0xFF0D0B08, 0xFF3B2410, 0xFF3F3A32, 0xFFFF8A00, "💀"))

private fun encode(list: List<C>) =
    list.joinToString("\n") { "${it.kind};${it.label};${it.code};${it.x};${it.y};${it.w};${it.h}" }

private fun decode(text: String) = text.lines().filter { it.isNotEmpty() }.map {
    val p = it.split(";")
    C(Kind.valueOf(p[0]), p[1], p[2].toInt(), p[3].toFloat(), p[4].toFloat(), p[5].toFloat(), p[6].toFloat())
}

// Everything that can be added to a custom layout
private fun parts(): List<Pair<String, C>> =
    listOf("A", "B", "X", "Y", "LB", "RB", "LT", "RT", "Select", "Start", "L3", "R3")
        .mapIndexed { i, n -> "Button $n" to b(n, i, .5f, .5f, .1f) } +
    listOf("D-pad" to dpad(.5f, .5f), "Left stick" to stick(0, .5f, .5f), "Right stick" to stick(1, .5f, .5f),
        "Touchpad" to C(Kind.TOUCH, "Touchpad", 0, .3f, .3f, .4f, .4f),
        "Scroll" to C(Kind.WHEEL, "Scroll", 0, .45f, .3f, .1f, .4f),
        "Left click" to C(Kind.CLICK, "Left", 1, .4f, .4f, .2f, .2f),
        "Right click" to C(Kind.CLICK, "Right", 2, .4f, .4f, .2f, .2f)) +
    keyboard().map { "Key ${it.label}" to C(Kind.KEY, it.label, it.code, .45f, .4f, .1f, .2f) }

class PadView(context: Context, private val send: (Int, ByteArray) -> Unit) : View(context) {
    var onEdit: ((Boolean) -> Unit)? = null
    var onSize: ((Int) -> Unit)? = null
    private var currentName = ""
    private var smooth = 0f
    private var steer = 0
    var gyro = false
        set(v) { field = v; if (!v) steer = 0; push() }
    var gyroInvert = store0().getBoolean("inv", false)
        set(v) { field = v; store.edit().putBoolean("inv", v).apply() }
    var gyroRange = store0().getInt("range", 35)
        set(v) { field = v; store.edit().putInt("range", v).apply() }
    var haptics = store0().getBoolean("haptics", true)
        set(v) { field = v; store.edit().putBoolean("haptics", v).apply() }
    private val scaler = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean { scaleSel(d.scaleFactor); return true }
    })
    private fun store0() = context.getSharedPreferences("pad", Context.MODE_PRIVATE)
    private val store = context.getSharedPreferences("pad", Context.MODE_PRIVATE)
    private var theme = themes[store.getInt("theme", 0)]
    private var editing = false
    private var selected: C? = null
    private var touch = PointF()
    private val sent = hashMapOf(1 to byteArrayOf(0, 0, 8, 0, 0, 0, 0), 2 to ByteArray(8))
    private var controls = layouts.getValue(layouts.keys.first())
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val owners = HashMap<Int, C>()      // pointers locked to a stick, touchpad or wheel
    private val last = HashMap<Int, PointF>()
    private var held = emptySet<C>()
    private var hat = 8
    private val axes = ByteArray(4)
    private var clicks = 0
    private var scroll = 0f

    fun show(name: String) {
        release()
        editing = false
        selected = null
        onEdit?.invoke(false)
        currentName = if (name in layouts || name in customNames()) name else layouts.keys.first()
        controls = layouts[currentName] ?: decode(store.getString("custom:$currentName", "") ?: "")
        gyro = currentName.startsWith("Racing")
        invalidate()
    }

    private fun hit(c: C, x: Float, y: Float) =
        if (c.round) hypot(x - c.x * width, y - c.y * height) < c.h * height * 1.2f
        else x >= c.x * width && x < (c.x + c.w) * width && y >= c.y * height && y < (c.y + c.h) * height

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (editing) return edit(e)
        val action = e.actionMasked
        if (action == MotionEvent.ACTION_CANCEL) { release(); return true }
        val down = HashSet<C>()
        var newHat = 8
        var mx = 0f
        var my = 0f
        var wheel = 0
        axes.fill(0)
        for (i in 0 until e.pointerCount) {
            val id = e.getPointerId(i)
            val x = e.getX(i)
            val y = e.getY(i)
            val changed = i == e.actionIndex
            if (changed && (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP)) {
                owners.remove(id); last.remove(id); continue
            }
            if (changed && (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN)) {
                controls.firstOrNull { hit(it, x, y) &&
                    (it.kind == Kind.STICK || it.kind == Kind.TOUCH || it.kind == Kind.WHEEL) }
                    ?.let { owners[id] = it; last[id] = PointF(x, y) }
            }
            val o = owners[id]
            val p = last[id]
            if (o == null) {
                for (c in controls) {
                    if (!hit(c, x, y)) continue
                    if (c.kind == Kind.DPAD) {
                        val dx = x - c.x * width
                        val dy = y - c.y * height
                        if (hypot(dx, dy) > c.h * height * .2f) newHat =
                            (Math.toDegrees(atan2(dx, -dy).toDouble()) / 45).roundToInt().mod(8)
                    } else if (c.kind == Kind.BUTTON || c.kind == Kind.KEY || c.kind == Kind.CLICK) down.add(c)
                }
            } else if (o.kind == Kind.STICK) {
                val r = o.h * height
                var dx = (x - o.x * width) / r
                var dy = (y - o.y * height) / r
                val len = max(1f, hypot(dx, dy))
                dx /= len; dy /= len
                axes[o.code * 2] = (dx * 127).toInt().toByte()
                axes[o.code * 2 + 1] = (dy * 127).toInt().toByte()
            } else if (p != null) {
                if (o.kind == Kind.TOUCH) { mx += (x - p.x) * 1.3f; my += (y - p.y) * 1.3f }
                else {
                    scroll += (p.y - y) / 40f
                    wheel = scroll.toInt()
                    scroll -= wheel
                }
                p.set(x, y)
            }
        }
        if (haptics && ((down - held).isNotEmpty() || (newHat != hat && newHat != 8)))
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        held = down
        hat = newHat
        push(mx.toInt(), my.toInt(), wheel)
        invalidate()
        return true
    }

    private fun push(mx: Int = 0, my: Int = 0, wheel: Int = 0) {
        if (gyro) axes[0] = steer.toByte()
        val bits = held.filter { it.kind == Kind.BUTTON }.fold(0) { a, c -> a or (1 shl c.code) }
        update(1, byteArrayOf(bits.toByte(), (bits shr 8).toByte(), hat.toByte()) + axes)
        val keys = ByteArray(8)
        var mods = 0
        var n = 2
        for (c in held.filter { it.kind == Kind.KEY })
            if (c.code >= 224) mods = mods or (1 shl (c.code - 224))
            else if (n < 8) keys[n++] = c.code.toByte()
        keys[0] = mods.toByte()
        update(2, keys)
        val now = held.filter { it.kind == Kind.CLICK }.fold(0) { a, c -> a or c.code }
        if (now != clicks || mx != 0 || my != 0 || wheel != 0) send(3, byteArrayOf(now.toByte(),
            mx.coerceIn(-127, 127).toByte(), my.coerceIn(-127, 127).toByte(),
            wheel.coerceIn(-127, 127).toByte()))
        clicks = now
    }

    private fun update(id: Int, data: ByteArray) {
        if (!data.contentEquals(sent[id])) { sent[id] = data; send(id, data) }
    }

    private fun edit(e: MotionEvent): Boolean {
        scaler.onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { selected = controls.lastOrNull { hit(it, e.x, e.y) }; onSize?.invoke(size()) }
            MotionEvent.ACTION_MOVE -> if (e.pointerCount == 1) selected?.let {
                it.x = (it.x + (e.x - touch.x) / width).coerceIn(0f, .95f)
                it.y = (it.y + (e.y - touch.y) / height).coerceIn(0f, .95f)
            }
            MotionEvent.ACTION_UP -> save()
        }
        touch.set(e.x, e.y)
        invalidate()
        return true
    }

    private fun save() {
        if (currentName !in layouts) store.edit().putString("custom:$currentName", encode(controls)).apply()
    }

    private fun menu(title: String, items: List<String>, pick: (Int) -> Unit) {
        AlertDialog.Builder(context).setTitle(title)
            .setItems(items.toTypedArray()) { _, i -> pick(i) }.show()
    }

    fun themeMenu() = menu("Theme", themes.map { it.name }) {
        theme = themes[it]
        store.edit().putInt("theme", it).apply()
        invalidate()
    }

    private fun startEditing(list: List<C>) {
        release()
        controls = decode(encode(list))
        editing = true
        selected = null
        save()
        onEdit?.invoke(true)
        invalidate()
    }

    fun customNames() = (store.getStringSet("customs", emptySet()) ?: emptySet()).sorted()
    fun layoutNames() = layouts.keys.toList() + customNames()

    fun create(name: String, copy: Boolean) {
        val base = if (copy) controls else emptyList()
        store.edit().putStringSet("customs", customNames().toSet() + name).apply()
        currentName = name
        startEditing(base)
    }

    fun editLayout(name: String) { show(name); startEditing(controls) }

    fun delete(name: String) {
        store.edit().putStringSet("customs", customNames().toSet() - name).remove("custom:$name").apply()
    }

    fun done() { editing = false; selected = null; onEdit?.invoke(false); invalidate() }

    fun removeSelected() { controls = controls.filter { it !== selected }; selected = null; save(); invalidate() }

    fun addMenu() = parts().let { all ->
        menu("Add", all.map { it.first }) { j ->
            val c = all[j].second
            selected = C(c.kind, c.label, c.code, c.x, c.y, c.w, c.h)
            controls = controls + selected!!
            save(); onSize?.invoke(size()); invalidate()
        }
    }

    fun size() = (((selected?.h ?: .05f) - .05f) / .55f * 100).toInt().coerceIn(0, 100)

    fun setSize(p: Int) {
        selected?.let {
            val nh = .05f + p / 100f * .55f
            it.w = (it.w * nh / it.h).coerceAtMost(1f)
            it.h = nh
            save(); invalidate()
        }
    }

    private fun scaleSel(f: Float) {
        selected?.let {
            it.h = (it.h * f).coerceIn(.05f, .6f)
            it.w = (it.w * f).coerceAtMost(1f)
            onSize?.invoke(size()); invalidate()
        }
    }

    fun tilt(sx: Float, sy: Float) {
        if (!gyro || editing) return
        smooth += (Math.toDegrees(atan2(sx, sy).toDouble()).toFloat() - smooth) * .35f
        val range = gyroRange * (if (held.any { it.label == "Drift" }) .6f else 1f)
        val v = ((abs(smooth) - 3f) / (range - 3f)).coerceIn(0f, 1f).pow(1.4f)
        val s = (sign(smooth) * v * 127 * (if (gyroInvert) -1 else 1)).toInt()
        if (s != steer) { steer = s; push() }
    }

    fun release() {
        owners.clear(); last.clear()
        held = emptySet(); hat = 8; axes.fill(0)
        push(); invalidate()
    }

    private fun shape(canvas: Canvas, c: C) {
        val x = c.x * width
        val y = c.y * height
        if (c.round) canvas.drawCircle(x, y, c.h * height, paint)
        else canvas.drawRoundRect(x + 4, y + 4, x + c.w * width - 4, y + c.h * height - 4, 16f, 16f, paint)
    }

    override fun onDraw(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        paint.shader = LinearGradient(0f, 0f, 0f, height.toFloat(), theme.top.toInt(),
            theme.bottom.toInt(), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.shader = null
        paint.alpha = 45
        paint.textSize = height * .18f
        for (i in 0..5) canvas.drawText(theme.icon, width * (.1f + i * .16f),
            height * (if (i % 2 == 0) .3f else .95f), paint)
        for (c in controls) {
            val on = c in held
            val x = c.x * width
            val y = c.y * height
            val r = c.h * height
            paint.style = Paint.Style.FILL
            paint.color = if (on) theme.edge.toInt() else theme.fill.toInt()
            shape(canvas, c)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = if (c === selected) 10f else 4f
            paint.color = if (c === selected) Color.YELLOW else theme.edge.toInt()
            paint.setShadowLayer(18f, 0f, 0f, paint.color)
            shape(canvas, c)
            paint.clearShadowLayer()
            paint.style = Paint.Style.FILL
            paint.color = if (on) Color.BLACK else Color.WHITE
            paint.textSize = if (c.round) r * .55f else height * .06f
            canvas.drawText(c.label, if (c.round) x else x + c.w * width / 2,
                (if (c.round) y else y + r / 2) + paint.textSize / 3, paint)
            if (c.kind == Kind.STICK) {
                paint.color = theme.edge.toInt()
                canvas.drawCircle(x + axes[c.code * 2] / 127f * r * .6f,
                    y + axes[c.code * 2 + 1] / 127f * r * .6f, r * .45f, paint)
            }
            if (c.kind == Kind.DPAD) for (d in 0 until 8 step 2) {
                paint.color = if (hat != 8 && (hat - d + 8) % 8 in listOf(0, 1, 7)) Color.WHITE
                    else theme.edge.toInt()
                canvas.drawCircle(x + (sin(d * PI / 4) * r * .65).toFloat(),
                    y - (cos(d * PI / 4) * r * .65).toFloat(), r * .2f, paint)
            }
        }
    }
}
