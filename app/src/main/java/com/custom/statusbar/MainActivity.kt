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
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var permissionStatusText: TextView
    private lateinit var serviceStatusText: TextView
    private lateinit var permissionButton: Button
    private lateinit var startOverlayButton: Button
    private lateinit var stopOverlayButton: Button

    private var isOverlayRunning = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = Color.parseColor("#0D0D0F")
        window.navigationBarColor = Color.parseColor("#0D0D0F")

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0D0D0F"))
            setPadding(dp(20), dp(36), dp(20), dp(24))
        }

        val titleText = TextView(this).apply {
            text = "CustomStatusBar"
            textSize = 24f
            setTextColor(Color.WHITE)
        }

        val subtitleText = TextView(this).apply {
            text = "Foreground overlay controls & permission check"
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

        permissionButton = createButton(
            label = "Overlay Permission Settings",
            bgHex = "#24262E",
            textHex = "#FFFFFF"
        ).apply {
            setOnClickListener {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        }

        startOverlayButton = createButton(
            label = "Start Overlay",
            bgHex = "#E5E7EB",
            textHex = "#0D0D0F"
        ).apply {
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    refreshUi()
                    return@setOnClickListener
                }
                startForegroundService(Intent(this@MainActivity, OverlayService::class.java))
                isOverlayRunning = true
                refreshUi()
            }
        }

        stopOverlayButton = createButton(
            label = "Stop Overlay",
            bgHex = "#2A1B1E",
            textHex = "#FF8A95"
        ).apply {
            setOnClickListener {
                val stopIntent = Intent(this@MainActivity, OverlayService::class.java).apply {
                    action = OverlayService.ACTION_STOP
                }
                startService(stopIntent)
                isOverlayRunning = false
                refreshUi()
            }
        }

        root.addView(titleText)
        root.addView(subtitleText)
        root.addView(statusCard)
        root.addView(spacer(dp(16)))
        root.addView(permissionButton)
        root.addView(spacer(dp(10)))
        root.addView(startOverlayButton)
        root.addView(spacer(dp(10)))
        root.addView(stopOverlayButton)

        setContentView(root)
        refreshUi()
    }

    override fun onResume() {
        super.onResume()
        refreshUi()
    }

    private fun refreshUi() {
        val hasOverlay = Settings.canDrawOverlays(this)

        if (hasOverlay) {
            permissionStatusText.text = "Overlay permission: GRANTED"
            permissionStatusText.setTextColor(Color.parseColor("#6EE7B7"))
        } else {
            permissionStatusText.text = "Overlay permission: NOT granted"
            permissionStatusText.setTextColor(Color.parseColor("#FCA5A5"))
            isOverlayRunning = false
        }

        serviceStatusText.text = if (isOverlayRunning) {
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
