/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.sync.android

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import io.github.danyk20.mediasync.sync.engine.testing.deviceId
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlin.time.Instant
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** The receiving phone's user hears when a paired phone stops syncing (docs/PLAN.md §10.3), once per quiet spell. */
@RunWith(RobolectricTestRunner::class)
class QuietSendersAlertsTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val notifications = shadowOf(context.getSystemService(NotificationManager::class.java))
    private val alerts = QuietSendersAlerts(context)
    private val now = Instant.parse("2026-12-01T10:00:00Z").toEpochMilliseconds()
    private val workPc = deviceId(3)
    private val laptop = deviceId(4)

    init {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun quietSince(days: Int) = now - days * DAY

    @Test
    fun aQuietSenderIsToldByNameWithTheChosenDaysAndTheActualOnes() {
        alerts.tell(QuietSender(workPc, "Work PC", quietSince(9)), days = 7, nowMillis = now)

        val notice = notifications.allNotifications.single().extras
        notice.getString(Notification.EXTRA_TITLE) shouldBe "Not synced for 7 days"
        notice.getString(Notification.EXTRA_TEXT) shouldBe "Work PC hasn't synced in 9 days."
    }

    @Test
    fun aToldSenderIsRememberedAtItsReferenceTimeAndSurvivesARestart() {
        alerts.since().shouldBeNull()
        alerts.setSince(now)
        alerts.tell(QuietSender(workPc, "Work PC", quietSince(9)), days = 7, nowMillis = now)

        val restarted = QuietSendersAlerts(context)
        restarted.since() shouldBe now
        restarted.read() shouldBe mapOf(workPc to quietSince(9))
    }

    @Test
    fun withoutNotificationsNothingIsShownNorRemembered() {
        notifications.setNotificationsEnabled(false)
        alerts.tell(QuietSender(workPc, "Work PC", quietSince(9)), days = 7, nowMillis = now)

        notifications.size() shouldBe 0
        alerts.read().shouldBeEmpty()

        notifications.setNotificationsEnabled(true)
        alerts.tell(QuietSender(workPc, "Work PC", quietSince(9)), days = 7, nowMillis = now)
        notifications.size() shouldBe 1
    }

    @Test
    fun eachQuietSenderHasItsOwnNotification() {
        alerts.tell(QuietSender(workPc, "Work PC", quietSince(9)), days = 7, nowMillis = now)
        alerts.tell(QuietSender(laptop, "Laptop", quietSince(20)), days = 14, nowMillis = now)

        notifications.size() shouldBe 2
        notifications.allNotifications.map { it.extras.getString(Notification.EXTRA_TITLE) }.toSet() shouldBe
            setOf("Not synced for 7 days", "Not synced for 14 days")
        alerts.read() shouldBe mapOf(workPc to quietSince(9), laptop to quietSince(20))
    }

    private companion object {
        const val DAY = 86_400_000L
    }
}
