/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.core.diagnostics.Diagnostics
import io.github.danyk20.mediasync.core.model.DeviceRole
import io.github.danyk20.mediasync.sync.android.ConsumerFacts
import io.github.danyk20.mediasync.sync.android.PairingResult
import io.github.danyk20.mediasync.sync.android.ProducerState
import io.github.danyk20.mediasync.sync.engine.PairingLink
import io.github.danyk20.mediasync.transport.rendezvous.FakeWorker
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.io.path.readBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import mockwebserver3.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/**
 * Two desktop computers in one JVM (M11 F1-B). They pair over loopback and sync once on the LAN, which gives the
 * receiver the pair's secret. Then the sender's known LAN addresses are dead, so the next sync goes through the
 * receiver's Worker, a [FakeWorker] here, with WebRTC between the two on loopback. The photo arrives intact, and the
 * signals the Worker relayed prove the path.
 */
class DesktopInternetSendReceiveTest {

    @TempDir
    lateinit var directory: Path

    private val graphs = TestGraphs()
    private val worker = FakeWorker()
    private val server = MockWebServer().apply {
        dispatcher = worker
        start()
    }

    @AfterEach
    fun shutDown() {
        graphs.shutDown()
        server.close()
    }

    /** A file the source takes for a JPEG, old enough not to count as still being written. */
    private fun photo(name: String, fill: Int): Path = directory.resolve("photos").resolve(name).also {
        Files.createDirectories(it.parent)
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
        Files.write(it, jpeg + ByteArray(JPEG_BODY_BYTES) { fill.toByte() })
        Files.setLastModifiedTime(it, FileTime.from(Instant.parse("2026-02-02T08:00:00Z")))
    }

    @Test
    fun `a photo sent over the internet through a Worker arrives intact`() = runBlocking<Unit> {
        val sender = graphs.create(directory.resolve("sender"), loopback = true)
        val receiver = graphs.create(directory.resolve("receiver"), loopback = true)
        sender.settings.setRole(DeviceRole.PRODUCER)
        receiver.settings.setRole(DeviceRole.CONSUMER)
        val workerUrl = server.url("/").toString().removeSuffix("/")
        receiver.settings.setRendezvousUrl(workerUrl)
        val a = photo("a.jpg", fill = 1)
        sender.folders.add(directory.resolve("photos"))

        receiver.receiver.hold("test")
        withTimeout(TIMEOUT_MILLIS) { receiver.receiver.state.first { it.listening } }
        val text = receiver.receiver.openPairing().shouldNotBeNull().toString()
        val approval = launch(Dispatchers.IO) {
            withTimeoutOrNull(TIMEOUT_MILLIS) { receiver.receiver.pendingApproval.first { it != null } }?.accept()
        }
        val pairing = withTimeout(TIMEOUT_MILLIS) {
            sender.producerSync.pair(PairingLink.parse(text).shouldNotBeNull())
        }
        pairing.shouldBeInstanceOf<PairingResult.Paired>()
        approval.join()

        // First sync on the LAN: the receiver learns the pair's secret from it, and then listens through the Worker.
        val first = withTimeout(TIMEOUT_MILLIS) { sender.producerSync.syncAndWait() }
        first.shouldBeInstanceOf<ProducerState.Idle>().lastResult.shouldNotBeNull().sent shouldBe 1
        receiver.receiver.refreshInternet(again = true)
        withTimeout(TIMEOUT_MILLIS) { while (worker.mailboxesOpened.get() == 0) delay(POLL_MILLIS) }

        // The sender's known LAN addresses for the receiver are dead, so only the Worker is left.
        val consumer = sender.peerStore.consumer().shouldNotBeNull()
        sender.peerStore.recordConsumer(
            consumer.id,
            ConsumerFacts(address = UNREACHABLE, wifiAddresses = listOf(UNREACHABLE), rendezvousUrl = workerUrl),
        )
        val b = photo("b.jpg", fill = 2)
        val logged = CopyOnWriteArrayList<String>()
        Diagnostics.install { area, message -> logged += "$area $message" }
        val sawInternet = AtomicBoolean(false)
        val watching = launch(Dispatchers.Default) {
            sender.producerSync.state.collect { state ->
                if (state is ProducerState.Syncing && state.internet) sawInternet.set(true)
            }
        }
        val second = withTimeout(TIMEOUT_MILLIS) { sender.producerSync.syncAndWait() }
        watching.cancel()
        second.shouldBeInstanceOf<ProducerState.Idle>().lastResult.shouldNotBeNull().sent shouldBe 1

        Files.walk(receiver.paths.inbox).use { walk ->
            val received = walk.filter { Files.isRegularFile(it) }.toList().map { it.readBytes().toList() }
            received.toSet() shouldBe setOf(a.readBytes().toList(), b.readBytes().toList())
        }
        // The sender was syncing over the internet, and the connection's signals went through the Worker.
        io.kotest.assertions.withClue(logged.joinToString("\n")) { sawInternet.get() shouldBe true }
        worker.relayed.isNotEmpty() shouldBe true
    }

    private companion object {
        const val TIMEOUT_MILLIS = 60_000L
        const val POLL_MILLIS = 50L
        const val JPEG_BODY_BYTES = 300

        /** A port nothing listens on: the sender's LAN addresses for the receiver are dead. */
        const val UNREACHABLE = "127.0.0.1:9"
    }
}
