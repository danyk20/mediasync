/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.core.model.DeviceRole
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** `mediasync test-file` on a temporary computer: sizes, add, remove and the result, for its role. */
class TestFileCommandTest {
    @TempDir
    lateinit var directory: Path

    private val graphs = TestGraphs()

    @AfterEach
    fun shutDownGraphs() = graphs.shutDown()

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

    /** Runs `test-file [arguments]` on a new computer with [role] (its own data folder). */
    private fun run(role: DeviceRole, vararg arguments: String): Int = runBlocking {
        val graph = graphs.create(directory.resolve("data-${role.name}-${arguments.joinToString()}"))
        graph.settings.setRole(role)
        val request = (CliParser.parse(listOf("test-file") + arguments.toList()) as CliCommand.TestFile).request
        TestFileCommands(graph).run(request, output)
    }

    @Test
    fun aTestFileOfASizeIsAdded() {
        run(DeviceRole.PRODUCER, "5m") shouldBe CliExit.OK
        lines.single() shouldContain "Test file of 5.00 MB added"
        errors.isEmpty() shouldBe true
    }

    @Test
    fun badSizesAreRefused() {
        run(DeviceRole.PRODUCER, "abc") shouldBe CliExit.FAILED
        run(DeviceRole.PRODUCER, "0") shouldBe CliExit.FAILED
        run(DeviceRole.PRODUCER, "20g") shouldBe CliExit.FAILED
        run(DeviceRole.PRODUCER, "1k") shouldBe CliExit.FAILED
        errors.size shouldBe 4
    }

    @Test
    fun aReceivingComputerTakesNoTestFile() {
        run(DeviceRole.CONSUMER, "5m") shouldBe CliExit.FAILED
        errors.single() shouldBe "Only a sending computer takes a test file"
    }

    @Test
    fun removeReportsWhetherOneWasWaiting() {
        run(DeviceRole.PRODUCER, "--remove") shouldBe CliExit.OK
        lines.single() shouldBe "No test file was waiting"
    }

    @Test
    fun resultSaysWhenNoneIsThereYet() {
        run(DeviceRole.PRODUCER, "--result") shouldBe CliExit.OK
        lines.single() shouldBe "No test file yet"
    }
}
