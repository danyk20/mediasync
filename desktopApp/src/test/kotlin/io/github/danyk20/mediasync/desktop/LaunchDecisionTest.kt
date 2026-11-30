/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test

/** Who answers a command: a running copy (forwarded to), or this process (which starts the app), or nobody. */
class LaunchDecisionTest {
    private val folder: Path = Files.createTempDirectory(Paths.get("/tmp"), "mdl")
    private val socket = folder.resolve("control.sock")
    private val token = folder.resolve("control.token")
    private val lock = folder.resolve("control.lock")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val heldLocks = mutableListOf<InstanceLock>()
    private val out = mutableListOf<String>()
    private val err = mutableListOf<String>()
    private val pauses = mutableListOf<Long>()

    @AfterEach
    fun tearDown() {
        heldLocks.forEach(InstanceLock::close)
        scope.cancel()
        folder.toFile().deleteRecursively()
    }

    private fun decision() = LaunchDecision(
        ControlClient(socket, token),
        lock,
        out = out::add,
        err = err::add,
        pause = pauses::add,
    )

    private fun decide(command: CliCommand, vararg arguments: String): Launch =
        decision().decide(arguments.toList(), command)

    @Test
    fun `a running copy answers the command, and this process starts nothing`() {
        val server = ControlServer(
            socket,
            token,
            ControlHandler { _, output ->
                output.out("hello from the running copy")
                4
            },
            scope,
        )
        server.start()
        try {
            decide(CliCommand.Status(), "status") shouldBe Launch.Forwarded(4)
            out shouldBe listOf("hello from the running copy")
            pauses.isEmpty() shouldBe true
        } finally {
            server.close()
        }
    }

    @Test
    fun `status with nothing running says so and exits with 2`() {
        decide(CliCommand.Status(), "status") shouldBe Launch.Failed(CliExit.NOT_RUNNING, LaunchDecision.NOT_RUNNING)
    }

    @Test
    fun `quit with nothing running exits with 0`() {
        decide(CliCommand.Quit, "quit") shouldBe Launch.Failed(CliExit.OK, LaunchDecision.NOT_RUNNING)
    }

    @Test
    fun `a pairing link with nothing running starts the app with the link to confirm`() {
        val link = "mediasync://pair?v=1&id=${"ab".repeat(32)}&t=AAECAwQFBgcICQoLDA0ODw&a=192.168.1.2:47420&n=Laptop"
        val launch = decide(CliCommand.Pair(link), "pair", link)
        val start = launch.shouldBeInstanceOf<Launch.StartHere>()
        heldLocks += start.lock
        start.initialLink shouldBe link
    }

    @Test
    fun `show with nothing running starts the app`() {
        val launch = decide(CliCommand.Show(), "")
        val start = launch.shouldBeInstanceOf<Launch.StartHere>()
        heldLocks += start.lock
        start.initialLink shouldBe null
    }

    @Test
    fun `another copy that holds the lock but never answers gives exit 3 after waiting`() {
        val other = InstanceLock.tryAcquire(lock) ?: error("the lock is free in a new folder")
        heldLocks += other
        decide(CliCommand.Show(), "") shouldBe Launch.Failed(CliExit.NO_ANSWER, LaunchDecision.STARTING_NO_ANSWER)
        pauses.isNotEmpty() shouldBe true
    }
}
