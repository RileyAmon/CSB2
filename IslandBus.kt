package com.custom.statusbar

import android.app.Notification
import android.app.PendingIntent
import android.graphics.Bitmap
import android.media.session.MediaController

/** Types of live activities supported by the Dynamic Island. */
enum class Kind {
    MEDIA, MSG, CALL, TIMER, SYS, NAV, RIDE, PROGRESS
}

/** An action exposed by a notification. */
data class Act(
    val title: String,
    val pi: PendingIntent?
) {
    // OverlayService and IslandHost use different names for the same PendingIntent.
    val intent: PendingIntent? get() = pi
}

/** Normalized notification / live-activity data consumed by IslandView. */
data class Item(
    val key: String,
    val pkg: String,
    val label: String,
    val kind: Kind,
    val title: String,
    val text: String,
    val icon: Bitmap?,
    val art: Bitmap?,
    val progress: Float,
    val indeterminate: Boolean,
    val whenMs: Long,
    val countDown: Boolean,
    val chrono: Boolean,
    val playing: Boolean,
    val open: PendingIntent?,
    val color: Int,
    val mc: MediaController? = null,
    val reply: Notification.Action? = null,
    val acts: List<Act> = emptyList()
)

/** In-process event bus shared by notification and overlay services. */
object IslandBus {
    @Volatile
    var live: List<Item> = emptyList()
        private set

    @Volatile
    var onLive: (() -> Unit)? = null

    @Volatile
    var onBanner: ((Item) -> Unit)? = null

    @Volatile
    var pendingReply: Item? = null

    fun setLive(items: List<Item>) {
        live = items.toList()
        onLive?.invoke()
    }

    fun banner(item: Item) {
        onBanner?.invoke(item)
    }
}
