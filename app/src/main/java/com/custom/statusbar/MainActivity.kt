package com.custom.statusbar

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var permissionStatusText: TextView
    private lateinit var serviceStatusText: TextView
    private lateinit var permissionButton: Button
    private lateinit var notifAccessButton: Button
    private lateinit var accessibilityButton: Button
    private lateinit var testIslandButton: Button
    private lateinit var startOverlayButton: Button
    private lateinit var stopOverlayButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = Color.parseColor("#0D0D0F")
        window.navigationBarColor = Color.parseColor("#0D0D0F")

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0D0D0F"))
            isFillViewport = true
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(36), dp(20), dp(28))
        }

        val titleText = TextView(this).apply {
            text = "CustomStatusBar"
            textSize = 24f
            setTextColor(Color.WHITE)
        }

        val subtitleText = TextView(this).apply {
            text = "Overlay service, permissions & island test controls"
            textSize = 14f
            setTextColor(Color.parseColor("#9E9EA8"))
            setPadding(0, dp(4), 0, dp(20))
        }

        val statusCard = createCard().apply {
            orientation = LinearLayout.VERTICAL

            permissionStatusText = TextView(this@MainActivity).apply {
                textSize = 15f
                setTextColor(Color.WHITE)
            }

            serviceStatusText = TextView(this@MainActivity).apply {
                textSize = 14f
                setTextColor(Color.parseColor("#B4B4BE"))
                setPadding(0, dp(8), 0, 0)
            }

            addView(permissionStatusText)
            addView(serviceStatusText)
        }

        permissionButton = createButton("Overlay Permission Settings", "#24262E", "#FFFFFF").apply {
            setOnClickListener {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        }

        notifAccessButton = createButton("Notification Access Settings", "#24262E", "#FFFFFF").apply {
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        }

        accessibilityButton = createButton("Accessibility Settings", "#24262E", "#FFFFFF").apply {
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }

        testIslandButton = createButton("Push Test Island Item", "#1E293B", "#93C5FD").apply {
            setOnClickListener {
                val sample = Item(
                    key = "test_item",
                    pkg = packageName,
                    label = "Test",
                    kind = Kind.SYS,
                    title = "Overlay Check",
                    text = "IslandBus live test",
                    icon = null,
                    art = null,
                    progress = 0f,
                    indeterminate = false,
                    whenMs = System.currentTimeMillis(),
                    countDown = false,
                    chrono = false,
                    playing = false,
                    open = null,
                    color = Color.parseColor("#38BDF8")
                )
                IslandBus.setLive(listOf(sample))
                IslandBus.banner(sample)
            }
        }

        startOverlayButton = createButton("Start Overlay", "#E5E7EB", "#0D0D0F").apply {
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    refreshUi()
                    return@setOnClickListener
                }
                startForegroundService(Intent(this@MainActivity, OverlayService::class.java))
                refreshUi()
            }
        }

        stopOverlayButton = createButton("Stop Overlay", "#2A1B1E", "#FF8A95").apply {
            setOnClickListener {
                val stopIntent = Intent(this@MainActivity, OverlayService::class.java).apply {
                    action = OverlayService.ACTION_STOP
                }
                startService(stopIntent)
                refreshUi()
            }
        }

        val controls = listOf(
            permissionButton,
            notifAccessButton,
            accessibilityButton,
            testIslandButton,
            startOverlayButton,
            stopOverlayButton
        )

        root.addView(titleText)
        root.addView(subtitleText)
        root.addView(statusCard)
        root.addView(spacer(dp(16)))

        controls.forEachIndexed { index, button ->
            root.addView(button)
            if (index < controls.lastIndex) root.addView(spacer(dp(10)))
        }

        scroll.addView(root)
        setContentView(scroll)
        refreshUi()
    }

    override fun onResume() {
        super.onResume()
        refreshUi()
    }

    private fun refreshUi() {
        val hasOverlay = Settings.canDrawOverlays(this)
        val running = OverlayService.isRunning && hasOverlay

        if (hasOverlay) {
            permissionStatusText.text = "Overlay permission: GRANTED"
            permissionStatusText.setTextColor(Color.parseColor("#6EE7B7"))
        } else {
            permissionStatusText.text = "Overlay permission: NOT granted"
            permissionStatusText.setTextColor(Color.parseColor("#FCA5A5"))
        }

        serviceStatusText.text = if (running) {
            "Overlay service: Running (foreground)"
        } else {
            "Overlay service: Stopped"
        }

        startOverlayButton.isEnabled = hasOverlay
        startOverlayButton.alpha = if (hasOverlay) 1f else 0.45f
        stopOverlayButton.isEnabled = hasOverlay
        stopOverlayButton.alpha = if (hasOverlay) 1f else 0.45f
    }

    private fun createCard(): LinearLayout = LinearLayout(this).apply {
        setPadding(dp(16), dp(16), dp(16), dp(16))
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#16171C"))
            cornerRadius = dp(14).toFloat()
            setStroke(dp(1), Color.parseColor("#2A2C35"))
        }
    }

    private fun createButton(label: String, bgHex: String, textHex: String): Button =
        Button(this).apply {
            text = label
            textSize = 15f
            isAllCaps = false
            setTextColor(Color.parseColor(textHex))
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply {
                setColor(Color.parseColor(bgHex))
                cornerRadius = dp(12).toFloat()
            }
        }

    private fun spacer(heightPx: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            heightPx
        )
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
