/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.core.model.DeviceRole
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** What the running app does for each command line request, on temporary graphs. */
class DesktopCommandHandlerTest {
    @TempDir
    lateinit var directory: Path

    private val graphs = TestGraphs()
    private val commands = AppCommands()
    private val lines = mutableListOf<String>()
    private val errors = mutableListOf<String>()
    private val output = object : ControlOutput {
        override fun out(text: String) {
            lines += text
        }

        override fun err(text: String) {
            errors += text
        }
    }

    private val link = "mediasync://pair?v=1&id=${"ab".repeat(
        32,
    )}&t=AAECAwQFBgcICQoLDA0ODw&a=192.168.1.2:47420&n=Laptop"

    @AfterEach
    fun shutDownGraphs() = graphs.shutDown()

    private fun graph(role: DeviceRole?) = graphs.create(directory.resolve("data")).also { graph ->
        runBlocking {
            if (role != null) graph.settings.setRole(role)
        }
    }

    private fun handle(graph: DesktopGraph, vararg arguments: String): Int = runBlocking {
        DesktopCommandHandler(graph, commands).handle(arguments.toList(), output)
    }

    @Test
    fun `status says what the computer is doing, and no role is chosen yet`() {
        val graph = graph(role = null)
        handle(graph, "status") shouldBe CliExit.OK
        lines.first() shouldBe "MediaSync ${AppVersion.current}"
        lines shouldContain "Role: not chosen yet"
    }

    @Test
    fun `status as JSON is one line with the role`() {
        val graph = graph(DeviceRole.CONSUMER)
        handle(graph, "status", "--json") shouldBe CliExit.OK
        lines.size shouldBe 1
        lines.single() shouldStartWith "{\"version\":"
        lines.single() shouldContain "\"role\":\"receiver\""
        lines.single() shouldContain "\"paired\":0"
    }

    @Test
    fun `show opens the window, and show with background changes nothing`() {
        val graph = graph(DeviceRole.CONSUMER)
        var shown = 0
        commands.showWindow = { shown++ }
        handle(graph, "show") shouldBe CliExit.OK
        handle(graph, "--background") shouldBe CliExit.OK
        shown shouldBe 1
    }

    @Test
    fun `sync-now is for a sending computer only`() {
        val graph = graph(DeviceRole.CONSUMER)
        handle(graph, "sync-now") shouldBe CliExit.FAILED
        errors shouldBe listOf("Only a sending computer can sync now")
    }

    @Test
    fun `pair on a sending computer opens the confirmation in the window`() {
        val graph = graph(DeviceRole.PRODUCER)
        var shown = 0
        commands.showWindow = { shown++ }
        handle(graph, "pair", link) shouldBe CliExit.OK
        commands.openedLink.value shouldBe link
        shown shouldBe 1
        lines shouldContain "Opened the pairing screen. Confirm the pairing in the MediaSync window."
    }

    @Test
    fun `pair on a receiving computer is refused and nothing is opened`() {
        val graph = graph(DeviceRole.CONSUMER)
        handle(graph, "pair", link) shouldBe CliExit.FAILED
        commands.openedLink.value shouldBe null
        errors.single() shouldContain "Pairing links are for sending computers"
    }

    @Test
    fun `pair before a role is chosen asks to choose one`() {
        val graph = graph(role = null)
        handle(graph, "pair", link) shouldBe CliExit.FAILED
        commands.openedLink.value shouldBe null
        errors shouldBe listOf("Choose what this computer does first (open MediaSync).")
    }

    @Test
    fun `a text that is not a pairing link is refused`() {
        val graph = graph(DeviceRole.PRODUCER)
        handle(graph, "pair", "https://example.test") shouldBe CliExit.FAILED
        commands.openedLink.value shouldBe null
        errors shouldBe listOf(CliParser.NOT_A_LINK)
    }

    @Test
    fun `quit answers first and then quits the app`() {
        val graph = graph(DeviceRole.CONSUMER)
        val quit = CountDownLatch(1)
        val answeredFirst = AtomicBoolean(false)
        commands.quit = {
            answeredFirst.set(lines.contains("Quitting MediaSync"))
            quit.countDown()
        }
        handle(graph, "quit") shouldBe CliExit.OK
        quit.await(TIMEOUT_SECONDS, TimeUnit.SECONDS) shouldBe true
        answeredFirst.get() shouldBe true
    }

    private companion object {
        const val TIMEOUT_SECONDS = 10L
    }
}
