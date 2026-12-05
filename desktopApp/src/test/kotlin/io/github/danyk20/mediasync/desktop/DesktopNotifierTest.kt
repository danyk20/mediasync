/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.core.model.DeviceId
import io.github.danyk20.mediasync.core.model.DeviceRole
import io.github.danyk20.mediasync.sync.android.Peer
import io.github.danyk20.mediasync.sync.android.ProducerState
import io.github.danyk20.mediasync.sync.android.QuietAlertMemory
import io.github.danyk20.mediasync.sync.android.ReceivedSession
import io.github.danyk20.mediasync.sync.android.ReceiverState
import io.github.danyk20.mediasync.sync.android.RelayLevel
import io.github.danyk20.mediasync.sync.android.RelayUsage
import io.github.danyk20.mediasync.sync.android.SyncFailure
import io.github.danyk20.mediasync.sync.engine.SyncResult
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.ExperimentalCoroutinesApi
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class DesktopNotifierTest {
    private val savedLocale: Locale = Locale.getDefault()

    @BeforeEach
    fun englishFirst() {
        Locale.setDefault(Locale.ENGLISH)
    }

    @AfterEach
    fun restoreLocale() {
        Locale.setDefault(savedLocale)
    }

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
    fun `the texts name the other device and count the photos and videos`() = runBlocking<Unit> {
        DesktopNotice.Sent(1, "Kitchen Mac").text().second shouldBe "Sent 1 photo or video to Kitchen Mac."
        DesktopNotice.Sent(3, null).text().second shouldBe "Sent 3 photos and videos to the other device."
        DesktopNotice.Received(3, null).text().second shouldBe "Received 3 photos and videos from the other device."
        DesktopNotice.Received(1, "Work PC").text().second shouldBe "Received 1 photo or video from Work PC."
        DesktopNotice.SyncFailed(SyncFailure.CONNECTION_LOST, "Kitchen Mac").text().second shouldBe
            "The connection to Kitchen Mac dropped. Nothing is lost: the next sync continues where this one stopped."
    }

    @Test
    fun `a quiet computer is told once, and a new sync re-arms it`() = runBlocking<Unit> {
        val memory = FakeQuietMemory()
        var lastSync = DAY_0 - 9 * DAY
        var nowMillis = DAY_0
        val alerts = quietAlerts(memory, peers = { listOf(peer(lastSeen = lastSync)) }, now = { nowMillis })

        alerts.check() shouldBe listOf(DesktopNotice.QuietSender("Kitchen Mac", 7, 9))
        alerts.check().shouldBeEmpty()

        // A new sync moves the reference: a new quiet spell is told again.
        lastSync = DAY_0 - 1 * DAY
        nowMillis = DAY_0 + 6 * DAY
        alerts.check() shouldBe listOf(DesktopNotice.QuietSender("Kitchen Mac", 7, 7))
    }

    @Test
    fun `a computer paired before the check counts from the first check, not from the pairing`() = runBlocking<Unit> {
        val memory = FakeQuietMemory()
        val alerts = quietAlerts(memory, peers = { listOf(peer(lastSeen = null, pairedAt = 0)) }, now = { DAY_0 })

        alerts.check().shouldBeEmpty()
        memory.sinceMillis shouldBe DAY_0
        quietAlerts(memory, peers = { listOf(peer(lastSeen = null, pairedAt = 0)) }, now = { DAY_0 + 6 * DAY })
            .check().shouldBeEmpty()
        quietAlerts(memory, peers = { listOf(peer(lastSeen = null, pairedAt = 0)) }, now = { DAY_0 + 7 * DAY })
            .check() shouldBe listOf(DesktopNotice.QuietSender("Kitchen Mac", 7, 7))
    }

    @Test
    fun `nothing is checked while the alert doesn't apply, and nothing is remembered`() = runBlocking<Unit> {
        val memory = FakeQuietMemory()
        val alerts = quietAlerts(memory, daysIfAlerting = { null }, now = { DAY_0 })

        alerts.check().shouldBeEmpty()
        memory.sinceMillis.shouldBeNull()
        memory.told.shouldBeEmpty()
    }

    @Test
    fun `while notifications are off nothing is told or remembered, and it is told when they're on`() =
        runBlocking<Unit> {
            val memory = FakeQuietMemory()
            var on = false
            val alerts = quietAlerts(memory, enabled = { on }, now = { DAY_0 })

            alerts.check().shouldBeEmpty()
            memory.told.shouldBeEmpty()

            on = true
            alerts.check() shouldBe listOf(DesktopNotice.QuietSender("Kitchen Mac", 7, 9))
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `the daily check tells a quiet computer on the day its spell is up, not again`() = runTest {
        val start = DAY_0
        val alerts = quietAlerts(
            FakeQuietMemory(),
            peers = { listOf(peer(lastSeen = start)) },
            now = { start + testScheduler.currentTime },
        )
        val notices = mutableListOf<DesktopNotice>()
        backgroundScope.launch { quietSenderNotices(alerts).collect { notices += it } }

        runCurrent()
        notices.shouldBeEmpty()
        advanceTimeBy(8 * DAY)
        runCurrent()

        notices shouldBe listOf(DesktopNotice.QuietSender("Kitchen Mac", 7, 7))
    }

    @Test
    fun `quiet senders' notices come through the notifier`() = runBlocking<Unit> {
        val notices = notifier(
            quiet = flowOf(DesktopNotice.QuietSender("Work PC", 3, 4)),
        ).notices().toList()

        notices shouldBe listOf(DesktopNotice.QuietSender("Work PC", 3, 4))
    }

    @Test
    fun `the quiet sender text names the computer and counts the days`() = runBlocking<Unit> {
        DesktopNotice.QuietSender("Work PC", 14, 16).text() shouldBe
            ("Not synced for 14 days" to "Work PC hasn't synced in 16 days.")
    }

    @Test
    fun `the quiet-sender memory keeps what was told and the first check across a restart`(@TempDir dir: Path) {
        val file = dir.resolve("quiet.properties")
        FileQuietAlertMemory(file).apply {
            setSince(DAY_0)
            write(DEVICE, DAY_0 - 9 * DAY)
        }

        FileQuietAlertMemory(file).since() shouldBe DAY_0
        FileQuietAlertMemory(file).read() shouldBe mapOf(DEVICE to DAY_0 - 9 * DAY)
    }

    @Test
    fun `a damaged quiet-sender memory keeps nothing it can't read`(@TempDir dir: Path) {
        val file = dir.resolve("quiet.properties")
        Files.writeString(file, "told.not-a-device=5\ntold.${DEVICE.hex}=soon\n")

        FileQuietAlertMemory(file).read().shouldBeEmpty()
    }

    private fun quietAlerts(
        memory: QuietAlertMemory,
        daysIfAlerting: suspend () -> Int? = { 7 },
        peers: suspend () -> List<Peer> = { listOf(peer(lastSeen = DAY_0 - 9 * DAY)) },
        enabled: () -> Boolean = { true },
        now: () -> Long,
    ) = QuietSenderAlerts(daysIfAlerting, peers, memory, enabled, now)

    private fun peer(lastSeen: Long?, pairedAt: Long = DAY_0 - 30 * DAY) = Peer(
        id = DEVICE,
        name = "Kitchen Mac",
        role = DeviceRole.PRODUCER,
        pairedAtMillis = pairedAt,
        lastAddress = null,
        lastSeenMillis = lastSeen,
    )

    private class FakeQuietMemory : QuietAlertMemory {
        var sinceMillis: Long? = null
        var told: Map<DeviceId, Long> = emptyMap()

        override fun since(): Long? = sinceMillis

        override fun setSince(atMillis: Long) {
            sinceMillis = atMillis
        }

        override fun read(): Map<DeviceId, Long> = told

        override fun write(id: DeviceId, lastSyncMillis: Long) {
            told = told + (id to lastSyncMillis)
        }
    }

    fun `every failure reason has a real message that names the peer when it takes one`() = runBlocking<Unit> {
        val named = setOf(
            SyncFailure.UNREACHABLE,
            SyncFailure.CONNECTION_LOST,
            SyncFailure.NOT_ALLOWED,
            SyncFailure.INCOMPATIBLE,
            SyncFailure.TURBO_UNREACHABLE,
            SyncFailure.TURBO_NOT_SET_UP,
        )
        for (reason in SyncFailure.entries) {
            val message = DesktopNotice.SyncFailed(reason, "Kitchen Mac").text().second
            message.isBlank() shouldBe false
            // Never the raw enum name, as the old fallback printed it ("turbo unreachable").
            message.lowercase().contains(reason.name.lowercase().replace('_', ' ')) shouldBe false
            message.contains("Kitchen Mac") shouldBe (reason in named)
        }
    }

    @Test
    fun `a missing peer name reads naturally`() = runBlocking<Unit> {
        DesktopNotice.SyncFailed(SyncFailure.UNREACHABLE, null).text().second shouldBe
            "Couldn't find the other device. Check that both devices are on the same network and " +
            "MediaSync is open on it."
        DesktopNotice.SyncFailed(SyncFailure.NOT_PAIRED, null).text().second shouldBe
            "No receiving device is paired yet."
    }

    @Test
    fun `every relay level has a title and a body`() = runBlocking<Unit> {
        for (level in listOf(RelayLevel.HIGH, RelayLevel.NEARLY_USED_UP, RelayLevel.USED_UP)) {
            val (title, body) = DesktopNotice.RelayLow(level, HIGH_USED, FREE, LIMIT, 0L).text()
            title.isBlank() shouldBe false
            body.isBlank() shouldBe false
        }
        DesktopNotice.RelayLow(RelayLevel.NEARLY_USED_UP, HIGH_USED, FREE, LIMIT, 0L).text().second shouldBe
            "Internet sync stops using the relay at 11 GB this month, so it stays free. " +
            "Devices that can connect directly, and Wi-Fi, still sync."
    }

    @Test
    fun `the texts follow the computer's language`() = runBlocking<Unit> {
        Locale.setDefault(Locale.GERMAN)

        DesktopNotice.Sent(1, "Kitchen Mac").text().first shouldBe "Synchronisierung abgeschlossen"
        DesktopNotice.Sent(1, "Kitchen Mac").text().second shouldBe "1 Foto oder Video an Kitchen Mac gesendet."
    }

    private fun notifier(
        receiver: Flow<ReceiverState> = emptyFlow(),
        relayMemory: RelayAlertMemory = FakeRelayMemory(),
        quiet: Flow<DesktopNotice> = emptyFlow(),
    ) = DesktopNotifier(
        sender = emptyFlow(),
        receiver = receiver,
        peerName = { "Kitchen Mac" },
        enabled = { true },
        relayMemory = relayMemory,
        quiet = quiet,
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
        val DEVICE = DeviceId.of(ByteArray(32) { 7 })
        const val DAY_0 = 1_790_000_000_000L
        const val DAY = 86_400_000L
        const val FREE = 10_000_000_000L
        const val LIMIT = 11_000_000_000L
        const val HIGH_USED = 8_500_000_000L
        const val NEARLY_USED = 10_500_000_000L
    }
}
