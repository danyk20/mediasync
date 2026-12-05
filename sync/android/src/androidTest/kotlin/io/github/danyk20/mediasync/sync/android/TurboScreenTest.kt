/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.sync.android

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * MediaSync brought on screen for a Turbo link on a receiving phone before Android 13 (docs/PLAN.md §8.3), on API 29
 * (CI).
 */
@RunWith(AndroidJUnit4::class)
class TurboScreenTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val screen = TurboScreen(context)

    @After
    fun tearDown() {
        screen.hide()
    }

    @Test
    fun beforeAndroid13TheNotificationIsPostedAndTappingItBringsMediaSyncOnScreen() {
        assumeTrue(TurboScreen.canNeedIt)
        val up = CompletableFuture.supplyAsync { screen.bringUp() }
        awaitTapToStart(posted = true)

        // What tapping the notification does: its PendingIntent starts the activity.
        context.startActivity(
            Intent(context, TurboScreenActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION),
        )
        up.get(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS) shouldBe true
        TurboScreenActivity.current.shouldNotBeNull()

        screen.hide()
        awaitGone()
        TurboScreenActivity.current.shouldBeNull()
        awaitTapToStart(posted = false)
    }

    @Test
    fun fromAndroid13NothingIsShown() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
        screen.show()
        TurboScreenActivity.current.shouldBeNull()
        tapToStartPosted() shouldBe false
    }

    private fun tapToStartPosted(): Boolean =
        context.getSystemService(NotificationManager::class.java).activeNotifications
            .any { it.notification.channelId == CHANNEL }

    private fun awaitTapToStart(posted: Boolean) {
        val until = SystemClock.elapsedRealtime() + TIMEOUT_MILLIS
        while (tapToStartPosted() != posted && SystemClock.elapsedRealtime() < until) {
            SystemClock.sleep(POLL_MILLIS)
        }
        tapToStartPosted() shouldBe posted
    }

    private fun awaitGone() {
        val until = SystemClock.elapsedRealtime() + TIMEOUT_MILLIS
        while (TurboScreenActivity.current != null &&
            SystemClock.elapsedRealtime() < until
        ) {
            SystemClock.sleep(POLL_MILLIS)
        }
    }

    private companion object {
        /** The notification channel [TurboScreen] posts to. */
        const val CHANNEL = "turbo_start"
        const val TIMEOUT_MILLIS = 5_000L
        const val POLL_MILLIS = 50L
    }
}
