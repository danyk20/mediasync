/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.sync.android

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.github.danyk20.mediasync.core.model.DeviceId
import kotlin.math.abs

/**
 * Tells the receiving phone's user when a paired phone has stopped syncing (see [quietSenders]): once per quiet
 * spell, and again only after a new sync. What was told is kept in SharedPreferences, so a restart doesn't repeat it.
 */
@SingleIn(AppScope::class)
@Inject
class QuietSendersAlerts(private val context: Context) : QuietAlertMemory {
    private val preferences = context.getSharedPreferences("quiet_alerts", Context.MODE_PRIVATE)

    override fun since(): Long? = preferences.takeIf { it.contains(SINCE) }?.getLong(SINCE, 0)

    override fun setSince(atMillis: Long) {
        preferences.edit { putLong(SINCE, atMillis) }
    }

    override fun read(): Map<DeviceId, Long> = preferences.all.mapNotNull { (key, value) ->
        if (!key.startsWith(TOLD) || value !is Long) return@mapNotNull null
        DeviceId(key.removePrefix(TOLD)) to value
    }.toMap()

    override fun write(id: DeviceId, lastSyncMillis: Long) {
        preferences.edit { putLong(TOLD + id.hex, lastSyncMillis) }
    }

    /**
     * Notifies about [sender], quiet for [days] days as of [nowMillis], and remembers it as told once the notification
     * is shown. With notifications off nothing is shown or remembered, so it is told when they're on again.
     */
    @Synchronized
    fun tell(sender: QuietSender, days: Int, nowMillis: Long) {
        if (notify(sender, days, nowMillis)) write(sender.id, sender.lastSyncMillis)
    }

    /** Whether it could be shown. */
    private fun notify(sender: QuietSender, days: Int, nowMillis: Long): Boolean {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return false
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                context.getString(R.string.quiet_senders_channel),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE)
        }
        val quietDays = ((nowMillis - sender.lastSyncMillis) / DAY_MILLIS).toInt()
        val text = context.resources.getQuantityString(R.plurals.quiet_senders_text, quietDays, sender.name, quietDays)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle(context.resources.getQuantityString(R.plurals.quiet_senders_title, days, days))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        return try {
            manager.notify(NOTIFICATION_ID + abs(sender.id.hashCode() % ID_RANGE), notification)
            true
        } catch (_: SecurityException) {
            false // The permission was revoked just now.
        }
    }

    private companion object {
        const val CHANNEL = "quiet-senders"
        const val NOTIFICATION_ID = 20
        const val ID_RANGE = 1000
        const val SINCE = "since"
        const val TOLD = "told_"
        const val DAY_MILLIS = 86_400_000L
    }
}
