/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.core.model.DeviceRole
import io.github.danyk20.mediasync.sync.android.PairingResult
import io.github.danyk20.mediasync.sync.engine.PairingDecision
import io.github.danyk20.mediasync.sync.engine.PairingLink
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/**
 * `pair --show` on a receiving computer and `pair <link> --yes` on a sending one, in one JVM over loopback. The
 * receiving side's answer is the [answer] the test gives where the terminal would ask.
 */
class PairShowTest {
    @TempDir
    lateinit var directory: Path

    private val graphs = TestGraphs()

    @AfterEach
    fun shutDownGraphs() = graphs.shutDown()

    /** The terminal, as a test sees it: what was printed, and what the person typed. */
    private class Terminal(var answer: String = "") : ControlOutput {
        val lines = CopyOnWriteArrayList<String>()
        val errors = CopyOnWriteArrayList<String>()
        val questions = CopyOnWriteArrayList<String>()

        override fun out(text: String) {
            lines += text
        }

        override fun err(text: String) {
            errors += text
        }

        override suspend fun ask(prompt: String): String {
            questions += prompt
            return answer
        }
    }

    private suspend fun awaitLink(terminal: Terminal): PairingLink {
        val text = withTimeout(TIMEOUT_MILLIS) {
            while (terminal.lines.none { it.startsWith("mediasync://pair?") }) delay(POLL_MILLIS)
            terminal.lines.first { it.startsWith("mediasync://pair?") }
        }
        return PairingLink.parse(text) ?: error("Not a pairing link: $text")
    }

    private fun setRoles(sender: DesktopGraph, receiver: DesktopGraph) = runBlocking {
        sender.settings.setRole(DeviceRole.PRODUCER)
        receiver.settings.setRole(DeviceRole.CONSUMER)
    }

    @Test
    fun withYesThePhonePairsAndTheCodeIsPrinted() = runBlocking<Unit> {
        val sender = graphs.create(directory.resolve("sender"), loopback = true)
        val receiver = graphs.create(directory.resolve("receiver"), loopback = true)
        setRoles(sender, receiver)
        val terminal = Terminal()
        coroutineScope {
            val shown = async(Dispatchers.IO) {
                PairingCommands(receiver).showCode(terminal, approveWithoutAsking = true)
            }
            val link = awaitLink(terminal)
            val result = withTimeout(TIMEOUT_MILLIS) { sender.producerSync.pair(link) }
            result.shouldBeInstanceOf<PairingResult.Paired>()
            shown.await() shouldBe CliExit.OK
        }
        terminal.questions.isEmpty() shouldBe true
        terminal.lines.any { it.startsWith("Scan this code") } shouldBe true
        terminal.lines.last() shouldContain "Paired with"
    }

    @Test
    fun withoutYesTheTerminalAsksAndAYesAllows() = runBlocking<Unit> {
        val sender = graphs.create(directory.resolve("sender"), loopback = true)
        val receiver = graphs.create(directory.resolve("receiver"), loopback = true)
        setRoles(sender, receiver)
        val terminal = Terminal(answer = "y")
        coroutineScope {
            val shown =
                async(Dispatchers.IO) { PairingCommands(receiver).showCode(terminal, approveWithoutAsking = false) }
            val link = awaitLink(terminal)
            withTimeout(TIMEOUT_MILLIS) { sender.producerSync.pair(link) }.shouldBeInstanceOf<PairingResult.Paired>()
            shown.await() shouldBe CliExit.OK
        }
        terminal.questions.size shouldBe 1
    }

    @Test
    fun aNoAnswerDeclinesAndTheSenderIsRefused() = runBlocking<Unit> {
        val sender = graphs.create(directory.resolve("sender"), loopback = true)
        val receiver = graphs.create(directory.resolve("receiver"), loopback = true)
        setRoles(sender, receiver)
        val terminal = Terminal(answer = "n")
        coroutineScope {
            val shown =
                async(Dispatchers.IO) { PairingCommands(receiver).showCode(terminal, approveWithoutAsking = false) }
            val link = awaitLink(terminal)
            val result = withTimeout(TIMEOUT_MILLIS) { sender.producerSync.pair(link) }
            result.shouldBeInstanceOf<PairingResult.Refused>().decision shouldBe PairingDecision.DECLINED
            shown.await() shouldBe CliExit.FAILED
        }
        terminal.errors.single() shouldBe "Declined"
    }

    @Test
    fun noTerminalAnswerAtAllIsADecline() = runBlocking<Unit> {
        val sender = graphs.create(directory.resolve("sender"), loopback = true)
        val receiver = graphs.create(directory.resolve("receiver"), loopback = true)
        setRoles(sender, receiver)
        val terminal = Terminal(answer = "")
        coroutineScope {
            val shown =
                async(Dispatchers.IO) { PairingCommands(receiver).showCode(terminal, approveWithoutAsking = false) }
            val link = awaitLink(terminal)
            withTimeout(TIMEOUT_MILLIS) { sender.producerSync.pair(link) }.shouldBeInstanceOf<PairingResult.Refused>()
            shown.await() shouldBe CliExit.FAILED
        }
    }

    @Test
    fun cancellingWithdrawsTheCodeAndStopsListening() = runBlocking<Unit> {
        val receiver = graphs.create(directory.resolve("receiver"), loopback = true)
        receiver.settings.setRole(DeviceRole.CONSUMER)
        val terminal = Terminal()
        val job = launch(Dispatchers.IO) { PairingCommands(receiver).showCode(terminal, approveWithoutAsking = true) }
        awaitLink(terminal)
        job.cancelAndJoin()

        // Cancelled: the code is withdrawn and the listening released, as nothing else holds it.
        receiver.receiver.state.first { !it.listening }
        // The receiver can show a code again afterwards.
        receiver.receiver.hold("again")
        receiver.receiver.openPairing().shouldBeInstanceOf<PairingLink>()
        receiver.receiver.release("again")
    }

    @Test
    fun aSendingComputerShowsNoCode() = runBlocking<Unit> {
        val sender = graphs.create(directory.resolve("sender"), loopback = true)
        sender.settings.setRole(DeviceRole.PRODUCER)
        val terminal = Terminal()
        PairingCommands(sender).showCode(terminal, approveWithoutAsking = true) shouldBe CliExit.FAILED
        terminal.errors.single() shouldContain "Only a receiving computer"
        terminal.lines.isEmpty() shouldBe true
    }

    @Test
    fun pairWithALinkThatIsNotOneIsRefused() = runBlocking<Unit> {
        val sender = graphs.create(directory.resolve("sender"), loopback = true)
        sender.settings.setRole(DeviceRole.PRODUCER)
        val terminal = Terminal()
        PairingCommands(sender).pairWithLink("https://example.test", terminal) shouldBe CliExit.FAILED
        terminal.errors.single() shouldBe CliParser.NOT_A_LINK
    }

    private companion object {
        const val TIMEOUT_MILLIS = 20_000L
        const val POLL_MILLIS = 20L
    }
}
