/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.sync.android

import android.app.Activity
import android.app.ActivityManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.github.danyk20.mediasync.core.diagnostics.Area
import io.github.danyk20.mediasync.core.diagnostics.Diagnostics
import io.github.danyk20.mediasync.core.model.ExercisedOnDevice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Brings MediaSync on screen while a Turbo link opens on a receiving phone before Android 13 (docs/PLAN.md §8.3).
 *
 * There, Wi-Fi Direct and Wi-Fi Aware need location, which the user may allow only while MediaSync is in use. A sending
 * phone's Turbo wakes this phone over the internet, in the background, and Android then refuses the link. Android
 * doesn't let a background app start an activity, and MediaSync doesn't ask for the permission that would allow it
 * (no "display over other apps", no full-screen intent). So it posts a high-priority notification, "Tap to start
 * fast transfer", that opens [TurboScreenActivity]: over the lock screen, turning the screen on, so MediaSync is in use
 * while the link opens. If the user doesn't tap it, the link is refused and the photos go over the internet instead.
 * The activity goes away when the sync over the link ends, or the link closes.
 */
@SingleIn(AppScope::class)
@ExercisedOnDevice(coveredBy = "sync:android TurboScreenTest")
@Inject
class TurboScreen(private val context: Context) : LinkScreen {
    override fun show() {
        when (screenAction(Build.VERSION.SDK_INT, inForeground())) {
            ScreenAction.NOTHING -> Unit
            ScreenAction.SHOW -> bringUp()
        }
    }

    /**
     * Posts the tap-to-start notification and waits until [TurboScreenActivity] is on screen; `false` if the
     * notification couldn't be shown, or the user didn't tap it in time.
     */
    internal fun bringUp(): Boolean {
        val shown = CompletableDeferred<Unit>()
        TurboScreenActivity.waiting = shown
        if (!postNotification()) {
            TurboScreenActivity.waiting = null
            Diagnostics.log(
                Area.RECEIVE,
                "Turbo: MediaSync couldn't ask to start the transfer (notifications are off): " +
                    "Android may refuse the link",
            )
            return false
        }
        val up = runBlocking { withTimeoutOrNull(SHOW_TIMEOUT_MILLIS) { shown.await() } } != null
        Diagnostics.log(
            Area.RECEIVE,
            if (up) {
                "Turbo: MediaSync started from the notification for the link"
            } else {
                "Turbo: the notification wasn't tapped within ${since(0, SHOW_TIMEOUT_MILLIS)}: " +
                    "Android may refuse the link"
            },
        )
        return up
    }

    /** Whether the notification could be shown. */
    private fun postNotification(): Boolean {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return false
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                context.getString(R.string.turbo_start_channel),
                NotificationManager.IMPORTANCE_HIGH,
            ),
        )
        val open = PendingIntent.getActivity(
            context,
            OPEN_REQUEST_CODE,
            Intent(context, TurboScreenActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(context.getString(R.string.turbo_start_title))
            .setContentText(context.getString(R.string.turbo_start_text))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setTimeoutAfter(NOTIFICATION_TIMEOUT_MILLIS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
        return try {
            manager.notify(NOTIFICATION_ID, notification)
            true
        } catch (_: SecurityException) {
            false // The permission was revoked just now.
        }
    }

    override fun hide() {
        TurboScreenActivity.current?.let { screen -> screen.runOnUiThread { screen.finish() } }
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }

    /** On screen now: an activity of MediaSync's is visible. */
    private fun inForeground(): Boolean {
        val info = ActivityManager.RunningAppProcessInfo().also(ActivityManager::getMyMemoryState)
        return info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }

    companion object {
        /** How long the user has to tap the notification before the link is refused. */
        private const val SHOW_TIMEOUT_MILLIS = 10_000L
        private const val NOTIFICATION_TIMEOUT_MILLIS = 60_000L
        private const val CHANNEL = "turbo_start"
        private const val NOTIFICATION_ID = 11
        private const val OPEN_REQUEST_CODE = 1

        /** Before Android 13: a Turbo link may need MediaSync on screen. */
        val canNeedIt: Boolean get() = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
    }
}

internal enum class ScreenAction {
    /** A link opens without it: from Android 13 (nearby devices), or with MediaSync on screen already. */
    NOTHING,

    /** Needed: MediaSync asks the user to tap a notification that brings it on screen. */
    SHOW,
}

/** What [TurboScreen] does before a link opens on Android [sdk]. */
internal fun screenAction(sdk: Int, inForeground: Boolean): ScreenAction = when {
    sdk >= Build.VERSION_CODES.TIRAMISU || inForeground -> ScreenAction.NOTHING
    else -> ScreenAction.SHOW
}

/**
 * What [TurboScreen] shows: one line saying Turbo is receiving, over the lock screen, until the sync over the link
 * ends. It keeps the screen on meanwhile, as Wi-Fi Aware sets up each sending phone's data path after the link opened.
 */
@ExercisedOnDevice(coveredBy = "sync:android TurboScreenTest")
class TurboScreenActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val padding = (PADDING_DP * resources.displayMetrics.density).toInt()
        setContentView(
            TextView(this).apply {
                text = getString(R.string.turbo_screen_receiving)
                gravity = Gravity.CENTER
                textSize = TEXT_SP
                setPadding(padding, padding, padding, padding)
            },
        )
        current = this
    }

    override fun onResume() {
        super.onResume()
        waiting?.complete(Unit)
    }

    override fun onDestroy() {
        if (current === this) current = null
        super.onDestroy()
    }

    internal companion object {
        private const val PADDING_DP = 32
        private const val TEXT_SP = 20f

        @Volatile
        var current: TurboScreenActivity? = null

        @Volatile
        var waiting: CompletableDeferred<Unit>? = null
    }
}
