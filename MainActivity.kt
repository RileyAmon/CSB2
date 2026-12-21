package com.custom.statusbar

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var sp: SharedPreferences
    private lateinit var permissionStatusText: TextView
    private lateinit var serviceStatusText: TextView
    private lateinit var startOverlayButton: Button
    private lateinit var stopOverlayButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        sp = getSharedPreferences("csb_prefs", Context.MODE_PRIVATE)

        window.statusBarColor = Color.parseColor("#0D0D0F")
        window.navigationBarColor = Color.parseColor("#0D0D0F")

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0D0D0F"))
            isFillViewport = true
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(36), dp(20), dp(32))
        }

        root.addView(TextView(this).apply {
            text = "CustomStatusBar"
            textSize = 24f
            setTextColor(Color.WHITE)
        })

        root.addView(TextView(this).apply {
            text = "Overlay service, permissions & live IslandView controls"
            textSize = 14f
            setTextColor(Color.parseColor("#9E9EA8"))
            setPadding(0, dp(4), 0, dp(18))
        })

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
        root.addView(statusCard)
        root.addView(spacer(dp(14)))

        root.addView(createButton("Overlay Permission Settings", "#24262E", "#FFFFFF").apply {
            setOnClickListener {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        })
        root.addView(spacer(dp(8)))

        root.addView(createButton("Notification Access Settings", "#24262E", "#FFFFFF").apply {
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        })
        root.addView(spacer(dp(8)))

        root.addView(createButton("Accessibility Settings", "#24262E", "#FFFFFF").apply {
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        })
        root.addView(spacer(dp(8)))

        root.addView(createButton("Push Test Island Item", "#1E293B", "#93C5FD").apply {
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
        })
        root.addView(spacer(dp(8)))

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
        root.addView(startOverlayButton)
        root.addView(spacer(dp(8)))

        stopOverlayButton = createButton("Stop Overlay", "#2A1B1E", "#FF8A95").apply {
            setOnClickListener {
                val stopIntent = Intent(this@MainActivity, OverlayService::class.java).apply {
                    action = OverlayService.ACTION_STOP
                }
                startService(stopIntent)
                refreshUi()
            }
        }
        root.addView(stopOverlayButton)
        root.addView(spacer(dp(22)))

        // --- IslandView Settings ---
        val settingsCard = createCard().apply {
            orientation = LinearLayout.VERTICAL

            addView(TextView(this@MainActivity).apply {
                text = "Island Customization"
                textSize = 18f
                setTextColor(Color.WHITE)
                setPadding(0, 0, 0, dp(12))
            })

            val glassStyleSwitch = Switch(this@MainActivity).apply {
                text = "Glass style (off = Solid black)"
                setTextColor(Color.WHITE)
                isChecked = (sp.getString("islandStyle", "solid") ?: "solid") == "glass"
                setOnCheckedChangeListener { _, checked ->
                    sp.edit().putString("islandStyle", if (checked) "glass" else "solid").apply()
                    notifyReconfigure()
                }
            }
            addView(glassStyleSwitch)
            addView(spacer(dp(10)))

            val hapticsSwitch = Switch(this@MainActivity).apply {
                text = "Haptic feedback"
                setTextColor(Color.WHITE)
                isChecked = sp.getBoolean("islandHaptics", true)
                setOnCheckedChangeListener { _, checked ->
                    sp.edit().putBoolean("islandHaptics", checked).apply()
                    notifyReconfigure()
                }
            }
            addView(hapticsSwitch)
            addView(spacer(dp(14)))

            addView(sliderRow("Width (dp)", "islandW", 160, 60, 360))
            addView(sliderRow("Expanded Width (dp)", "islandExpW", 376, 220, 440))
            addView(sliderRow("X Offset (dp)", "islandX", 0, -140, 140))
            addView(sliderRow("Y Offset (dp)", "islandY", 0, -40, 80))
            addView(sliderRow("Height Adjust (dp)", "islandHAdj", 0, -20, 30))
            addView(sliderRow("Glass Opacity (%)", "glass", 55, 0, 100))
            addView(sliderRow("Blur Radius", "mBlur", 10, 0, 25))
            addView(sliderRow("Stroke (x0.1 dp)", "islandStroke", 10, 0, 30))
            addView(sliderRow("Spring Stiffness W", "mStiffW", 148, 60, 400))
            addView(sliderRow("Spring Stiffness H", "mStiffH", 160, 60, 400))
            addView(sliderRow("Spring Damping (%)", "mDamp", 82, 30, 100))
        }

        root.addView(settingsCard)
        scroll.addView(root)
        setContentView(scroll)
        refreshUi()
    }

    override fun onResume() {
        super.onResume()
        refreshUi()
    }

    private fun sliderRow(label: String, key: String, defaultVal: Int, minVal: Int, maxVal: Int): LinearLayout {
        val current = sp.getInt(key, defaultVal).coerceIn(minVal, maxVal)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, dp(8))
        }
        val valueLabel = TextView(this).apply {
            text = "$label: $current"
            textSize = 13f
            setTextColor(Color.parseColor("#D4D4DC"))
        }
        val seek = SeekBar(this).apply {
            max = maxVal - minVal
            progress = current - minVal
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val actual = minVal + progress
                    valueLabel.text = "$label: $actual"
                    sp.edit().putInt(key, actual).apply()
                    notifyReconfigure()
                }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        }
        container.addView(valueLabel)
        container.addView(seek)
        return container
    }

    private fun notifyReconfigure() {
        if (OverlayService.isRunning) {
            val intent = Intent(this, OverlayService::class.java).apply {
                action = OverlayService.ACTION_RECONFIGURE
            }
            startService(intent)
        }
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
