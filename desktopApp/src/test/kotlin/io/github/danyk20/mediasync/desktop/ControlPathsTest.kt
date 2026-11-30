/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.kotest.matchers.comparables.shouldBeLessThanOrEqualTo
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.jupiter.api.Test

class ControlPathsTest {
    private val temp: Path = Paths.get("/tmp/ms-temp")

    private fun bytes(path: Path) = path.toString().toByteArray(StandardCharsets.UTF_8).size

    @Test
    fun `a short data folder keeps the socket in it`() {
        val root = Paths.get("/tmp/short-root")
        ControlPaths.socketFor(root, temp) shouldBe root.resolve("control.sock")
    }

    @Test
    fun `a long data folder puts the socket in the temporary folder, within the socket path limit`() {
        val root = Paths.get("/Users/someone/" + "a".repeat(150))
        val socket = ControlPaths.socketFor(root, temp)
        socket.parent.parent shouldBe temp
        socket.fileName.toString() shouldBe "control.sock"
        bytes(socket) shouldBeLessThanOrEqualTo 100
    }

    @Test
    fun `the fallback is the same for the same folder and differs between folders`() {
        val root = Paths.get("/Users/someone/" + "a".repeat(150))
        ControlPaths.socketFor(root, temp) shouldBe ControlPaths.socketFor(root, temp)
        val other = Paths.get("/Users/other/" + "a".repeat(150))
        ControlPaths.socketFor(other, temp) shouldNotBe ControlPaths.socketFor(root, temp)
    }

    @Test
    fun `a short data folder with spaces in its name binds where the path says`() {
        // Short enough for the socket to stay in the folder, and with a space like "Application Support".
        val root = Files.createTempDirectory(Paths.get("/tmp"), "ms sp")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val socket = ControlPaths.socketFor(root)
            socket shouldBe root.resolve("control.sock")
            val server = ControlServer(socket, root.resolve("control.token"), ControlHandler { _, _ -> 0 }, scope)
            server.start()
            Files.exists(socket) shouldBe true
            server.close()
        } finally {
            scope.cancel()
            root.toFile().deleteRecursively()
        }
    }
}
