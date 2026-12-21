package com.custom.statusbar

import android.animation.ValueAnimator
import android.content.Context
import android.content.SharedPreferences
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

object Ui {
    val BLUE = 0xFF3D6DF5.toInt()
    val INK = 0xFF15192B.toInt()
    val MUTED = 0xFF7A819C.toInt()
    val LINE = 0xFFEEF0F6.toInt()

    fun dp(ctx: Context, v: Float) = v * ctx.resources.displayMetrics.density

    fun rounded(color: Int, radius: Float): GradientDrawable =
        GradientDrawable().apply { setColor(color); cornerRadius = radius }

    fun text(ctx: Context, t: String, size: Float, color: Int, bold: Boolean = false): TextView = TextView(ctx).apply {
        text = t; textSize = size; setTextColor(color)
        if (bold) typeface = Typeface.create(Typeface.DEFAULT, 600, false)
    }

    fun pageTitle(ctx: Context, parent: LinearLayout, t: String, sub: String) {
        parent.addView(text(ctx, t, 30f, INK, true).apply { setPadding(dp(ctx, 6f).toInt(), dp(ctx, 8f).toInt(), 0, 0) })
        parent.addView(text(ctx, sub, 14f, MUTED).apply { setPadding(dp(ctx, 6f).toInt(), 0, 0, dp(ctx, 6f).toInt()) })
    }

    fun section(ctx: Context, parent: LinearLayout, t: String) {
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.setPadding(dp(ctx, 6f).toInt(), dp(ctx, 18f).toInt(), 0, dp(ctx, 8f).toInt())
        row.addView(View(ctx).apply { background = rounded(BLUE, dp(ctx, 2f)) },
            LinearLayout.LayoutParams(dp(ctx, 3f).toInt(), dp(ctx, 14f).toInt()))
        row.addView(text(ctx, t.uppercase(), 12f, MUTED, true).apply { letterSpacing = 0.12f; setPadding(dp(ctx, 8f).toInt(), 0, 0, 0) })
        parent.addView(row)
    }

    fun card(ctx: Context, parent: LinearLayout): LinearLayout {
        val c = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Color.WHITE, dp(ctx, 26f))
            setPadding(dp(ctx, 18f).toInt(), dp(ctx, 6f).toInt(), dp(ctx, 18f).toInt(), dp(ctx, 6f).toInt())
            elevation = dp(ctx, 3f)
        }
        parent.addView(c, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(ctx, 8f).toInt() })
        return c
    }

    private fun divider(ctx: Context, p: LinearLayout) {
        p.addView(View(ctx).apply { setBackgroundColor(LINE) }, LinearLayout.LayoutParams(-1, 2))
    }

    fun tile(ctx: Context, color: Int, emoji: String): TextView = TextView(ctx).apply {
        text = emoji; textSize = 19f; gravity = Gravity.CENTER
        background = rounded(color, dp(ctx, 13f))
    }

    // icon tile + title + subtitle + optional right view. Returns the subtitle view.
    fun row(ctx: Context, parent: LinearLayout, tileColor: Int, emoji: String, title: String, sub: String, right: View?, onClick: (() -> Unit)? = null): TextView {
        val r = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        r.setPadding(0, dp(ctx, 12f).toInt(), 0, dp(ctx, 12f).toInt())
        if (emoji.isNotEmpty()) r.addView(tile(ctx, tileColor, emoji), LinearLayout.LayoutParams(dp(ctx, 42f).toInt(), dp(ctx, 42f).toInt()).apply { rightMargin = dp(ctx, 14f).toInt() })
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(text(ctx, title, 16f, INK, true))
        val st = text(ctx, sub, 13f, MUTED)
        if (sub.isNotEmpty()) col.addView(st)
        r.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        if (right != null) r.addView(right)
        if (onClick != null) r.setOnClickListener { onClick() }
        if (parent.childCount > 0) divider(ctx, parent)
        parent.addView(r)
        return st
    }

    fun toggleRow(ctx: Context, parent: LinearLayout, sp: SharedPreferences, title: String, sub: String, key: String, def: Boolean, tileColor: Int = 0, emoji: String = "") {
        val t = Toggle(ctx, sp.getBoolean(key, def)) { sp.edit().putBoolean(key, it).apply() }
        row(ctx, parent, tileColor, emoji, title, sub, t)
    }

    fun sliderRow(ctx: Context, parent: LinearLayout, sp: SharedPreferences, title: String, sub: String, key: String, lo: Int, hi: Int, def: Int, fmt: (Int) -> String) {
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        box.setPadding(0, dp(ctx, 12f).toInt(), 0, dp(ctx, 4f).toInt())
        val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        head.addView(text(ctx, title, 16f, INK, true), LinearLayout.LayoutParams(0, -2, 1f))
        val v = text(ctx, fmt(sp.getInt(key, def)), 15f, BLUE, true)
        head.addView(v)
        box.addView(head)
        if (sub.isNotEmpty()) box.addView(text(ctx, sub, 13f, MUTED))
        box.addView(Slide(ctx, lo, hi, sp.getInt(key, def)) { nv ->
            sp.edit().putInt(key, nv).apply(); v.text = fmt(nv)
        }, LinearLayout.LayoutParams(-1, -2))
        if (parent.childCount > 0) divider(ctx, parent)
        parent.addView(box)
    }

    // pill-shaped segmented control stored as a string preference
    fun segRow(ctx: Context, parent: LinearLayout, sp: SharedPreferences, title: String, key: String, def: String, opts: List<Pair<String, String>>) {
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        box.setPadding(0, dp(ctx, 12f).toInt(), 0, dp(ctx, 12f).toInt())
        box.addView(text(ctx, title, 16f, INK, true))
        val seg = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; background = rounded(0xFFEDEFF6.toInt(), dp(ctx, 22f)) }
        seg.setPadding(dp(ctx, 4f).toInt(), dp(ctx, 4f).toInt(), dp(ctx, 4f).toInt(), dp(ctx, 4f).toInt())
        val views = ArrayList<TextView>()
        fun paint() {
            val cur = sp.getString(key, def)
            for (i in opts.indices) {
                val on = opts[i].first == cur
                views[i].background = if (on) rounded(BLUE, dp(ctx, 18f)) else null
                views[i].setTextColor(if (on) Color.WHITE else MUTED)
            }
        }
        for (o in opts) {
            val tv = text(ctx, o.second, 13f, MUTED, true).apply { gravity = Gravity.CENTER; setPadding(0, dp(ctx, 10f).toInt(), 0, dp(ctx, 10f).toInt()) }
            tv.setOnClickListener { sp.edit().putString(key, o.first).apply(); paint() }
            views.add(tv)
            seg.addView(tv, LinearLayout.LayoutParams(0, -2, 1f))
        }
        paint()
        box.addView(seg, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(ctx, 8f).toInt() })
        if (parent.childCount > 0) divider(ctx, parent)
        parent.addView(box)
    }

    fun chips(ctx: Context, parent: LinearLayout, labels: List<String>, onPick: (Int) -> Unit) {
        val r = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        r.setPadding(0, dp(ctx, 12f).toInt(), 0, dp(ctx, 8f).toInt())
        for (i in labels.indices) {
            val t = text(ctx, labels[i], 13f, INK, true).apply {
                gravity = Gravity.CENTER
                background = GradientDrawable().apply { setColor(0xFFEDEFF6.toInt()); cornerRadius = dp(ctx, 20f); setStroke(2, 0xFFD9DCE8.toInt()) }
                setPadding(0, dp(ctx, 10f).toInt(), 0, dp(ctx, 10f).toInt())
                setOnClickListener { onPick(i) }
            }
            r.addView(t, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(ctx, 6f).toInt() })
        }
        if (parent.childCount > 0) divider(ctx, parent)
        parent.addView(r)
    }
}

class Toggle(ctx: Context, on: Boolean, private val onChange: (Boolean) -> Unit) : View(ctx) {
    private var on = on
    private var t = if (on) 1f else 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = ctx.resources.displayMetrics.density
    init {
        setOnClickListener {
            this.on = !this.on
            ValueAnimator.ofFloat(t, if (this.on) 1f else 0f).apply {
                duration = 180L
                addUpdateListener { t = it.animatedValue as Float; invalidate() }
                start()
            }
            onChange(this.on)
        }
    }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension((52 * d).toInt(), (32 * d).toInt())
    override fun onDraw(c: Canvas) {
        val off = 0xFFD4D6DE.toInt(); val onC = Ui.BLUE
        p.color = Color.rgb(
            (Color.red(off) + (Color.red(onC) - Color.red(off)) * t).toInt(),
            (Color.green(off) + (Color.green(onC) - Color.green(off)) * t).toInt(),
            (Color.blue(off) + (Color.blue(onC) - Color.blue(off)) * t).toInt())
        c.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), height / 2f, height / 2f, p)
        p.color = Color.WHITE
        val cx = height / 2f + (width - height) * t
        c.drawCircle(cx, height / 2f, height / 2f - 3 * d, p)
    }
}

class Slide(ctx: Context, private val lo: Int, private val hi: Int, v: Int, private val onChange: (Int) -> Unit) : View(ctx) {
    private var value = v.coerceIn(lo, hi)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = ctx.resources.displayMetrics.density
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (40 * d).toInt())
    override fun onDraw(c: Canvas) {
        val pad = 18 * d
        val cy = height / 2f
        val frac = (value - lo).toFloat() / max(1, hi - lo)
        val x = pad + (width - 2 * pad) * frac
        p.style = Paint.Style.FILL
        p.color = 0xFFD4D6DE.toInt(); c.drawRoundRect(pad, cy - 3 * d, width - pad, cy + 3 * d, 3 * d, 3 * d, p)
        p.color = Ui.BLUE; c.drawRoundRect(pad, cy - 3 * d, x, cy + 3 * d, 3 * d, 3 * d, p)
        p.color = 0x22000000; c.drawRoundRect(x - 17 * d, cy - 9 * d, x + 17 * d, cy + 13 * d, 11 * d, 11 * d, p)
        p.color = Color.WHITE; c.drawRoundRect(x - 17 * d, cy - 11 * d, x + 17 * d, cy + 11 * d, 11 * d, 11 * d, p)
    }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val pad = 18 * d
                val f = ((e.x - pad) / max(1f, width - 2 * pad)).coerceIn(0f, 1f)
                val nv = lo + Math.round(f * (hi - lo))
                if (nv != value) { value = nv; onChange(nv); invalidate() }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> parent?.requestDisallowInterceptTouchEvent(false)
        }
        return true
    }
}

class NavBar(ctx: Context, private val onSel: (Int) -> Unit) : View(ctx) {
    var sel = 0
        set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = ctx.resources.displayMetrics.density
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (66 * d).toInt())
    override fun onDraw(c: Canvas) {
        p.style = Paint.Style.FILL; p.color = 0xEEEBF0FF.toInt()
        c.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), height / 2f, height / 2f, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d; p.color = Color.WHITE
        c.drawRoundRect(1f, 1f, width - 1f, height - 1f, height / 2f, height / 2f, p)
        for (i in 0..3) {
            val cx = width * (i + 0.5f) / 4f
            val cy = height / 2f
            if (i == sel) {
                p.style = Paint.Style.FILL; p.color = 0xFF9AA0AD.toInt()
                c.drawRoundRect(cx - 46 * d, cy - 24 * d, cx + 46 * d, cy + 24 * d, 24 * d, 24 * d, p)
            }
            p.style = Paint.Style.STROKE; p.strokeWidth = 2.2f * d; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
            p.color = if (i == sel) Ui.BLUE else 0xFF6B7290.toInt()
            val s = 10 * d
            when (i) {
                0 -> { val h = Path(); h.moveTo(cx - s, cy); h.lineTo(cx, cy - s); h.lineTo(cx + s, cy); c.drawPath(h, p); c.drawRoundRect(cx - s * 0.7f, cy - s * 0.1f, cx + s * 0.7f, cy + s, 3 * d, 3 * d, p) }
                1 -> { val h = Path(); h.moveTo(cx, cy - s * 1.1f); h.lineTo(cx + s * 0.3f, cy - s * 0.3f); h.lineTo(cx + s * 1.1f, cy); h.lineTo(cx + s * 0.3f, cy + s * 0.3f); h.lineTo(cx, cy + s * 1.1f); h.lineTo(cx - s * 0.3f, cy + s * 0.3f); h.lineTo(cx - s * 1.1f, cy); h.lineTo(cx - s * 0.3f, cy - s * 0.3f); h.close(); c.drawPath(h, p) }
                2 -> { for (a in 0..1) for (b in 0..1) { val x0 = cx - s + a * s * 1.1f; val y0 = cy - s + b * s * 1.1f; c.drawRoundRect(x0, y0, x0 + s * 0.9f, y0 + s * 0.9f, 3 * d, 3 * d, p) } }
                else -> { c.drawCircle(cx, cy, s * 0.4f, p); c.drawCircle(cx, cy, s * 0.85f, p); for (k in 0..7) { val a = k * Math.PI / 4; c.drawLine(cx + (s * 0.85f * cos(a)).toFloat(), cy + (s * 0.85f * sin(a)).toFloat(), cx + (s * 1.2f * cos(a)).toFloat(), cy + (s * 1.2f * sin(a)).toFloat(), p) } }
            }
        }
    }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_UP) {
            val i = (e.x / max(1f, width.toFloat()) * 4).toInt().coerceIn(0, 3)
            sel = i; onSel(i)
        }
        return true
    }
}

// Live preview of the idle / expanded island that uses the real spring settings
class PreviewView(ctx: Context, private val sp: SharedPreferences) : View(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var expanded = false
    private val wH = FloatValueHolder(0f)
    private val hH = FloatValueHolder(0f)
    private var w = 0f
    private var h = 0f
    private var inited = false
    override fun onMeasure(wm: Int, hm: Int) = setMeasuredDimension(MeasureSpec.getSize(wm), (150 * d).toInt())
    private fun target(): Pair<Float, Float> =
        if (expanded) Pair(min(sp.getInt("islandExpW", 376) * d * 0.8f, width - 24 * d), 96 * d)
        else Pair(min(sp.getInt("islandW", 160) * d, width - 24 * d), (34 + sp.getInt("islandHAdj", 0)).coerceAtLeast(20) * d)
    init {
        setOnClickListener { expanded = !expanded; go() }
    }
    private fun go() {
        val t = target()
        val damp = sp.getInt("mDamp", 82) / 100f
        wH.value = w; hH.value = h
        val a = SpringAnimation(wH); a.spring = SpringForce(t.first).setStiffness(sp.getInt("mStiffW", 148).toFloat()).setDampingRatio(damp)
        a.addUpdateListener { _, v, _ -> w = v; invalidate() }; a.start()
        val b = SpringAnimation(hH); b.spring = SpringForce(t.second).setStiffness(sp.getInt("mStiffH", 160).toFloat()).setDampingRatio(damp)
        b.addUpdateListener { _, v, _ -> h = v; invalidate() }; b.start()
    }
    override fun onDraw(c: Canvas) {
        if (!inited && width > 0) { val t = target(); w = t.first; h = t.second; inited = true }
        p.style = Paint.Style.FILL; p.color = 0xFFDFE6FB.toInt()
        c.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), 20 * d, 20 * d, p)
        val cx = width / 2f
        val top = 20 * d
        val r = min(h / 2f, 36 * d)
        val rc = RectF(cx - w / 2f, top, cx + w / 2f, top + h)
        p.color = Color.BLACK; c.drawRoundRect(rc, r, r, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = d; p.color = 0xFF3B3B40.toInt(); c.drawRoundRect(rc, r, r, p)
        p.style = Paint.Style.FILL
        if (!expanded) {
            p.color = 0xFF4A86F5.toInt(); c.drawCircle(rc.left + 18 * d, rc.centerY(), 7 * d, p)
            p.color = 0xFFCFD3E0.toInt(); c.drawRoundRect(rc.left + 34 * d, rc.centerY() - 2 * d, rc.left + 34 * d + 60 * d, rc.centerY() + 2 * d, 2 * d, 2 * d, p)
        } else {
            p.color = 0xFF4A86F5.toInt(); c.drawCircle(rc.left + 30 * d, rc.centerY() + 14 * d, 17 * d, p)
            p.color = Color.WHITE; c.drawRoundRect(rc.left + 58 * d, rc.centerY() + 2 * d, rc.left + 150 * d, rc.centerY() + 10 * d, 4 * d, 4 * d, p)
            p.color = 0xFF8E8E93.toInt(); c.drawRoundRect(rc.left + 58 * d, rc.centerY() + 18 * d, rc.left + 120 * d, rc.centerY() + 24 * d, 3 * d, 3 * d, p)
        }
        p.color = 0xFF4A5068.toInt(); p.textSize = 12 * d; p.textAlign = Paint.Align.CENTER
        c.drawText((if (expanded) "Expanded" else "Compact") + " \u00b7 tap to toggle", cx, height - 14 * d, p)
    }
}
