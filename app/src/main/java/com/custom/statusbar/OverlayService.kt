package com.custom.statusbar

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.RectF
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager

class OverlayService : Service() {

    private var windowManager: WindowManager? = null
    private var islandView: IslandView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private lateinit var prefs: SharedPreferences

    private val handler = Handler(Looper.getMainLooper())
    private val collapseRunnable = Runnable { islandView?.collapse() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs = getSharedPreferences("csb_prefs", Context.MODE_PRIVATE)
        isRunning = true
        ensureNotificationChannel()
        startForegroundWithType()
        bindIslandBus()

        if (Settings.canDrawOverlays(this)) {
            attachIslandView()
            syncBusState()
        } else {
            stopOverlay()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopOverlay()
                return START_NOT_STICKY
            }
            ACTION_RECONFIGURE -> {
                if (Settings.canDrawOverlays(this)) {
                    attachIslandView()
                    islandView?.reconfigure()
                }
                return START_STICKY
            }
        }

        isRunning = true
        ensureNotificationChannel()
        startForegroundWithType()
        bindIslandBus()

        if (Settings.canDrawOverlays(this)) {
            attachIslandView()
            syncBusState()
        } else {
            stopOverlay()
            return START_NOT_STICKY
        }

        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(collapseRunnable)
        unbindIslandBus()
        removeIslandView()
        isRunning = false
        super.onDestroy()
    }

    private fun bindIslandBus() {
        IslandBus.onLive = {
            handler.post { syncBusState() }
        }
        IslandBus.onBanner = { item ->
            handler.post {
                val view = islandView ?: return@post
                if (view.live == null) {
                    view.updateLive(item, null)
                }
                view.expand(item)
                scheduleCollapse(5500L)
            }
        }
    }

    private fun unbindIslandBus() {
        IslandBus.onLive = null
        IslandBus.onBanner = null
    }

    private fun syncBusState() {
        val view = islandView ?: return
        val items = IslandBus.live
        val primary = items.firstOrNull()
        val secondary = items.getOrNull(1)
        view.updateLive(primary, secondary)
        if (view.isExpanded && view.banner?.key == primary?.key && primary != null) {
            view.swapBanner(primary)
        }
    }

    private fun scheduleCollapse(delayMs: Long) {
        handler.removeCallbacks(collapseRunnable)
        handler.postDelayed(collapseRunnable, delayMs)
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

    private fun attachIslandView() {
        if (islandView != null) return

        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val density = resources.displayMetrics.density
        val overlayHeightPx = (300 * density).toInt()

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayHeightPx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        val view = IslandView(this, prefs).apply {
            visibility = View.INVISIBLE
            cb = object : IslandView.Cb {
                override fun onTap() {
                    if (isExpanded) {
                        collapse()
                    } else {
                        val target = banner ?: live ?: return
                        expand(target)
                        scheduleCollapse(6500L)
                    }
                }

                override fun onLong() {
                    startActivity(
                        Intent(this@OverlayService, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        }
                    )
                }

                override fun onDismiss() {
                    handler.removeCallbacks(collapseRunnable)
                    collapse()
                }

                override fun onShown(shown: Boolean) {
                    updateTouchPassthrough(shown)
                }

                override fun onRect(r: RectF?) {
                    updateTouchPassthrough(r != null && visibility == View.VISIBLE)
                }

                override fun onTouch(down: Boolean) {
                    if (down) handler.removeCallbacks(collapseRunnable)
                }

                override fun onOpen(i: Item) {
                    try {
                        i.open?.send()
                    } catch (_: Exception) {}
                    collapse()
                }

                override fun onReply(i: Item) {
                    val replyAction = i.reply ?: return
                    val inputs = replyAction.remoteInputs ?: return
                    val fillIntent = Intent().apply {
                        val bundle = Bundle().apply {
                            inputs.forEach { putCharSequence(it.resultKey, "OK") }
                        }
                        RemoteInput.addResultsToIntent(inputs, this, bundle)
                    }
                    try {
                        replyAction.actionIntent?.send(this@OverlayService, 0, fillIntent)
                    } catch (_: Exception) {}
                    collapse()
                }

                override fun onMedia(i: Item, which: Int) {
                    val tc = i.mc?.transportControls ?: return
                    when (which) {
                        0 -> tc.skipToPrevious()
                        1 -> {
                            val state = i.mc?.playbackState?.state
                            if (state == PlaybackState.STATE_PLAYING) tc.pause() else tc.play()
                        }
                        2 -> tc.skipToNext()
                    }
                }

                override fun onAct(i: Item, idx: Int) {
                    val act = i.acts.getOrNull(idx) ?: return
                    try {
                        act.intent?.send()
                    } catch (_: Exception) {}
                    collapse()
                }
            }
        }

        try {
            wm.addView(view, params)
            windowManager = wm
            layoutParams = params
            islandView = view
        } catch (e: Exception) {
            Log.e(TAG, "Failed to attach IslandView", e)
            stopOverlay()
        }
    }

    private fun updateTouchPassthrough(interactive: Boolean) {
        val wm = windowManager ?: return
        val view = islandView ?: return
        val params = layoutParams ?: return
        val desired = if (interactive) {
            params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        } else {
            params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        if (desired != params.flags) {
            params.flags = desired
            try {
                wm.updateViewLayout(view, params)
            } catch (_: Exception) {}
        }
    }

    private fun removeIslandView() {
        islandView?.let { view ->
            try {
                windowManager?.removeView(view)
            } catch (_: IllegalArgumentException) {
                // Already detached
            }
        }
        islandView = null
        layoutParams = null
        windowManager = null
    }

    private fun stopOverlay() {
        handler.removeCallbacks(collapseRunnable)
        removeIslandView()
        isRunning = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    companion object {
        const val TAG = "OverlayService"
        const val CHANNEL_ID = "custom_statusbar_overlay"
        const val NOTIFICATION_ID = 1001
        const val ACTION_STOP = "com.custom.statusbar.action.STOP_OVERLAY"
        const val ACTION_RECONFIGURE = "com.custom.statusbar.action.RECONFIGURE"

        @Volatile
        var isRunning: Boolean = false
            private set
    }
}
