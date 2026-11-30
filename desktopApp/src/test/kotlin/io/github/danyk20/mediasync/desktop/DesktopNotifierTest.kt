/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.sync.android.ProducerState
import io.github.danyk20.mediasync.sync.android.ReceivedSession
import io.github.danyk20.mediasync.sync.android.ReceiverState
import io.github.danyk20.mediasync.sync.android.RelayLevel
import io.github.danyk20.mediasync.sync.android.RelayUsage
import io.github.danyk20.mediasync.sync.android.SyncFailure
import io.github.danyk20.mediasync.sync.engine.SyncResult
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test

class DesktopNotifierTest {
    private val resets = kotlin.time.Instant.parse("2026-12-01T00:00:00Z")
    private val nextMonth = kotlin.time.Instant.parse("2027-01-01T00:00:00Z")

    @Test
    fun `a finished sync that sent photos tells how many and to whom`() {
        val notifier = notifier()

        notifier.onSender(ProducerState.Idle(SyncResult(sent = 12))) shouldBe
            DesktopNotice.Sent(12, "Kitchen Mac")
        notifier.onSender(ProducerState.Idle(SyncResult(sent = 0))) shouldBe null
        notifier.onSender(ProducerState.Idle(SyncResult(sent = 4, cancelled = true))) shouldBe null
        notifier.onSender(ProducerState.Syncing(progress = null)) shouldBe null
    }

    @Test
    fun `a failed sync is told once until a sync succeeds`() {
        val notifier = notifier()

        notifier.onSender(ProducerState.Failed(SyncFailure.UNREACHABLE)) shouldBe
            DesktopNotice.SyncFailed(SyncFailure.UNREACHABLE, "Kitchen Mac")
        notifier.onSender(ProducerState.Failed(SyncFailure.UNREACHABLE)) shouldBe null
        notifier.onSender(ProducerState.Idle(SyncResult(sent = 1))) shouldBe DesktopNotice.Sent(1, "Kitchen Mac")
        notifier.onSender(ProducerState.Failed(SyncFailure.UNREACHABLE)) shouldBe
            DesktopNotice.SyncFailed(SyncFailure.UNREACHABLE, "Kitchen Mac")
    }

    @Test
    fun `a sync the user starts tells the same failure again`() {
        val notifier = notifier()

        notifier.onSender(ProducerState.Failed(SyncFailure.UNREACHABLE)) shouldBe
            DesktopNotice.SyncFailed(SyncFailure.UNREACHABLE, "Kitchen Mac")
        notifier.onSender(ProducerState.Syncing(progress = null, manual = false)) shouldBe null
        notifier.onSender(ProducerState.Failed(SyncFailure.UNREACHABLE)) shouldBe null
        notifier.onSender(ProducerState.Syncing(progress = null, manual = true)) shouldBe null
        notifier.onSender(ProducerState.Failed(SyncFailure.UNREACHABLE)) shouldBe
            DesktopNotice.SyncFailed(SyncFailure.UNREACHABLE, "Kitchen Mac")
    }

    @Test
    fun `a receiving session is told once, and only when it received photos`() {
        val notifier = notifier()

        // What was there when the notifier started is not news.
        notifier.onReceiver(ReceiverState(lastSession = session(id = 1, received = 3))) shouldBe null
        notifier.onReceiver(ReceiverState(lastSession = session(id = 2, received = 0))) shouldBe null
        notifier.onReceiver(ReceiverState(lastSession = session(id = 3, received = 5))) shouldBe
            DesktopNotice.Received(5, "Work PC")
        notifier.onReceiver(ReceiverState(lastSession = session(id = 3, received = 5))) shouldBe null
    }

    @Test
    fun `the relay allowance is told at each level once a month`() = runBlocking<Unit> {
        val memory = FakeRelayMemory()
        val notices = notifier(
            receiver = flowOf(
                ReceiverState(relay = usage(HIGH_USED)),
                ReceiverState(relay = usage(HIGH_USED + 1)),
                ReceiverState(relay = usage(NEARLY_USED)),
            ),
            relayMemory = memory,
        ).notices().toList()

        notices shouldBe listOf(
            DesktopNotice.RelayLow(RelayLevel.HIGH, HIGH_USED, FREE, LIMIT, resets.toEpochMilliseconds()),
            DesktopNotice.RelayLow(RelayLevel.NEARLY_USED_UP, NEARLY_USED, FREE, LIMIT, resets.toEpochMilliseconds()),
        )
        memory.told shouldBe RelayTold(resets.toEpochMilliseconds(), RelayLevel.NEARLY_USED_UP)
    }

    @Test
    fun `a level told before a restart is not told again this month, but a new month tells again`() =
        runBlocking<Unit> {
            val memory = FakeRelayMemory(RelayTold(resets.toEpochMilliseconds(), RelayLevel.HIGH))

            val notices = notifier(
                receiver = flowOf(
                    ReceiverState(relay = usage(HIGH_USED)),
                    ReceiverState(relay = usage(HIGH_USED, resetsAt = nextMonth)),
                ),
                relayMemory = memory,
            ).notices().toList()

            notices shouldBe listOf(
                DesktopNotice.RelayLow(RelayLevel.HIGH, HIGH_USED, FREE, LIMIT, nextMonth.toEpochMilliseconds()),
            )
        }

    @Test
    fun `nothing is emitted while notifications are off, and nothing waits to be told`() = runBlocking<Unit> {
        val memory = FakeRelayMemory()
        val notices = DesktopNotifier(
            sender = flowOf(ProducerState.Idle(SyncResult(sent = 9))),
            receiver = flowOf(ReceiverState(relay = usage(HIGH_USED))),
            peerName = { "Kitchen Mac" },
            enabled = { false },
            relayMemory = memory,
        ).notices().toList()

        notices shouldBe emptyList()
        memory.told shouldBe RelayTold(-1, RelayLevel.FINE)
    }

    @Test
    fun `the sender and the receiver notices come from both flows`() = runBlocking<Unit> {
        val notices = DesktopNotifier(
            sender = flowOf(ProducerState.Idle(SyncResult(sent = 2))),
            receiver = flowOf(ReceiverState(lastSession = session(id = 7, received = 4))),
            peerName = { "Kitchen Mac" },
            enabled = { true },
            relayMemory = FakeRelayMemory(),
        ).notices().toList()

        notices shouldBe listOf(DesktopNotice.Sent(2, "Kitchen Mac"))
    }

    @Test
    fun `the texts name the other computer and count the photos and videos`() {
        DesktopNotice.Sent(1, "Kitchen Mac").text().second shouldBe "Sent 1 photo or video to Kitchen Mac."
        DesktopNotice.Received(3, null).text().second shouldBe "Received 3 photos and videos from the other computer."
        DesktopNotice.SyncFailed(SyncFailure.CONNECTION_LOST, "Kitchen Mac").text().second shouldBe
            "The connection to Kitchen Mac dropped. Nothing is lost: the next sync continues where this one stopped."
    }

    private fun notifier(
        receiver: Flow<ReceiverState> = emptyFlow(),
        relayMemory: RelayAlertMemory = FakeRelayMemory(),
    ) = DesktopNotifier(
        sender = emptyFlow(),
        receiver = receiver,
        peerName = { "Kitchen Mac" },
        enabled = { true },
        relayMemory = relayMemory,
    )

    private fun session(id: Long, received: Int) =
        ReceivedSession(id = id, producerName = "Work PC", received = received, atMillis = 0)

    private fun usage(used: Long, resetsAt: kotlin.time.Instant? = resets) =
        RelayUsage(usedBytes = used, limitBytes = LIMIT, freeBytes = FREE, available = true, resetsAt = resetsAt)

    private class FakeRelayMemory(var told: RelayTold = RelayTold(-1, RelayLevel.FINE)) : RelayAlertMemory {
        override fun read(): RelayTold = told

        override fun write(told: RelayTold) {
            this.told = told
        }
    }

    private companion object {
        const val FREE = 10_000_000_000L
        const val LIMIT = 11_000_000_000L
        const val HIGH_USED = 8_500_000_000L
        const val NEARLY_USED = 10_500_000_000L
    }
}
