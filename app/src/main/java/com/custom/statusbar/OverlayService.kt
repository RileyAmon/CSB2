package com.custom.statusbar

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView

class OverlayService : Service() {

    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var statusLabel: TextView? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        ensureNotificationChannel()
        startForegroundWithType()
        bindIslandBus()

        if (Settings.canDrawOverlays(this)) {
            attachOverlayBar()
        } else {
            stopOverlay()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopOverlay()
            return START_NOT_STICKY
        }

        isRunning = true
        ensureNotificationChannel()
        startForegroundWithType()
        bindIslandBus()

        if (Settings.canDrawOverlays(this)) {
            attachOverlayBar()
            renderBusState()
        } else {
            stopOverlay()
            return START_NOT_STICKY
        }

        return START_STICKY
    }

    override fun onDestroy() {
        unbindIslandBus()
        removeOverlayBar()
        isRunning = false
        super.onDestroy()
    }

    private fun bindIslandBus() {
        IslandBus.onLive = { renderBusState() }
        IslandBus.onBanner = { item ->
            statusLabel?.text = "${item.label}: ${item.title}"
        }
    }

    private fun unbindIslandBus() {
        if (IslandBus.onLive != null) IslandBus.onLive = null
        if (IslandBus.onBanner != null) IslandBus.onBanner = null
    }

    private fun renderBusState() {
        val top = IslandBus.live.firstOrNull()
        statusLabel?.text = if (top != null) {
            "${top.label} • ${top.title}"
        } else {
            "CSB Overlay Active"
        }
    }

    private fun ensureNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Status Bar Overlay",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps the CustomStatusBar overlay active"
        }
        manager.createNotificationChannel(channel)
    }

    private fun startForegroundWithType() {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE
        )

        val notification: Notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("CustomStatusBar active")
            .setContentText("Overlay service is running")
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun attachOverlayBar() {
        if (overlayView != null) return

        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val density = resources.displayMetrics.density
        val barHeightPx = (36 * density).toInt().coerceAtLeast(1)
        val padH = (12 * density).toInt()

        val bar = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E6090A0D"))
                cornerRadius = 18f * density
            }
            setPadding(padH, 0, padH, 0)
        }

        val label = TextView(this).apply {
            text = "CSB Overlay Active"
            textSize = 12f
            setTextColor(Color.parseColor("#38BDF8"))
            gravity = Gravity.CENTER
            maxLines = 1
        }
        bar.addView(
            label,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.CENTER
            )
        )

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            barHeightPx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (4 * density).toInt()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        try {
            wm.addView(bar, params)
            windowManager = wm
            overlayView = bar
            statusLabel = label
            renderBusState()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to attach overlay view", e)
            stopOverlay()
        }
    }

    private fun removeOverlayBar() {
        overlayView?.let { view ->
            try {
                windowManager?.removeView(view)
            } catch (_: IllegalArgumentException) {
                // Already detached
            }
        }
        overlayView = null
        statusLabel = null
        windowManager = null
    }

    private fun stopOverlay() {
        removeOverlayBar()
        isRunning = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    companion object {
        const val TAG = "OverlayService"
        const val CHANNEL_ID = "custom_statusbar_overlay"
        const val NOTIFICATION_ID = 1001
        const val ACTION_STOP = "com.custom.statusbar.action.STOP_OVERLAY"

        @Volatile
        var isRunning: Boolean = false
            private set
    }
}
