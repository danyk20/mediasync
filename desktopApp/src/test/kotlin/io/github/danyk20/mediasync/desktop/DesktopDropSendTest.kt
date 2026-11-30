/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.core.model.DeviceRole
import io.github.danyk20.mediasync.core.model.SendRange
import io.github.danyk20.mediasync.platform.desktop.FileDropQueue
import io.github.danyk20.mediasync.sync.android.PairingResult
import io.github.danyk20.mediasync.sync.engine.PairingLink
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.time.Instant
import kotlin.io.path.readBytes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.LocalDate
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/**
 * Dropping photos and videos on a sending computer, against a receiving one in the same JVM over loopback (as
 * [DesktopSendReceiveTest]): what is dropped is sent once, whatever the send range and the chosen folders say, and the
 * receiving computer refuses drops.
 */
class DesktopDropSendTest {

    @TempDir
    lateinit var directory: Path

    private val graphs = TestGraphs()

    @AfterEach
    fun shutDownGraphs() = graphs.shutDown()

    /** A file the source takes for a JPEG, old enough not to count as still being written. */
    private fun photo(relative: String, fill: Int): Path = directory.resolve("dropped").resolve(relative).also {
        Files.createDirectories(it.parent)
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
        Files.write(it, jpeg + ByteArray(JPEG_BODY_BYTES) { fill.toByte() })
        Files.setLastModifiedTime(it, FileTime.from(Instant.parse("2026-02-02T08:00:00Z")))
    }

    /** Every file in the receiver's inbox, by its path inside the inbox, with its bytes. */
    private fun inboxFiles(receiver: DesktopGraph): Map<String, List<Byte>> =
        Files.walk(receiver.paths.inbox).use { walk ->
            walk.filter { Files.isRegularFile(it) }
                .toList()
                .associate { receiver.paths.inbox.relativize(it).toString() to it.readBytes().toList() }
        }

    private suspend fun receivedCount(receiver: DesktopGraph): Int =
        receiver.database.receivedItemDao().observeCount().first()

    /** What the sending computer still has to send: the queue as it is on disk. */
    private fun queued(sender: DesktopGraph) = FileDropQueue(sender.paths.dropped).all()

    /** Pairs [sender] with [receiver] by the receiver's pairing link, as [DesktopSendReceiveTest] does. */
    private suspend fun CoroutineScope.pair(sender: DesktopGraph, receiver: DesktopGraph) {
        sender.settings.setRole(DeviceRole.PRODUCER)
        receiver.settings.setRole(DeviceRole.CONSUMER)
        receiver.receiver.hold("test")
        withTimeout(TIMEOUT_MILLIS) { receiver.receiver.state.first { it.listening } }
        val text = receiver.receiver.openPairing().shouldNotBeNull().toString()
        val approval = launch(Dispatchers.IO) {
            withTimeoutOrNull(TIMEOUT_MILLIS) { receiver.receiver.pendingApproval.first { it != null } }?.accept()
        }
        val link = PairingLink.parse(text).shouldNotBeNull()
        withTimeout(TIMEOUT_MILLIS) { sender.producerSync.pair(link) }.shouldBeInstanceOf<PairingResult.Paired>()
        approval.join()
    }

    /** Copies the folder [from] to [to], folders before what they hold. */
    private fun copyTree(from: Path, to: Path) {
        Files.walk(from).use { walk ->
            walk.forEach { source ->
                val target = to.resolve(from.relativize(source).toString())
                if (Files.isDirectory(source)) Files.createDirectories(target) else Files.copy(source, target)
            }
        }
    }

    /** Waits until [condition] holds, for [TIMEOUT_MILLIS] at most: the drop is sent in the background. */
    private suspend fun awaitTrue(condition: suspend () -> Boolean) = withTimeout(TIMEOUT_MILLIS) {
        while (!condition()) delay(POLL_MILLIS)
    }

    @Test
    fun `a dropped folder is sent once, whatever the range and folders say, and a drop again sends nothing`() =
        runBlocking<Unit> {
            val sender = graphs.create(directory.resolve("sender"), loopback = true)
            val receiver = graphs.create(directory.resolve("receiver"), loopback = true)
            pair(sender, receiver)
            // The range excludes the photos (dated 2026), and no folder is chosen: only the drop sends them.
            sender.settings.setSendRange(SendRange(from = LocalDate(2020, 1, 1), until = LocalDate(2020, 1, 2)))
            val a = photo("trip/a.jpg", fill = 1)
            val b = photo("trip/more/b.jpg", fill = 2)

            sender.dropSender.drop(listOf(directory.resolve("dropped"))) shouldBe
                DropResult.Queued(added = 2, alreadyQueued = 0, ignored = 0)
            // A round that fails leaves the queue for a later send: each wait starts one again when none is going.
            awaitTrue {
                if (!sender.dropSender.isSending()) sender.dropSender.sendQueued()
                receivedCount(receiver) == 2 && queued(sender).isEmpty()
            }
            val inbox = inboxFiles(receiver)
            inbox.values.toSet() shouldBe setOf(a.readBytes().toList(), b.readBytes().toList())

            // Dropped again: the receiver has them, so the queue empties without a send and nothing new arrives.
            sender.dropSender.drop(listOf(directory.resolve("dropped")))
            awaitTrue { queued(sender).isEmpty() }
            inboxFiles(receiver) shouldBe inbox
            receivedCount(receiver) shouldBe 2
        }

    @Test
    fun `files dropped while a sync runs are sent after it`() = runBlocking<Unit> {
        val sender = graphs.create(directory.resolve("sender"), loopback = true)
        val receiver = graphs.create(directory.resolve("receiver"), loopback = true)
        pair(sender, receiver)
        val first = photo("first/a.jpg", fill = 3)
        val second = photo("second/b.jpg", fill = 4)

        val running = launch { sender.producerSync.syncAndWait(manual = true) }
        sender.dropSender.drop(listOf(first))
        sender.dropSender.drop(listOf(second))
        running.join()

        awaitTrue { receivedCount(receiver) == 2 && queued(sender).isEmpty() }
        inboxFiles(receiver).values.toSet() shouldBe setOf(first.readBytes().toList(), second.readBytes().toList())
    }

    @Test
    fun `the queue survives a restart, and is sent when the sending computer starts again`() = runBlocking<Unit> {
        val sender = graphs.create(directory.resolve("sender"), loopback = true)
        val receiver = graphs.create(directory.resolve("receiver"), loopback = true)
        pair(sender, receiver)
        receiver.receiver.release("test") // Off: the drop waits in the queue.
        val kept = photo("kept/a.jpg", fill = 5)
        sender.dropSender.drop(listOf(kept)) shouldBe
            DropResult.Queued(added = 1, alreadyQueued = 0, ignored = 0)
        queued(sender) shouldBe listOf(kept.toAbsolutePath().normalize())
        awaitTrue { !sender.dropSender.isSending() } // The attempt to send ends before the app is shut down.

        // A restart is a new process, which the settings' data store allows. In this JVM, the data folder is copied.
        graphs.shutDown(sender)
        copyTree(directory.resolve("sender"), directory.resolve("restarted"))
        val restarted = graphs.create(directory.resolve("restarted"), loopback = true)
        queued(restarted) shouldBe listOf(kept.toAbsolutePath().normalize())
        receiver.receiver.hold("test")
        withTimeout(TIMEOUT_MILLIS) { receiver.receiver.state.first { it.listening } }

        restarted.dropSender.sendQueued() // What the sending part does when it starts.
        awaitTrue {
            if (!restarted.dropSender.isSending()) restarted.dropSender.sendQueued()
            receivedCount(receiver) == 1 && queued(restarted).isEmpty()
        }
        inboxFiles(receiver).values.toSet() shouldBe setOf(kept.readBytes().toList())
    }

    @Test
    fun `a file that failed to send is sent by the next Sync now, with no new drop or restart`() = runBlocking<Unit> {
        val sender = graphs.create(directory.resolve("sender"), loopback = true)
        val receiver = graphs.create(directory.resolve("receiver"), loopback = true)
        pair(sender, receiver)
        receiver.receiver.release("test") // Off: the first round fails and the file stays queued.
        val kept = photo("kept/a.jpg", fill = 7)
        sender.dropSender.drop(listOf(kept))
        awaitTrue { !sender.dropSender.isSending() }
        queued(sender) shouldBe listOf(kept.toAbsolutePath().normalize())

        receiver.receiver.hold("test")
        withTimeout(TIMEOUT_MILLIS) { receiver.receiver.state.first { it.listening } }
        // What Sync now does: the sync, then the drop queue is retried.
        sender.producerSync.syncNow(turbo = false)
        sender.dropSender.sendQueued()
        awaitTrue { receivedCount(receiver) == 1 && queued(sender).isEmpty() }
        inboxFiles(receiver).values.toSet() shouldBe setOf(kept.readBytes().toList())
    }

    @Test
    fun `a receiver that stays unreachable ends each run, so retries do not loop`() = runBlocking<Unit> {
        val sender = graphs.create(directory.resolve("sender"), loopback = true)
        val receiver = graphs.create(directory.resolve("receiver"), loopback = true)
        pair(sender, receiver)
        receiver.receiver.release("test")
        val kept = photo("kept/a.jpg", fill = 8)
        sender.dropSender.drop(listOf(kept))
        awaitTrue { !sender.dropSender.isSending() }

        repeat(3) {
            sender.dropSender.sendQueued() // Each sync retries it once, and the run ends when the round fails.
            awaitTrue { !sender.dropSender.isSending() }
        }
        queued(sender) shouldBe listOf(kept.toAbsolutePath().normalize())
        receivedCount(receiver) shouldBe 0
    }

    @Test
    fun `a receiving computer refuses drops, and nothing is queued`() = runBlocking<Unit> {
        val receiver = graphs.create(directory.resolve("receiver"))
        receiver.settings.setRole(DeviceRole.CONSUMER)

        receiver.dropSender.drop(listOf(photo("a/a.jpg", fill = 6))).shouldBeNull()

        queued(receiver).shouldBeEmpty()
    }

    @Test
    fun `a drop with no photo or video, or no paired receiver, says so and queues nothing`() = runBlocking<Unit> {
        val sender = graphs.create(directory.resolve("sender"))
        sender.settings.setRole(DeviceRole.PRODUCER)
        val notes = directory.resolve("notes.txt").also { Files.write(it, "text".toByteArray()) }

        sender.dropSender.drop(listOf(notes)) shouldBe
            DropResult.NothingToSend(ignored = 1)
        sender.dropSender.drop(listOf(photo("b/b.jpg", fill = 7))) shouldBe
            DropResult.NotPaired

        queued(sender).shouldBeEmpty()
    }

    @Test
    fun `a queue that cannot be written reports nothing queued, and sends nothing`() = runBlocking<Unit> {
        // A non-empty folder where the queue file goes: writing the queue fails.
        Files.createDirectories(directory.resolve("sender/dropped-files.txt")).resolve("kept").also {
            Files.write(it, JPEG_BYTE)
        }
        val sender = graphs.create(directory.resolve("sender"), loopback = true)
        val receiver = graphs.create(directory.resolve("receiver"), loopback = true)
        pair(sender, receiver)

        sender.dropSender.drop(listOf(photo("blocked/a.jpg", fill = 8))) shouldBe DropResult.NothingToSend(ignored = 0)
        awaitTrue { !sender.dropSender.isSending() }

        receivedCount(receiver) shouldBe 0
    }

    private companion object {
        const val TIMEOUT_MILLIS = 60_000L
        const val POLL_MILLIS = 100L
        const val JPEG_BODY_BYTES = 300
        val JPEG_BYTE = byteArrayOf(1)
    }
}
