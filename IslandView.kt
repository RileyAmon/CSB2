package com.custom.statusbar

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.content.SharedPreferences
import android.graphics.*
import android.media.MediaMetadata
import android.media.session.PlaybackState
import android.os.Build
import android.os.SystemClock
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class IslandView(ctx: Context, private val sp: SharedPreferences) : View(ctx) {
    interface Cb {
        fun onTap()
        fun onLong()
        fun onDismiss()
        fun onShown(shown: Boolean)
        fun onRect(r: RectF?)
        fun onTouch(down: Boolean)
        fun onOpen(i: Item)
        fun onReply(i: Item)
        fun onMedia(i: Item, which: Int)
        fun onAct(i: Item, idx: Int)
    }

    private class Hit(val id: Int, val r: RectF, val run: () -> Unit)
    private class Pill(val label: String, val run: () -> Unit)

    var cb: Cb? = null
    var live: Item? = null
        private set
    var banner: Item? = null
        private set
    private var bubbleItem: Item? = null
    private var expanded = false
    val isExpanded get() = expanded

    private val dn = resources.displayMetrics.density
    private fun dp(v: Float) = v * dn
    private fun pref(k: String, d: Int) = dp(sp.getInt(k, d).toFloat())

    private var w = 0f
    private var h = 0f
    private var alphaPill = 0f
    private var alphaTarget = 0f
    private var bubbleScale = 0f
    private var holeCy = 0f
    private var holeH = 0f
    private var backdrop: Bitmap? = null
    private var backAt = 0L
    private var stale = false
    private var phase = 0f
    private var looping = false
    private var bannerAt = 0L
    private var swapAt = 0L
    private var tgtW = 0f
    private var tgtH = 0f
    private val node = RenderNode("islandContent")
    private var alphaAnim: ValueAnimator? = null
    private var bubbleAnim: ValueAnimator? = null
    private var glowAnim: ValueAnimator? = null
    private val hits = ArrayList<Hit>()
    private var pressedId = 0
    private var touchX = 0f
    private var touchY = 0f
    private var touchGlow = 0f
    private var press = 0f
    private var dragY = 0f
    private var dragTotal = 0f
    private var dragging = false

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bp = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(1.6f) })
    }
    private val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val titleP = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, 700, false); textSize = dp(16f); color = Color.WHITE
    }
    private val bodyP = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, 400, false); textSize = dp(14f); color = Color.argb(215, 255, 255, 255)
    }
    private val pop = OvershootInterpolator(2.2f)

    // springs: size morph, press squish, drag rubber-band
    private val wH = FloatValueHolder(0f)
    private val hH = FloatValueHolder(0f)
    private val pressH = FloatValueHolder(0f)
    private val dragH = FloatValueHolder(0f)
    private val sprW = SpringAnimation(wH).setSpring(SpringForce(0f).setStiffness(sp.getInt("mStiffW", 148).toFloat()).setDampingRatio(sp.getInt("mDamp", 82) / 100f))
    private val sprH = SpringAnimation(hH).setSpring(SpringForce(0f).setStiffness(sp.getInt("mStiffH", 160).toFloat()).setDampingRatio(sp.getInt("mDamp", 82) / 100f))
    private val sprP = SpringAnimation(pressH).setSpring(SpringForce(0f).setStiffness(850f).setDampingRatio(0.5f))
    private val sprD = SpringAnimation(dragH).setSpring(SpringForce(0f).setStiffness(240f).setDampingRatio(0.55f))

    init {
        sprW.addUpdateListener { _, v, _ -> w = min(v, width - dp(2f)); emitRect(); invalidate() }
        sprH.addUpdateListener { _, v, _ -> h = max(0f, v); emitRect(); invalidate() }
        sprH.addEndListener { _, _, _, _ -> if (!expanded) banner = null; invalidate() }
        sprP.addUpdateListener { _, v, _ -> press = v; invalidate() }
        sprD.addUpdateListener { _, v, _ -> dragY = v; invalidate() }
    }

    private val loop = object : Runnable {
        override fun run() {
            if (visibility != VISIBLE) { looping = false; return }
            phase = (SystemClock.uptimeMillis() % 1200L) / 1200f
            invalidate()
            postOnAnimation(this)
        }
    }

    private fun tick(kind: Int) {
        if (!sp.getBoolean("islandHaptics", true)) return
        performHapticFeedback(kind)
    }
    private fun confirmTick() =
        tick(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.KEYBOARD_TAP)

    private val gd = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            for (i in hits.indices.reversed()) {
                if (hits[i].r.contains(e.x, e.y)) { confirmTick(); hits[i].run(); return true }
            }
            cb?.onTap()
            return true
        }
        override fun onLongPress(e: MotionEvent) { tick(HapticFeedbackConstants.LONG_PRESS); cb?.onLong() }
        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            val t = e2.y - (e1?.y ?: e2.y)
            dragTotal = t; dragging = true
            sprP.animateToFinalPosition(0f)
            dragH.value = if (t < 0) t * 0.55f else dp(14f) * (1f - exp(-t / dp(70f)))
            dragY = dragH.value
            invalidate()
            return true
        }
        override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
            if (vy < -500f) cb?.onDismiss()
            return true
        }
    })

    // ---------- geometry ----------
    private fun cxPos() = width / 2f + pref("islandX", 0)
    private fun compSize() = Pair(max(dp(60f), pref("islandW", 160)), max(dp(24f), holeH + dp(10f) + pref("islandHAdj", 0)))
    private fun topY() = max(0f, holeCy - compSize().second / 2f + pref("islandY", 0))
    private fun expW() = max(dp(200f), min(pref("islandExpW", 376), width - dp(4f)))
    private val GRAY = 0xFF8E8E93.toInt()
    private val GREEN = 0xFF30D158.toInt()
    private val ORANGE = 0xFFF0A020.toInt()

    private var blItem: Item? = null
    private var blLay: StaticLayout? = null
    private fun bodyLay(m: Item): StaticLayout? {
        if (m.text.isEmpty()) return null
        if (blItem === m) return blLay
        val avail = max(dp(80f), expW() - dp(90f)).toInt()
        val l = StaticLayout.Builder.obtain(m.text, 0, m.text.length, bodyP, avail)
            .setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).build()
        blItem = m; blLay = l
        return l
    }

    private fun has(s: String, re: String) = Regex(re, RegexOption.IGNORE_CASE).containsMatchIn(s)

    private fun pills(m: Item): List<Pill> {
        val out = ArrayList<Pill>()
        if (m.reply != null) out.add(Pill("Reply") { cb?.onReply(m) })
        for (i in m.acts.indices) {
            if (out.size >= 3) break
            out.add(Pill(m.acts[i].title) { cb?.onAct(m, i) })
        }
        return out
    }

    private fun navIdx(m: Item): Int {
        for (i in m.acts.indices) if (has(m.acts[i].title, "end|exit|stop|cancel")) return i
        return if (m.acts.isNotEmpty()) 0 else -1
    }

    private fun hFor(m: Item, ch: Float): Float = when (m.kind) {
        Kind.MEDIA -> ch + dp(150f)
        Kind.MSG -> {
            val bl = (bodyLay(m)?.height ?: 0).toFloat()
            ch + dp(2f) + max(dp(46f), dp(24f) + bl) + (if (pills(m).isNotEmpty()) dp(46f) else 0f) + dp(16f)
        }
        Kind.CALL, Kind.TIMER -> dp(76f)
        Kind.SYS -> if (m.progress >= 0f) ch + dp(72f) else dp(64f)
        Kind.NAV -> ch + dp(2f) + dp(66f) + (if (navIdx(m) >= 0) dp(48f) else 0f) + dp(12f)
        else -> dp(58f)
    }

    private fun expSize(): Pair<Float, Float> {
        val b = banner
        val ch = compSize().second
        return Pair(expW(), if (b == null) ch + dp(60f) else max(hFor(b, ch), ch + dp(16f)))
    }

    private fun readCutout() {
        val r = rootWindowInsets?.displayCutout?.boundingRects?.firstOrNull { it.top <= 2 }
        if (r != null) { holeCy = r.exactCenterY(); holeH = r.height().toFloat() }
        else { holeCy = dp(16f); holeH = dp(22f) }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); readCutout() }
    override fun onSizeChanged(nw: Int, nh: Int, ow: Int, oh: Int) { super.onSizeChanged(nw, nh, ow, oh); readCutout() }
    override fun onDetachedFromWindow() {
        removeCallbacks(loop); looping = false
        sprW.cancel(); sprH.cancel(); sprP.cancel(); sprD.cancel()
        alphaAnim?.cancel(); bubbleAnim?.cancel(); glowAnim?.cancel()
        super.onDetachedFromWindow()
    }

    // ---------- state ----------
    private fun showWanted() = (expanded && banner != null) || live != null

    fun updateLive(a: Item?, b: Item?) {
        if (live != null && a != null && live?.key != a.key) swapAt = SystemClock.uptimeMillis()
        live = a
        if (b != null) bubbleItem = b
        bubbleTo(if (a != null && b != null) 1f else 0f)
        if (!expanded) apply() else invalidate()
    }
    fun expand(item: Item) { banner = item; expanded = true; bannerAt = SystemClock.uptimeMillis(); apply() }
    fun collapse() { expanded = false; apply() }
    fun swapBanner(i: Item) {
        if (banner?.key == i.key) { banner = i; if (expanded) apply() else invalidate() }
    }
    private fun applySpringPrefs() {
        val d = sp.getInt("mDamp", 82) / 100f
        sprW.spring.setStiffness(sp.getInt("mStiffW", 148).toFloat()).setDampingRatio(d)
        sprH.spring.setStiffness(sp.getInt("mStiffH", 160).toFloat()).setDampingRatio(d)
    }
    fun reconfigure() { applySpringPrefs(); blItem = null; if (visibility == VISIBLE) apply(); invalidate() }

    fun setBackdrop(b: Bitmap?) {
        val old = backdrop
        backdrop = b; backAt = SystemClock.uptimeMillis(); stale = false
        if (old != null && old !== b) old.recycle()
    }
    fun markStale() { if (visibility == VISIBLE) stale = true }

    private fun apply() {
        val c0 = compSize()
        if (showWanted()) {
            if (visibility != VISIBLE) {
                w = c0.first * 0.5f; h = c0.second
                wH.value = w; hH.value = h
                visibility = VISIBLE
                cb?.onShown(true)
                if (!looping) { looping = true; postOnAnimation(loop) }
            }
            fadeTo(1f)
            val tgt = if (expanded && banner != null) expSize() else c0
            tgtW = tgt.first; tgtH = tgt.second
            sprW.animateToFinalPosition(tgt.first)
            sprH.animateToFinalPosition(tgt.second)
        } else {
            if (visibility != VISIBLE) return
            fadeTo(0f)
            tgtW = c0.first * 0.5f; tgtH = c0.second
            sprW.animateToFinalPosition(c0.first * 0.5f)
            sprH.animateToFinalPosition(c0.second)
        }
    }

    private fun fadeTo(a: Float) {
        if (alphaTarget == a) return
        alphaTarget = a
        alphaAnim?.cancel()
        alphaAnim = ValueAnimator.ofFloat(alphaPill, a).apply {
            duration = if (a > alphaPill) 160L else 240L
            addUpdateListener { alphaPill = it.animatedValue as Float; invalidate() }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(an: Animator) { cancelled = true }
                override fun onAnimationEnd(an: Animator) {
                    if (cancelled || alphaTarget != 0f || showWanted()) return
                    sprW.cancel(); sprH.cancel()
                    visibility = INVISIBLE
                    banner = null
                    cb?.onRect(null)
                    cb?.onShown(false)
                }
            })
            start()
        }
    }

    private fun bubbleTo(t: Float) {
        bubbleAnim?.cancel()
        bubbleAnim = ValueAnimator.ofFloat(bubbleScale, t).apply {
            duration = 360L
            interpolator = OvershootInterpolator(1.4f)
            addUpdateListener { bubbleScale = max(0f, it.animatedValue as Float); emitRect(); invalidate() }
            start()
        }
    }

    private fun glowTo(t: Float) {
        glowAnim?.cancel()
        glowAnim = ValueAnimator.ofFloat(touchGlow, t).apply {
            duration = if (t > touchGlow) 120L else 320L
            addUpdateListener { touchGlow = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    private fun emitRect() {
        if (visibility != VISIBLE) return
        val t = topY()
        val cx = cxPos()
        var right = cx + w / 2f
        if (bubbleScale > 0.05f && !expanded && bubbleItem != null) right += dp(6f) + compSize().second * min(1f, bubbleScale)
        cb?.onRect(RectF(cx - w / 2f, t, right, t + h))
    }

    // ---------- helpers ----------
    private fun stage(delay: Long, dur: Long = 340L): Float =
        ((SystemClock.uptimeMillis() - bannerAt - delay).toFloat() / dur).coerceIn(0f, 1f)
    private fun ease(x: Float) = 1f - (1f - x) * (1f - x) * (1f - x)

    private fun accent(i: Item) = if (Color.luminance(i.color) < 0.2f) Color.WHITE else i.color
    private fun playing(m: Item) = m.mc?.playbackState?.state?.let { it == PlaybackState.STATE_PLAYING } ?: m.playing

    private fun timerText(m: Item): String {
        if (!m.chrono) return m.text.take(9)
        val now = System.currentTimeMillis()
        val ms = if (m.countDown) max(0L, m.whenMs - now) else max(0L, now - m.whenMs)
        return fmt(ms, true)
    }
    private fun fmt(ms: Long, hours: Boolean): String {
        val t = ms / 1000
        val hh = t / 3600; val mm = (t % 3600) / 60; val ss = t % 60
        return if (hours && hh > 0) String.format("%d:%02d:%02d", hh, mm, ss) else String.format("%d:%02d", t / 60, ss)
    }
    private fun mediaPos(m: Item): Pair<Long, Long>? {
        val mc = m.mc ?: return null
        val dur = mc.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        val st = mc.playbackState ?: return null
        if (dur <= 0L) return null
        var pos = st.position
        if (st.state == PlaybackState.STATE_PLAYING) pos += ((SystemClock.elapsedRealtime() - st.lastPositionUpdateTime) * st.playbackSpeed).toLong()
        return Pair(pos.coerceIn(0L, dur), dur)
    }

    private fun circle(c: Canvas, bmp: Bitmap?, cx: Float, cy: Float, r: Float, fallback: Int) {
        p.style = Paint.Style.FILL
        if (bmp == null) { p.color = fallback; c.drawCircle(cx, cy, r, p); return }
        val sc = 2f * r / min(bmp.width, bmp.height).toFloat()
        val m = Matrix()
        m.setScale(sc, sc)
        m.postTranslate(cx - bmp.width * sc / 2f, cy - bmp.height * sc / 2f)
        val sh = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        sh.setLocalMatrix(m)
        p.shader = sh
        c.drawCircle(cx, cy, r, p)
        p.shader = null
    }

    private fun roundImg(c: Canvas, bmp: Bitmap, r: RectF, rad: Float) {
        val sc = max(r.width() / bmp.width, r.height() / bmp.height)
        val m = Matrix()
        m.setScale(sc, sc)
        m.postTranslate(r.centerX() - bmp.width * sc / 2f, r.centerY() - bmp.height * sc / 2f)
        val sh = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        sh.setLocalMatrix(m)
        p.style = Paint.Style.FILL
        p.shader = sh
        c.drawRoundRect(r, rad, rad, p)
        p.shader = null
    }

    private fun eq(c: Canvas, right: Float, cy: Float, on: Boolean, col: Int) {
        p.style = Paint.Style.FILL
        p.color = col
        val bw = dp(2.6f); val g = dp(2f)
        for (i in 0..3) {
            val hh = if (on) dp(4f) + dp(11f) * abs(sin(2f * Math.PI.toFloat() * phase * (i + 1) + i)) else dp(4f)
            val x = right - (4 - i) * (bw + g) + g
            c.drawRoundRect(x, cy - hh / 2f, x + bw, cy + hh / 2f, bw / 2f, bw / 2f, p)
        }
    }

    private fun ring(c: Canvas, cx: Float, cy: Float, r: Float, prog: Float, col: Int) {
        p.style = Paint.Style.STROKE
        p.strokeWidth = dp(2.4f)
        p.strokeCap = Paint.Cap.ROUND
        val rc = RectF(cx - r, cy - r, cx + r, cy + r)
        p.color = Color.argb(70, 255, 255, 255)
        c.drawOval(rc, p)
        p.color = col
        if (prog >= 0f) c.drawArc(rc, -90f, 360f * prog, false, p) else c.drawArc(rc, phase * 360f, 100f, false, p)
        p.strokeCap = Paint.Cap.BUTT
        p.style = Paint.Style.FILL
    }

    // ---------- drawing ----------
    private fun drawGlass(c: Canvas, rect: RectF, r: Float, glowCol: Int = 0, glowA: Float = 0f, touch: Float = 0f) {
        val solid = (sp.getString("islandStyle", "solid") ?: "solid") == "solid"
        p.style = Paint.Style.FILL
        if (solid) {   // Dynamic-Motion look: pure black + hairline stroke
            p.color = Color.BLACK
            c.drawRoundRect(rect, r, r, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = dp(sp.getInt("islandStroke", 10) / 10f)
            p.color = 0xFF3B3B40.toInt()
            c.drawRoundRect(rect, r, r, p)
        } else {
        for (i in 1..3) {
            p.color = Color.argb(14, 0, 0, 0)
            val g = dp(i * 3f)
            c.drawRoundRect(RectF(rect).apply { inset(-g, -g) }, r + g, r + g, p)
        }
        c.save()
        c.clipPath(Path().apply { addRoundRect(rect, r, r, Path.Direction.CW) })
        val bd = backdrop
        if (bd != null && !stale && SystemClock.uptimeMillis() - backAt < 20000L) {
            c.drawBitmap(bd, null, RectF(0f, 0f, width.toFloat(), height.toFloat()), bp)
        }
        val glass = sp.getInt("glass", 55)
        p.color = Color.argb((255 * glass / 100f).toInt(), 10, 10, 14)
        c.drawRect(rect, p)
        p.shader = LinearGradient(0f, rect.top, 0f, rect.bottom,
            intArrayOf(Color.argb(60, 255, 255, 255), Color.argb(0, 255, 255, 255), Color.argb(45, 0, 0, 0)),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(rect, p)
        p.shader = RadialGradient(rect.left + rect.width() * 0.28f, rect.top + rect.height() * 0.12f,
            max(1f, rect.width() * 0.45f), Color.argb(70, 255, 255, 255), Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP)
        c.drawRect(rect, p)
        if (touch > 0.01f) {   // light follows your finger across the glass
            p.shader = RadialGradient(touchX, touchY, dp(120f), Color.argb((80 * touch).toInt(), 255, 255, 255),
                Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP)
            c.drawRect(rect, p)
        }
        p.shader = null
        c.restore()
        p.style = Paint.Style.STROKE
        p.strokeWidth = dp(1.1f)
        p.shader = LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(Color.argb(170, 255, 255, 255), Color.argb(20, 255, 255, 255), Color.argb(90, 255, 255, 255)),
            null, Shader.TileMode.CLAMP)
        c.drawRoundRect(rect, r, r, p)
        p.shader = null
        }
        if (glowA > 0.01f) {   // coloured halo (arrival pulse / live-activity breathing)
            for (k in 1..3) {
                p.strokeWidth = dp(k * 2.4f)
                p.color = Color.argb((glowA * 120f / k).toInt().coerceIn(0, 255), Color.red(glowCol), Color.green(glowCol), Color.blue(glowCol))
                c.drawRoundRect(rect, r, r, p)
            }
        }
        p.style = Paint.Style.FILL
    }

    override fun onDraw(c: Canvas) {
        hits.clear()
        if (alphaPill <= 0.01f || w <= 0f) return
        val cx = cxPos()
        val ch = compSize().second
        val top = topY()
        val rect = RectF(cx - w / 2f, top, cx + w / 2f, top + h)
        val r = min(h / 2f, dp(34f))
        val expH = expSize().second
        val t = ((h - ch) / max(1f, expH - ch)).coerceIn(0f, 1f)
        val lv = live
        val bn = banner

        // glow: arrival pulse for banners, slow breathing for calls / playing music
        var glowCol = 0
        var glowA = 0f
        if (bn != null && expanded) {
            val age = (SystemClock.uptimeMillis() - bannerAt) / 900f
            if (age < 1f) { glowA = (1f - age) * 1f; glowCol = accent(bn) }
        } else if (lv != null && t < 0.3f) {
            if (lv.kind == Kind.CALL) { glowA = 0.25f + 0.2f * sin(2f * Math.PI.toFloat() * phase); glowCol = 0xFF30D158.toInt() }
            else if (lv.kind == Kind.MEDIA && playing(lv)) { glowA = 0.2f + 0.15f * sin(2f * Math.PI.toFloat() * phase); glowCol = accent(lv) }
        }

        c.save()
        c.translate(0f, dragY)
        val sc = 1f - 0.04f * press
        c.scale(sc, sc, cx, top + h / 2f)
        val outer = c.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), (255 * alphaPill).toInt())
        drawGlass(c, rect, r, glowCol, glowA, touchGlow)

        val blur = blurAmount()
        if (blur > 0.4f && c.isHardwareAccelerated) {
            node.setPosition(0, 0, width, height)
            val rc = node.beginRecording()
            drawContents(rc, rect, ch, t, lv, bn)
            node.endRecording()
            node.setRenderEffect(RenderEffect.createBlurEffect(blur, blur * 0.35f, Shader.TileMode.DECAL))
            c.drawRenderNode(node)
        } else drawContents(c, rect, ch, t, lv, bn)

        // second live activity = little bubble next to the pill
        val bi = bubbleItem
        if (bi != null && bubbleScale > 0.01f && t < 0.9f) {
            val bd = ch * bubbleScale
            val bx = rect.right + dp(6f) + bd / 2f
            val br = RectF(bx - bd / 2f, top + (ch - bd) / 2f, bx + bd / 2f, top + (ch + bd) / 2f)
            val s = c.saveLayerAlpha(br.left - dp(14f), br.top - dp(14f), br.right + dp(14f), br.bottom + dp(14f), ((1f - t) * 255).toInt())
            drawGlass(c, br, bd / 2f)
            circle(c, bi.art ?: bi.icon, br.centerX(), br.centerY(), bd * 0.3f, accent(bi))
            if (bi.kind == Kind.PROGRESS || bi.kind == Kind.NAV || bi.kind == Kind.RIDE) {
                ring(c, br.centerX(), br.centerY(), bd * 0.42f, bi.progress, accent(bi))
            }
            c.restoreToCount(s)
            if (bubbleScale > 0.6f) hits.add(Hit(20, br) { cb?.onOpen(bi) })
        }
        c.restoreToCount(outer)
        c.restore()
    }

    private fun blurAmount(): Float {
        val mx = sp.getInt("mBlur", 10) * dn
        if (mx <= 0f) return 0f
        val d = abs(w - tgtW) / max(1f, tgtW) + abs(h - tgtH) / max(1f, tgtH)
        val swap = 1f - ((SystemClock.uptimeMillis() - swapAt) / 380f).coerceIn(0f, 1f)
        return mx * min(1f, d * 1.6f + swap)
    }

    private fun drawContents(c: Canvas, rect: RectF, ch: Float, t: Float, lv: Item?, bn: Item?) {
        if (lv != null && t < 0.99f) {
            val sw = ((SystemClock.uptimeMillis() - swapAt) / 380f).coerceIn(0f, 1f)
            val a = (1f - t) * (0.25f + 0.75f * ease(sw))
            val s = c.saveLayerAlpha(rect, (a * 255).toInt())
            drawCompact(c, rect, lv, ch)
            c.restoreToCount(s)
        }
        if (bn != null && t > 0.05f) {
            val s = c.saveLayerAlpha(rect, (t * t * 255).toInt())
            drawExpanded(c, rect, bn, ch, t > 0.7f)
            c.restoreToCount(s)
        }
    }

    // ---------- text + glyph helpers ----------
    private fun txtC(c: Canvas, s: String, x: Float, cy: Float, size: Float, weight: Int, color: Int,
                     align: Paint.Align = Paint.Align.LEFT, maxW: Float = 0f) {
        tp.typeface = Typeface.create(Typeface.DEFAULT, weight, false)
        tp.textSize = dp(size); tp.color = color; tp.textAlign = align
        val fm = tp.fontMetrics
        val out = if (maxW > 0f) TextUtils.ellipsize(s, tp, maxW, TextUtils.TruncateAt.END).toString() else s
        c.drawText(out, x, cy - (fm.ascent + fm.descent) / 2f, tp)
        tp.textAlign = Paint.Align.LEFT
    }

    private fun gPause(c: Canvas, x: Float, y: Float, s: Float, col: Int) {
        p.style = Paint.Style.FILL; p.color = col
        c.drawRoundRect(x - s * 0.6f, y - s * 0.8f, x - s * 0.15f, y + s * 0.8f, s * 0.12f, s * 0.12f, p)
        c.drawRoundRect(x + s * 0.15f, y - s * 0.8f, x + s * 0.6f, y + s * 0.8f, s * 0.12f, s * 0.12f, p)
    }
    private fun gTri(c: Canvas, x: Float, y: Float, s: Float, dir: Int, col: Int) {
        p.style = Paint.Style.FILL_AND_STROKE; p.color = col; p.strokeWidth = s * 0.25f; p.strokeJoin = Paint.Join.ROUND
        val path = Path()
        path.moveTo(x - dir * s * 0.7f, y - s); path.lineTo(x + dir * s * 0.9f, y); path.lineTo(x - dir * s * 0.7f, y + s); path.close()
        c.drawPath(path, p)
        p.style = Paint.Style.FILL; p.strokeJoin = Paint.Join.MITER
    }
    private fun gClose(c: Canvas, x: Float, y: Float, s: Float, col: Int) {
        p.style = Paint.Style.STROKE; p.color = col; p.strokeWidth = s * 0.22f; p.strokeCap = Paint.Cap.ROUND
        c.drawLine(x - s * 0.55f, y - s * 0.55f, x + s * 0.55f, y + s * 0.55f, p)
        c.drawLine(x + s * 0.55f, y - s * 0.55f, x - s * 0.55f, y + s * 0.55f, p)
        p.style = Paint.Style.FILL; p.strokeCap = Paint.Cap.BUTT
    }
    private fun gPhone(c: Canvas, x: Float, y: Float, s: Float, col: Int) {
        p.style = Paint.Style.FILL; p.color = col
        c.drawRoundRect(x - s * 0.95f, y - s * 0.22f, x + s * 0.95f, y + s * 0.22f, s * 0.22f, s * 0.22f, p)
        c.drawCircle(x - s * 0.78f, y + s * 0.2f, s * 0.3f, p)
        c.drawCircle(x + s * 0.78f, y + s * 0.2f, s * 0.3f, p)
    }
    private fun gMic(c: Canvas, x: Float, y: Float, s: Float, col: Int) {
        p.style = Paint.Style.FILL; p.color = col
        c.drawRoundRect(x - s * 0.25f, y - s * 0.8f, x + s * 0.25f, y + s * 0.15f, s * 0.25f, s * 0.25f, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = s * 0.14f; p.strokeCap = Paint.Cap.ROUND
        c.drawArc(RectF(x - s * 0.5f, y - s * 0.45f, x + s * 0.5f, y + s * 0.45f), 20f, 140f, false, p)
        c.drawLine(x, y + s * 0.45f, x, y + s * 0.8f, p)
        p.style = Paint.Style.FILL; p.strokeCap = Paint.Cap.BUTT
    }
    private fun gSpk(c: Canvas, x: Float, y: Float, s: Float, col: Int) {
        p.style = Paint.Style.FILL; p.color = col
        val path = Path()
        path.moveTo(x - s * 0.7f, y - s * 0.25f); path.lineTo(x - s * 0.3f, y - s * 0.25f); path.lineTo(x + s * 0.15f, y - s * 0.7f)
        path.lineTo(x + s * 0.15f, y + s * 0.7f); path.lineTo(x - s * 0.3f, y + s * 0.25f); path.lineTo(x - s * 0.7f, y + s * 0.25f); path.close()
        c.drawPath(path, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = s * 0.14f; p.strokeCap = Paint.Cap.ROUND
        c.drawArc(RectF(x - s * 0.1f, y - s * 0.5f, x + s * 0.7f, y + s * 0.5f), -50f, 100f, false, p)
        p.style = Paint.Style.FILL; p.strokeCap = Paint.Cap.BUTT
    }
    private fun gArrow(c: Canvas, x: Float, y: Float, s: Float, col: Int) {
        p.style = Paint.Style.FILL; p.color = col
        val path = Path()
        path.moveTo(x, y - s); path.lineTo(x + s * 0.8f, y + s * 0.9f); path.lineTo(x, y + s * 0.45f); path.lineTo(x - s * 0.8f, y + s * 0.9f); path.close()
        c.drawPath(path, p)
    }
    private fun gBatt(c: Canvas, cx: Float, cy: Float, w: Float, hh: Float, frac: Float, col: Int) {
        p.style = Paint.Style.FILL
        p.color = Color.argb(70, Color.red(col), Color.green(col), Color.blue(col))
        c.drawRoundRect(cx - w / 2f, cy - hh / 2f, cx + w / 2f, cy + hh / 2f, hh * 0.3f, hh * 0.3f, p)
        p.color = col
        c.drawRoundRect(cx - w / 2f, cy - hh / 2f, cx - w / 2f + w * frac.coerceIn(0.05f, 1f), cy + hh / 2f, hh * 0.3f, hh * 0.3f, p)
        c.drawRoundRect(cx + w / 2f + dp(1.5f), cy - hh * 0.2f, cx + w / 2f + dp(3f), cy + hh * 0.2f, dp(1f), dp(1f), p)
    }

    private fun cbtn(c: Canvas, id: Int, cx: Float, cy: Float, r: Float, bg: Int, active: Boolean, run: (() -> Unit)?, glyph: () -> Unit) {
        val pr = pressedId == id
        c.save()
        if (pr) c.scale(0.9f, 0.9f, cx, cy)
        p.style = Paint.Style.FILL; p.color = bg
        c.drawCircle(cx, cy, r, p)
        if (pr) { p.color = Color.argb(45, 255, 255, 255); c.drawCircle(cx, cy, r, p) }
        glyph()
        c.restore()
        if (active && run != null) hits.add(Hit(id, RectF(cx - r - dp(4f), cy - r - dp(4f), cx + r + dp(4f), cy + r + dp(4f)), run))
    }

    private fun pill(c: Canvas, id: Int, rc: RectF, label: String, bg: Int, fg: Int, active: Boolean, run: () -> Unit) {
        val pr = pressedId == id
        c.save()
        if (pr) c.scale(0.97f, 0.97f, rc.centerX(), rc.centerY())
        p.style = Paint.Style.FILL; p.color = bg
        c.drawRoundRect(rc, rc.height() / 2f, rc.height() / 2f, p)
        if (pr) { p.color = Color.argb(40, 255, 255, 255); c.drawRoundRect(rc, rc.height() / 2f, rc.height() / 2f, p) }
        txtC(c, label, rc.centerX(), rc.centerY(), 14f, 500, fg, Paint.Align.CENTER, rc.width() - dp(12f))
        c.restore()
        if (active) hits.add(Hit(id, rc, run))
    }

    private var gcItem: Item? = null
    private var gcVal = 0xFF555560.toInt()
    private fun glowColor(m: Item): Int {
        if (gcItem === m) return gcVal
        gcItem = m
        val a = m.art
        gcVal = try { if (a != null) Bitmap.createScaledBitmap(a, 1, 1, true).getPixel(0, 0) else 0xFF555560.toInt() } catch (_: Exception) { 0xFF555560.toInt() }
        return gcVal
    }

    // ---------- compact layouts ----------
    private fun drawCompact(c: Canvas, rect: RectF, m: Item, ch: Float) {
        val cy = rect.top + ch / 2f
        val lx = rect.left + dp(10f)
        val rx = rect.right - dp(12f)
        val ic = min(dp(13f), ch * 0.38f)
        when (m.kind) {
            Kind.MEDIA -> {
                val a = m.art ?: m.icon
                if (a != null) roundImg(c, a, RectF(lx, cy - ic, lx + ic * 2, cy + ic), dp(7f)) else circle(c, null, lx + ic, cy, ic, accent(m))
                eq(c, rx, cy, playing(m), 0xFFB0B0B8.toInt())
            }
            Kind.CALL -> {
                gPhone(c, lx + dp(10f), cy, dp(8f), GREEN)
                txtC(c, timerText(m), lx + dp(26f), cy, 16f, 600, GREEN)
                eq(c, rx, cy, true, GREEN)
            }
            Kind.TIMER -> {
                p.style = Paint.Style.STROKE; p.strokeWidth = dp(2.4f); p.color = ORANGE
                c.drawCircle(lx + dp(11f), cy, dp(9f), p)
                c.drawLine(lx + dp(11f), cy, lx + dp(9f), cy - dp(5f), p)
                p.style = Paint.Style.FILL
                txtC(c, timerText(m), rx, cy, 18f, 300, ORANGE, Paint.Align.RIGHT)
            }
            Kind.NAV -> {
                gArrow(c, lx + dp(10f), cy, dp(9f), Color.WHITE)
                txtC(c, m.title.take(9), rx, cy, 16f, 600, Color.WHITE, Paint.Align.RIGHT)
            }
            Kind.MSG, Kind.SYS -> {
                circle(c, m.art ?: m.icon, lx + ic, cy, ic, accent(m))
                p.style = Paint.Style.FILL; p.color = Color.WHITE
                c.drawRoundRect(rx - dp(14f), cy - dp(4f), rx, cy + dp(4f), dp(4f), dp(4f), p)
            }
            else -> {
                circle(c, m.art ?: m.icon, lx + ic, cy, ic, accent(m))
                ring(c, rx - dp(9f), cy, dp(9f), m.progress, accent(m))
            }
        }
    }

    // ---------- expanded layouts ----------
    private fun drawExpanded(c: Canvas, rect: RectF, m: Item, ch: Float, active: Boolean) {
        when (m.kind) {
            Kind.MEDIA -> expMedia(c, rect, m, ch, active)
            Kind.MSG -> expMsg(c, rect, m, ch, active)
            Kind.CALL -> expCall(c, rect, m, active)
            Kind.TIMER -> expTimer(c, rect, m, active)
            Kind.SYS -> expSys(c, rect, m, ch)
            Kind.NAV -> expNav(c, rect, m, ch, active)
            else -> expDl(c, rect, m)
        }
    }

    private fun expMedia(c: Canvas, rect: RectF, m: Item, ch: Float, active: Boolean) {
        val L = rect.left + dp(16f); val R = rect.right - dp(16f)
        val y0 = rect.top + ch + dp(2f)
        val gc = glowColor(m)
        val r = min(rect.height() / 2f, dp(34f))
        c.save()
        c.clipPath(Path().apply { addRoundRect(rect, r, r, Path.Direction.CW) })
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(rect.centerX(), rect.bottom + dp(10f), max(1f, rect.width() * 0.6f),
            Color.argb(150, Color.red(gc), Color.green(gc), Color.blue(gc)), Color.argb(0, Color.red(gc), Color.green(gc), Color.blue(gc)), Shader.TileMode.CLAMP)
        c.drawRect(rect, p)
        p.shader = null
        c.restore()
        val a = m.art ?: m.icon
        val ar = RectF(L, y0, L + dp(56f), y0 + dp(56f))
        if (a != null) roundImg(c, a, ar, dp(14f)) else { p.color = accent(m); c.drawRoundRect(ar, dp(14f), dp(14f), p) }
        val tx = L + dp(70f)
        val avail = R - tx - dp(36f)
        txtC(c, m.title, tx, y0 + dp(16f), 17f, 600, Color.WHITE, Paint.Align.LEFT, avail)
        txtC(c, m.text, tx, y0 + dp(40f), 15f, 500, GRAY, Paint.Align.LEFT, avail)
        eq(c, R, y0 + dp(16f), playing(m), GRAY)
        val mp = mediaPos(m)
        val yb = y0 + dp(78f)
        txtC(c, fmt(mp?.first ?: 0L, false), L, yb, 12f, 400, 0xFF9A9AA0.toInt())
        val bl = L + dp(40f); val br = R - dp(44f)
        p.style = Paint.Style.FILL; p.color = 0xFF4A4A4E.toInt()
        c.drawRoundRect(bl, yb - dp(4f), br, yb + dp(4f), dp(4f), dp(4f), p)
        val frac = if (mp != null) mp.first.toFloat() / mp.second else 0f
        p.color = 0xFFD8D8DC.toInt()
        c.drawRoundRect(bl, yb - dp(4f), bl + (br - bl) * frac, yb + dp(4f), dp(4f), dp(4f), p)
        txtC(c, "-" + fmt((mp?.second ?: 0L) - (mp?.first ?: 0L), false), R, yb, 12f, 400, 0xFF9A9AA0.toInt(), Paint.Align.RIGHT)
        val cy = y0 + dp(112f)
        for (k in 0..2) {
            val x = rect.centerX() + (k - 1) * dp(70f)
            val pr = pressedId == k + 1
            c.save()
            if (pr) { c.scale(0.88f, 0.88f, x, cy); p.style = Paint.Style.FILL; p.color = Color.argb(50, 255, 255, 255); c.drawCircle(x, cy, dp(24f), p) }
            when (k) {
                0 -> { gTri(c, x - dp(7f), cy, dp(9f), -1, Color.WHITE); gTri(c, x + dp(7f), cy, dp(9f), -1, Color.WHITE) }
                2 -> { gTri(c, x - dp(7f), cy, dp(9f), 1, Color.WHITE); gTri(c, x + dp(7f), cy, dp(9f), 1, Color.WHITE) }
                else -> if (playing(m)) gPause(c, x, cy, dp(14f), Color.WHITE) else gTri(c, x, cy, dp(13f), 1, Color.WHITE)
            }
            c.restore()
            if (active) { val kk = k; hits.add(Hit(k + 1, RectF(x - dp(28f), cy - dp(26f), x + dp(28f), cy + dp(26f))) { cb?.onMedia(m, kk) }) }
        }
    }

    private fun expMsg(c: Canvas, rect: RectF, m: Item, ch: Float, active: Boolean) {
        val L = rect.left + dp(16f); val R = rect.right - dp(16f)
        val hcy = rect.top + ch / 2f
        circle(c, m.icon, L + dp(8f), hcy, dp(8f), accent(m))
        val cxp = rect.centerX()
        txtC(c, m.label, L + dp(22f), hcy, 12f, 500, Color.argb(200, 255, 255, 255), Paint.Align.LEFT, max(dp(20f), cxp - dp(28f) - (L + dp(22f))))
        txtC(c, "now", R, hcy, 12f, 400, Color.argb(150, 255, 255, 255), Paint.Align.RIGHT)
        val y0 = rect.top + ch + dp(2f)
        val ax = L + dp(23f); val ay = y0 + dp(23f)
        val sc = 0.45f + 0.55f * pop.getInterpolation(stage(40L, 420L))
        c.save(); c.scale(sc, sc, ax, ay)
        circle(c, m.art ?: m.icon, ax, ay, dp(23f), accent(m))
        if (m.art != null && m.icon != null) circle(c, m.icon, ax + dp(16f), ay + dp(16f), dp(10f), accent(m))
        c.restore()
        val tx = L + dp(58f)
        txtC(c, m.title.ifEmpty { m.label }, tx, y0 + dp(10f), 17f, 700, Color.WHITE, Paint.Align.LEFT, R - tx)
        val bl = bodyLay(m)
        if (bl != null) { c.save(); c.translate(tx, y0 + dp(24f)); bl.draw(c); c.restore() }
        val pl = pills(m)
        if (pl.isNotEmpty()) {
            val py = y0 + max(dp(46f), dp(24f) + (bl?.height ?: 0)) + dp(10f)
            val gp = dp(8f)
            val w = (R - tx - gp * (pl.size - 1)) / pl.size
            for (i in pl.indices) {
                val rc = RectF(tx + i * (w + gp), py, tx + i * (w + gp) + w, py + dp(34f))
                pill(c, 20 + i, rc, pl[i].label, 0xFF1C1C1E.toInt(), Color.WHITE, active, pl[i].run)
            }
        }
    }

    private fun expCall(c: Canvas, rect: RectF, m: Item, active: Boolean) {
        val L = rect.left + dp(16f); val R = rect.right - dp(16f)
        val cy = rect.top + rect.height() / 2f
        circle(c, m.art ?: m.icon, L + dp(24f), cy, dp(24f), 0xFF19B49A.toInt())
        val tx = L + dp(60f)
        val ac = m.acts.take(3)
        val avail = R - tx - ac.size * dp(48f)
        txtC(c, m.title.ifEmpty { m.label }, tx, cy - dp(11f), 17f, 700, Color.WHITE, Paint.Align.LEFT, avail)
        txtC(c, timerText(m) + " \u2022 " + m.label, tx, cy + dp(12f), 14f, 400, GREEN, Paint.Align.LEFT, avail)
        for (i in ac.indices) {
            val cx = R - dp(20f) - (ac.size - 1 - i) * dp(48f)
            val t = ac[i].title
            val red = has(t, "end|hang|decline|reject")
            val idx = i
            cbtn(c, 30 + i, cx, cy, dp(20f), if (red) 0xFFFF453A.toInt() else 0xFF3A3A3C.toInt(), active, { cb?.onAct(m, idx) }) {
                when {
                    red -> gPhone(c, cx, cy, dp(9f), Color.WHITE)
                    has(t, "speaker") -> gSpk(c, cx, cy, dp(10f), Color.WHITE)
                    has(t, "mute|mic") -> gMic(c, cx, cy, dp(10f), Color.WHITE)
                    else -> txtC(c, t.take(1).uppercase(), cx, cy, 14f, 600, Color.WHITE, Paint.Align.CENTER)
                }
            }
        }
    }

    private fun expTimer(c: Canvas, rect: RectF, m: Item, active: Boolean) {
        val L = rect.left + dp(16f); val R = rect.right - dp(18f)
        val cy = rect.top + rect.height() / 2f
        val a0 = m.acts.getOrNull(0); val a1 = m.acts.getOrNull(1)
        cbtn(c, 30, L + dp(24f), cy, dp(24f), 0xFF5A3A0C.toInt(), active && a0 != null, { cb?.onAct(m, 0) }) { gPause(c, L + dp(24f), cy, dp(11f), ORANGE) }
        cbtn(c, 31, L + dp(80f), cy, dp(24f), 0xFF3A3A3C.toInt(), active && a1 != null, { cb?.onAct(m, 1) }) { gClose(c, L + dp(80f), cy, dp(11f), Color.WHITE) }
        val ts = timerText(m)
        tp.typeface = Typeface.create(Typeface.DEFAULT, 300, false); tp.textSize = dp(40f)
        val bw = tp.measureText(ts)
        txtC(c, ts, R, cy, 40f, 300, ORANGE, Paint.Align.RIGHT)
        txtC(c, m.title.ifEmpty { "Timer" }, R - bw - dp(8f), cy + dp(8f), 15f, 500, ORANGE, Paint.Align.RIGHT, dp(90f))
    }

    private fun expSys(c: Canvas, rect: RectF, m: Item, ch: Float) {
        val L = rect.left + dp(16f)
        if (m.progress >= 0f) {
            val cx = rect.centerX()
            val col = if (m.color == Sys.RED) m.color else 0xFF6EF0A6.toInt()
            gBatt(c, cx, rect.top + ch / 2f, dp(34f), dp(18f), m.progress, col)
            txtC(c, ((m.progress * 100).toInt()).toString() + "%", cx, rect.top + ch + dp(24f), 38f, 700, col, Paint.Align.CENTER)
            txtC(c, m.title, cx, rect.top + ch + dp(56f), 15f, 400, GRAY, Paint.Align.CENTER)
        } else {
            val cy = rect.top + rect.height() / 2f
            circle(c, m.icon, L + dp(18f), cy, dp(18f), accent(m))
            val tx = L + dp(46f)
            val avail = rect.right - dp(16f) - tx
            txtC(c, m.title, tx, cy - (if (m.text.isNotEmpty()) dp(9f) else 0f), 16f, 700, Color.WHITE, Paint.Align.LEFT, avail)
            if (m.text.isNotEmpty()) txtC(c, m.text, tx, cy + dp(11f), 14f, 400, GRAY, Paint.Align.LEFT, avail)
        }
    }

    private fun expNav(c: Canvas, rect: RectF, m: Item, ch: Float, active: Boolean) {
        val L = rect.left + dp(18f); val R = rect.right - dp(18f)
        val y0 = rect.top + ch + dp(2f)
        gArrow(c, L + dp(14f), y0 + dp(22f), dp(15f), Color.WHITE)
        val tx = L + dp(44f)
        txtC(c, m.title, tx, y0 + dp(18f), 30f, 700, Color.WHITE, Paint.Align.LEFT, R - tx)
        if (m.text.isNotEmpty()) txtC(c, m.text, tx, y0 + dp(46f), 16f, 400, GRAY, Paint.Align.LEFT, R - tx)
        val idx = navIdx(m)
        if (idx >= 0) {
            val rc = RectF(L, y0 + dp(66f), R, y0 + dp(100f))
            pill(c, 40, rc, m.acts[idx].title, 0xFF2A0808.toInt(), 0xFFFF453A.toInt(), active) { cb?.onAct(m, idx) }
        }
    }

    private fun expDl(c: Canvas, rect: RectF, m: Item) {
        val L = rect.left + dp(14f); val R = rect.right - dp(14f)
        val cy = rect.top + rect.height() / 2f
        circle(c, m.art ?: m.icon, L + dp(17f), cy, dp(17f), accent(m))
        val tx = L + dp(44f)
        val avail = R - tx - dp(40f)
        txtC(c, m.text, tx, cy - dp(9f), 11f, 400, GRAY, Paint.Align.LEFT, avail)
        txtC(c, m.title.ifEmpty { m.label }, tx, cy + dp(8f), 14f, 500, Color.WHITE, Paint.Align.LEFT, avail)
        val rcx = R - dp(15f)
        ring(c, rcx, cy, dp(14f), m.progress, accent(m))
        if (m.progress >= 0f) txtC(c, (m.progress * 100).toInt().toString(), rcx, cy, 11f, 600, accent(m), Paint.Align.CENTER)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (visibility != VISIBLE) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchX = e.x; touchY = e.y; dragging = false; dragTotal = 0f
                pressedId = hits.lastOrNull { it.r.contains(e.x, e.y) }?.id ?: 0
                if (pressedId == 0) sprP.animateToFinalPosition(1f)
                sprD.cancel()
                glowTo(1f)
                tick(HapticFeedbackConstants.CLOCK_TICK)
                cb?.onTouch(true)
            }
            MotionEvent.ACTION_MOVE -> { touchX = e.x; touchY = e.y; invalidate() }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                pressedId = 0
                sprP.animateToFinalPosition(0f)
                glowTo(0f)
                if (dragging) {
                    if (dragTotal < -dp(34f)) cb?.onDismiss()
                    sprD.animateToFinalPosition(0f)
                }
                dragging = false
                cb?.onTouch(false)
            }
        }
        return gd.onTouchEvent(e)
    }
}
