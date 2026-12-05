/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.sync.android.ProducerState
import io.github.danyk20.mediasync.sync.android.ReceiverState
import io.github.danyk20.mediasync.sync.engine.SyncResult
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldEndWith
import io.kotest.matchers.string.shouldStartWith
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class TrayStatusTest {
    private val savedLocale: Locale = Locale.getDefault()

    @BeforeEach
    fun englishFirst() {
        Locale.setDefault(Locale.ENGLISH)
    }

    @AfterEach
    fun restoreLocale() {
        Locale.setDefault(savedLocale)
    }

    private val clock = Clock.fixed(Instant.parse("2026-11-30T15:00:00Z"), ZoneId.of("UTC"))
    private val todayAt1202 = Instant.parse("2026-11-30T12:02:00Z").toEpochMilli()

    private fun line(
        sends: Boolean = true,
        activity: TrayActivity = TrayActivity.IDLE,
        last: Long? = todayAt1202,
        count: Int? = 12,
        locale: Locale = Locale.UK,
    ) = trayLine(sends, activity, last, count, TrayTime(clock, locale))

    @Test
    fun `a sending computer shows the sending and receiving states first`() {
        line(activity = TrayActivity.SENDING) shouldBe TrayLine.Sending
        line(activity = TrayActivity.RECEIVING) shouldBe TrayLine.Receiving
        line(activity = TrayActivity.SENDING).englishText() shouldBe "Sending…"
        line(activity = TrayActivity.RECEIVING).englishText() shouldBe "Receiving…"
    }

    @Test
    fun `a computer that never synced says so`() {
        line(last = null, count = null) shouldBe TrayLine.NotSynced
        line(last = null, count = null).englishText() shouldBe "Not synced yet"
    }

    @Test
    fun `today's sync shows its time and how many were sent`() {
        line() shouldBe TrayLine.LastSync(When.Today("12:02"), 12, sends = true)
        line().englishText() shouldBe "Last sync: today 12:02 · 12 sent"
    }

    @Test
    fun `a receiving computer says received`() {
        line(sends = false, count = 3).englishText() shouldBe "Last sync: today 12:02 · 3 received"
    }

    @Test
    fun `a sync without a known count shows only its time`() {
        line(count = null).englishText() shouldBe "Last sync: today 12:02"
    }

    @Test
    fun `yesterday's sync says yesterday`() {
        val yesterdayLate = Instant.parse("2026-11-29T23:10:00Z").toEpochMilli()
        line(last = yesterdayLate, count = 0) shouldBe TrayLine.LastSync(When.Yesterday("23:10"), 0, sends = true)
        line(last = yesterdayLate, count = 0).englishText() shouldBe "Last sync: yesterday 23:10 · 0 sent"
    }

    @Test
    fun `an older sync shows its date`() {
        val earlier = Instant.parse("2026-11-20T08:05:00Z").toEpochMilli()
        val text = line(last = earlier, count = null).englishText()
        text shouldStartWith "Last sync: "
        text shouldContain "2026"
        text shouldEndWith "08:05"
    }

    @Test
    fun `a US computer reads the time on a 12-hour clock`() {
        val at = (line(locale = Locale.US) as TrayLine.LastSync).at as When.Today
        at.time shouldContain "12:02"
        at.time shouldContain "PM"
    }

    @Test
    fun `a German computer's status line is in German`() {
        Locale.setDefault(Locale.GERMAN)
        runBlocking { line().text() } shouldBe "Letzte Synchronisierung: heute um 12:02 · 12 gesendet"
    }

    @Test
    fun `the English text matches the English resources for every case`() {
        val cases = listOf(
            TrayLine.NotSynced,
            TrayLine.Sending,
            TrayLine.Receiving,
            TrayLine.LastSync(When.Today("12:02"), 12, sends = true),
            TrayLine.LastSync(When.Today("12:02"), 3, sends = false),
            TrayLine.LastSync(When.Today("12:02"), null, sends = true),
            TrayLine.LastSync(When.Yesterday("23:10"), 0, sends = true),
            TrayLine.LastSync(When.OnDate("20 Nov 2026", "08:05"), 7, sends = false),
            TrayLine.LastSync(When.OnDate("20 Nov 2026", "08:05"), null, sends = true),
        )
        cases.forEach { line -> line.englishText() shouldBe runBlocking { line.text() } }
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
