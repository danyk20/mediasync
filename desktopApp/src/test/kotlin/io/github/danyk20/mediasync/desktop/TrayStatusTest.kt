/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.sync.android.ProducerState
import io.github.danyk20.mediasync.sync.android.ReceiverState
import io.github.danyk20.mediasync.sync.engine.SyncResult
import io.kotest.matchers.shouldBe
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import org.junit.jupiter.api.Test

class TrayStatusTest {
    private val clock = Clock.fixed(Instant.parse("2026-11-30T15:00:00Z"), ZoneId.of("UTC"))
    private val todayAt1202 = Instant.parse("2026-11-30T12:02:00Z").toEpochMilli()

    private fun status(
        sends: Boolean = true,
        activity: TrayActivity = TrayActivity.IDLE,
        last: Long? = todayAt1202,
        count: Int? = 12,
        locale: Locale = Locale.UK,
    ) = trayStatus(sends, activity, last, count, TrayTime(clock, locale))

    @Test
    fun `a sending computer shows the sending and receiving states first`() {
        status(activity = TrayActivity.SENDING) shouldBe "Sending…"
        status(activity = TrayActivity.RECEIVING) shouldBe "Receiving…"
    }

    @Test
    fun `a computer that never synced says so`() {
        status(last = null, count = null) shouldBe "Not synced yet"
    }

    @Test
    fun `today's sync shows its time and how many were sent`() {
        status() shouldBe "Last sync: today 12:02 · 12 sent"
    }

    @Test
    fun `a receiving computer says received`() {
        status(sends = false, count = 3) shouldBe "Last sync: today 12:02 · 3 received"
    }

    @Test
    fun `a sync without a known count shows only its time`() {
        status(count = null) shouldBe "Last sync: today 12:02"
    }

    @Test
    fun `yesterday's sync says yesterday`() {
        val yesterdayLate = Instant.parse("2026-11-29T23:10:00Z").toEpochMilli()
        status(last = yesterdayLate, count = 0) shouldBe "Last sync: yesterday 23:10 · 0 sent"
    }

    @Test
    fun `an older sync shows its date`() {
        val earlier = Instant.parse("2026-11-20T08:05:00Z").toEpochMilli()
        val text = status(last = earlier, count = null)
        text.startsWith("Last sync: ") shouldBe true
        text.contains("2026") shouldBe true
        text.endsWith("08:05") shouldBe true
    }

    @Test
    fun `a US computer reads the time on a 12-hour clock`() {
        val text = status(locale = Locale.US)
        text.startsWith("Last sync: today ") shouldBe true
        text.contains("12:02") shouldBe true
        text.contains("PM") shouldBe true
    }

    @Test
    fun `a sending computer's activity and count come from its state`() {
        senderActivity(ProducerState.Connecting) shouldBe TrayActivity.SENDING
        senderActivity(ProducerState.Syncing(progress = null)) shouldBe TrayActivity.SENDING
        senderActivity(ProducerState.Idle()) shouldBe TrayActivity.IDLE
        senderCount(ProducerState.Idle(SyncResult(sent = 5))) shouldBe 5
        senderCount(ProducerState.Idle(SyncResult(sent = 5, cancelled = true))) shouldBe null
        senderCount(ProducerState.Idle()) shouldBe null
    }

    @Test
    fun `a receiving computer is receiving while it has transfers or sessions`() {
        receiverActivity(ReceiverState()) shouldBe TrayActivity.IDLE
        receiverActivity(ReceiverState(sessions = 1)) shouldBe TrayActivity.RECEIVING
    }
}
