/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.core.model.DeviceRole
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** What a copy without a window answers: window commands say so, and a pairing from a link needs `--yes`. */
class HeadlessHandlerTest {
    @TempDir
    lateinit var directory: Path

    private val graphs = TestGraphs()
    private val commands = AppCommands()
    private val lines = CopyOnWriteArrayList<String>()
    private val errors = CopyOnWriteArrayList<String>()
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

    private fun handle(role: DeviceRole?, vararg arguments: String): Int = runBlocking {
        val graph = graphs.create(directory.resolve("data"))
        role?.let { graph.settings.setRole(it) }
        DesktopCommandHandler(graph, commands, headless = true).handle(arguments.toList(), output)
    }

    @Test
    fun showSaysThereIsNoWindowAndDoesNotOpenOne() {
        var shown = 0
        commands.showWindow = { shown++ }
        handle(DeviceRole.CONSUMER, "show") shouldBe CliExit.OK
        lines.single() shouldContain "runs without a window"
        shown shouldBe 0
    }

    @Test
    fun aBackgroundStartChangesNothingAndSaysNothing() {
        handle(DeviceRole.CONSUMER, "--background") shouldBe CliExit.OK
        lines.isEmpty() shouldBe true
    }

    @Test
    fun aPairingLinkNeedsYesWithoutAWindow() {
        handle(DeviceRole.PRODUCER, "pair", link) shouldBe CliExit.FAILED
        errors.single() shouldBe "This instance has no window. Use: mediasync pair <link> --yes"
        commands.openedLink.value shouldBe null
    }

    @Test
    fun headlessStartWhileRunningSaysSo() {
        handle(DeviceRole.CONSUMER, "--headless") shouldBe CliExit.OK
        lines shouldContain "MediaSync is already running"
    }
}
