package com.custom.statusbar

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.app.NotificationManagerCompat

class MainActivity : Activity() {
    private lateinit var sp: SharedPreferences
    private lateinit var holder: FrameLayout
    private lateinit var nav: NavBar
    private val pages = arrayOfNulls<View>(4)
    private val stat = HashMap<String, TextView>()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        try { build() } catch (e: Throwable) {
            setContentView(TextView(this).apply { text = "Could not open the app: $e"; setPadding(40, 120, 40, 40) })
        }
    }

    private fun dp(v: Float) = (v * resources.displayMetrics.density).toInt()

    private fun build() {
        sp = getSharedPreferences("cfg", MODE_PRIVATE)
        val root = FrameLayout(this)
        root.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xFFE7EAF7.toInt(), 0xFFF5F7FC.toInt()))
        holder = FrameLayout(this)
        root.addView(holder, FrameLayout.LayoutParams(-1, -1))
        nav = NavBar(this) { show(it) }
        root.addView(nav, FrameLayout.LayoutParams(-1, -2).apply { gravity = Gravity.BOTTOM; setMargins(dp(16f), 0, dp(16f), dp(16f)) })
        setContentView(root)
        show(0)
    }

    private fun show(i: Int) {
        holder.removeAllViews()
        var v = pages[i]
        if (v == null) {
            v = when (i) { 0 -> homePage(); 1 -> islandPage(); 2 -> pluginsPage(); else -> barPage() }
            pages[i] = v
        }
        holder.addView(v)
        nav.sel = i
        refreshStatus()
    }

    private fun scroll(fill: (LinearLayout) -> Unit): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(12f), dp(16f), dp(110f))
        }
        fill(col)
        return ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(col) }
    }

    private fun granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun refreshStatus() {
        try {
            val en = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: ""
            stat["acc"]?.text = if (en.contains(packageName)) "On" else "Tap to turn on"
            stat["nl"]?.text = if (NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)) "On" else "Tap to turn on"
            stat["ph"]?.text = if (granted(Manifest.permission.READ_PHONE_STATE)) "Allowed" else "Tap to allow"
            stat["bt"]?.text = if (granted(Manifest.permission.BLUETOOTH_CONNECT)) "Allowed" else "Tap to allow"
        } catch (_: Throwable) {}
    }

    override fun onResume() { super.onResume(); refreshStatus() }

    private fun homePage() = scroll { p ->
        Ui.pageTitle(this, p, "Custom Status Bar", "iOS-style bar and dynamic island")
        Ui.section(this, p, "Setup")
        val c = Ui.card(this, p)
        stat["acc"] = Ui.row(this, c, 0xFFE3EBFF.toInt(), "\uD83E\uDDE9", "Accessibility service", "", null) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        stat["nl"] = Ui.row(this, c, 0xFFDFF3E8.toInt(), "\uD83D\uDD14", "Notification access", "Needed for the island", null) {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        stat["ph"] = Ui.row(this, c, 0xFFECE3FB.toInt(), "\uD83D\uDCF1", "Phone permission", "Needed for SIM bars", null) {
            requestPermissions(arrayOf(Manifest.permission.READ_PHONE_STATE), 1)
        }
        stat["bt"] = Ui.row(this, c, 0xFFFDEBD6.toInt(), "\uD83C\uDFA7", "Bluetooth and Wi-Fi names", "Needed for connection banners", null) {
            requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.ACCESS_FINE_LOCATION), 2)
        }
        Ui.section(this, p, "Tips")
        val t = Ui.card(this, p)
        Ui.row(this, t, 0, "", "If a switch is greyed out", "Settings > Apps > Custom Status Bar > menu > Allow restricted settings.", null)
        Ui.row(this, t, 0, "", "Hide the stock icons", "Use Good Lock > QuickStar so they don't show under this bar.", null)
    }

    private fun islandPage() = scroll { p ->
        Ui.pageTitle(this, p, "Island", "Size, shape, look and motion")
        Ui.card(this, p).addView(PreviewView(this, sp), LinearLayout.LayoutParams(-1, -2))
        Ui.section(this, p, "Idle island size")
        var c = Ui.card(this, p)
        Ui.sliderRow(this, c, sp, "Width", "Island width when idle", "islandW", 90, 240, 160) { "$it dp" }
        Ui.sliderRow(this, c, sp, "Height adjust", "Added to the automatic height", "islandHAdj", -10, 20, 0) { "$it dp" }
        Ui.section(this, p, "Shape and position")
        c = Ui.card(this, p)
        Ui.sliderRow(this, c, sp, "Expanded width", "", "islandExpW", 260, 420, 376) { "$it dp" }
        Ui.sliderRow(this, c, sp, "Horizontal (X)", "Offset from center", "islandX", -60, 60, 0) { "$it dp" }
        Ui.sliderRow(this, c, sp, "Vertical (Y)", "Offset from top", "islandY", -10, 30, 0) { "$it dp" }
        Ui.section(this, p, "Look")
        c = Ui.card(this, p)
        Ui.segRow(this, c, sp, "Style", "islandStyle", "solid", listOf("solid" to "Solid black", "glass" to "Liquid glass"))
        Ui.sliderRow(this, c, sp, "Outline thickness", "Solid style only", "islandStroke", 3, 20, 10) { "%.1f dp".format(it / 10f) }
        Ui.sliderRow(this, c, sp, "Glass opacity", "Glass style only", "glass", 20, 90, 55) { "$it%" }
        Ui.section(this, p, "Motion")
        c = Ui.card(this, p)
        Ui.chips(this, c, listOf("Default", "Snappy", "Bouncy", "Smooth")) { idx ->
            val v = arrayOf(intArrayOf(82, 148, 160), intArrayOf(75, 300, 320), intArrayOf(55, 200, 220), intArrayOf(95, 100, 110))[idx]
            sp.edit().putInt("mDamp", v[0]).putInt("mStiffW", v[1]).putInt("mStiffH", v[2]).apply()
            pages[1] = null; show(1)
        }
        Ui.sliderRow(this, c, sp, "Damping", "Higher = less bounce", "mDamp", 40, 100, 82) { "%.2f".format(it / 100f) }
        Ui.sliderRow(this, c, sp, "Width stiffness", "Speed of the width spring", "mStiffW", 60, 600, 148) { "$it" }
        Ui.sliderRow(this, c, sp, "Height stiffness", "Speed of the height spring", "mStiffH", 60, 600, 160) { "$it" }
        Ui.sliderRow(this, c, sp, "Motion blur", "Blur while the island moves", "mBlur", 0, 20, 10) { "$it" }
        Ui.section(this, p, "Behavior")
        c = Ui.card(this, p)
        Ui.sliderRow(this, c, sp, "Banner time", "How long banners stay open", "islandSecs", 2, 10, 4) { "$it s" }
        Ui.toggleRow(this, c, sp, "Haptic feedback", "Vibrate on touch", "islandHaptics", true)
    }

    private fun pluginsPage() = scroll { p ->
        Ui.pageTitle(this, p, "Plugins", "Choose what the island shows")
        Ui.section(this, p, "Available plugins")
        val c = Ui.card(this, p)
        Ui.toggleRow(this, c, sp, "Media Player", "Now playing with controls", "pl_media", true, 0xFFECE3FB.toInt(), "\uD83C\uDFB5")
        Ui.toggleRow(this, c, sp, "System Events", "Charging, low battery, Bluetooth, Wi-Fi", "pl_sys", true, 0xFFDFF3E8.toInt(), "\uD83D\uDD0B")
        Ui.toggleRow(this, c, sp, "Notifications", "Messages with reply and actions", "pl_msg", true, 0xFFDFF3E8.toInt(), "\uD83D\uDCAC")
        Ui.toggleRow(this, c, sp, "Calls", "Caller, timer, mute, speaker, end", "pl_call", true, 0xFFDFF3E8.toInt(), "\uD83D\uDCDE")
        Ui.toggleRow(this, c, sp, "Clock", "Timer and stopwatch", "pl_timer", true, 0xFFFDEBD6.toInt(), "\u23F1")
        Ui.toggleRow(this, c, sp, "Navigation", "Turn-by-turn guidance", "pl_nav", true, 0xFFDDF0FA.toInt(), "\uD83E\uDDED")
        Ui.toggleRow(this, c, sp, "Rides", "Uber, Bolt and similar", "pl_ride", true, 0xFFE3EBFF.toInt(), "\uD83D\uDE97")
        Ui.toggleRow(this, c, sp, "Downloads", "Progress ring for downloads", "pl_dl", true, 0xFFE3EBFF.toInt(), "\u2B07")
    }

    private fun barPage() = scroll { p ->
        Ui.pageTitle(this, p, "Status bar", "Layout, clock and battery")
        Ui.section(this, p, "Layout")
        var c = Ui.card(this, p)
        Ui.sliderRow(this, c, sp, "Icon size", "", "size", 10, 26, 16) { "$it dp" }
        Ui.sliderRow(this, c, sp, "Spacing", "", "gap", 2, 18, 7) { "$it dp" }
        Ui.sliderRow(this, c, sp, "Vertical offset", "", "off", 0, 20, 0) { "$it dp" }
        Ui.sliderRow(this, c, sp, "Side padding", "", "pad", 6, 48, 22) { "$it dp" }
        Ui.section(this, p, "Clock")
        c = Ui.card(this, p)
        Ui.sliderRow(this, c, sp, "Weight", "", "weight", 400, 800, 600) { "$it" }
        Ui.segRow(this, c, sp, "Format", "clock", "system", listOf("system" to "System", "12" to "12-hour", "24" to "24-hour"))
        Ui.toggleRow(this, c, sp, "Hide on lock screen", "", "hideLock", true)
        Ui.toggleRow(this, c, sp, "Hide in landscape", "", "hideLand", false)
        Ui.section(this, p, "Battery")
        c = Ui.card(this, p)
        Ui.segRow(this, c, sp, "Style", "style", "glass", listOf("glass" to "Glass", "seg" to "Segments", "ring" to "Ring", "slim" to "Slim"))
        Ui.toggleRow(this, c, sp, "Percentage inside", "", "showPct", true)
        Ui.section(this, p, "Charging animation")
        c = Ui.card(this, p)
        Ui.toggleRow(this, c, sp, "Liquid flow", "", "sWave", true)
        Ui.toggleRow(this, c, sp, "Shimmer", "", "sShim", true)
        Ui.toggleRow(this, c, sp, "Glow pulse", "", "sPulse", true)
        Ui.toggleRow(this, c, sp, "Plug-in pop", "", "sPop", true)
        Ui.toggleRow(this, c, sp, "Ring burst at 100%", "", "sBurst", true)
    }
}
