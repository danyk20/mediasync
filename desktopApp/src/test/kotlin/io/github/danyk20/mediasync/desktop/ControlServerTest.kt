/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.Channels
import java.nio.channels.SocketChannel
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test

/**
 * The command line's socket end to end: the server answers real requests from the [ControlClient] over a Unix socket in
 * a short temporary folder (the folder of the test's own temporary directory may be too long for a socket path).
 */
class ControlServerTest {
    private val folder: Path = Files.createTempDirectory(Paths.get("/tmp"), "mscl")
    private val socket = folder.resolve("control.sock")
    private val token = folder.resolve("control.token")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val servers = mutableListOf<ControlServer>()

    @AfterEach
    fun tearDown() {
        servers.forEach(ControlServer::close)
        scope.cancel()
        folder.toFile().deleteRecursively()
    }

    private fun server(timeoutMillis: Long = 5_000L, handler: ControlHandler): ControlServer =
        ControlServer(socket, token, handler, scope, timeoutMillis).also {
            it.start()
            servers += it
        }

    private fun connect(tokenFile: Path = token): ControlSession =
        ControlClient(socket, tokenFile).connect().shouldNotBeNull()

    @Test
    fun `answers arrive as lines and the exit code is the handler's`() {
        var received: List<String> = emptyList()
        server { arguments, output ->
            received = arguments
            output.out("first line")
            output.out("second\nthird")
            output.err("a warning")
            7
        }
        val out = mutableListOf<String>()
        val err = mutableListOf<String>()
        val session = connect()
        val code = session.run(listOf("status", "a b", "ünï", "+plus&"), out::add, err::add)
        session.close()

        code shouldBe 7
        out shouldBe listOf("first line", "second", "third")
        err shouldBe listOf("a warning")
        received shouldBe listOf("status", "a b", "ünï", "+plus&")
    }

    @Test
    fun `a client with the wrong token is refused and the handler does not run`() {
        val ran = AtomicBoolean(false)
        server { _, _ ->
            ran.set(true)
            0
        }
        val other = folder.resolve("other.token")
        Files.writeString(other, "not-the-token")
        val err = mutableListOf<String>()
        val session = connect(tokenFile = other)
        val code = session.run(listOf("quit"), {}, err::add)
        session.close()

        code shouldBe CliExit.NO_ANSWER
        err shouldBe listOf("Not allowed: this command line is not MediaSync's")
        ran.get() shouldBe false
    }

    @Test
    fun `a stale socket file of a crashed copy is replaced`() {
        Files.writeString(socket, "left over")
        server { _, output ->
            output.out("up")
            0
        }
        val out = mutableListOf<String>()
        val session = connect()
        session.run(emptyList(), out::add, {}) shouldBe 0
        session.close()
        out shouldBe listOf("up")
    }

    @Test
    fun `closing the server removes the socket and the token`() {
        val server = server { _, _ -> 0 }
        Files.exists(socket) shouldBe true
        Files.exists(token) shouldBe true
        server.close()
        Files.exists(socket) shouldBe false
        Files.exists(token) shouldBe false
    }

    @Test
    fun `when the client goes away, the command is cancelled`() {
        val started = CountDownLatch(1)
        val cancelled = CountDownLatch(1)
        server { _, _ ->
            started.countDown()
            try {
                awaitCancellation()
            } finally {
                cancelled.countDown()
            }
            0
        }
        val session = connect()
        val worker = thread(isDaemon = true) { session.run(listOf("sync-now"), {}, {}) }
        started.await(WAIT_SECONDS, TimeUnit.SECONDS) shouldBe true
        session.close()

        cancelled.await(WAIT_SECONDS, TimeUnit.SECONDS) shouldBe true
        worker.join(WAIT_MILLIS)
    }

    @Test
    fun `a connection that sends nothing is dropped after the timeout`() {
        server(timeoutMillis = 100L) { _, _ -> 0 }
        val channel = SocketChannel.open(java.net.StandardProtocolFamily.UNIX)
        channel.connect(java.net.UnixDomainSocketAddress.of(socket))
        val closedByServer = CountDownLatch(1)
        thread(isDaemon = true) {
            // A read that fails (the socket closed under it) is not the server dropping us: nothing to report.
            runCatching {
                if (java.nio.channels.Channels.newInputStream(channel).read() == -1) closedByServer.countDown()
            }
        }
        closedByServer.await(WAIT_SECONDS, TimeUnit.SECONDS) shouldBe true
        channel.close()
    }

    @Test
    fun `a request line over the limit is refused and the server keeps serving`() {
        val ran = AtomicBoolean(false)
        server { _, output ->
            ran.set(true)
            output.out("ok")
            0
        }
        // A megabyte with no line break: the server stops reading at its limit and closes the connection.
        rawExchange(ByteArray(1024 * 1024) { 'a'.code.toByte() })
        ran.get() shouldBe false

        val out = mutableListOf<String>()
        val session = connect()
        session.run(emptyList(), out::add, {}) shouldBe 0
        session.close()
        out shouldBe listOf("ok")
    }

    @Test
    fun `arguments that are not valid URL encoding get a bad request answer`() {
        server { _, _ -> 0 }
        val secret = Files.readString(token).trim()
        rawExchange("$secret %zz\n".toByteArray(UTF_8)) shouldBe listOf("E Bad request", "X 1")
    }

    @Test
    fun `a socket folder that is a symbolic link is refused, and no token is written`() {
        val real = Files.createDirectory(folder.resolve("real"))
        val other = Files.createTempDirectory(Paths.get("/tmp"), "mscl-data")
        try {
            val link = Files.createSymbolicLink(folder.resolve("link"), real)
            val linkedSocket = link.resolve("control.sock")
            val failure = runCatching {
                ControlServer(linkedSocket, other.resolve("control.token"), ControlHandler { _, _ -> 0 }, scope).start()
            }.exceptionOrNull()
            (failure is IllegalStateException) shouldBe true
            Files.exists(other.resolve("control.token")) shouldBe false
        } finally {
            other.toFile().deleteRecursively()
        }
    }

    /** Sends [payload] on a raw connection and returns the lines the server answers with, then closes. */
    private fun rawExchange(payload: ByteArray): List<String> {
        val channel = SocketChannel.open(StandardProtocolFamily.UNIX)
        return try {
            channel.connect(UnixDomainSocketAddress.of(socket))
            // The server may close its end before the whole payload is written: that is the refusal itself.
            runCatching { channel.write(ByteBuffer.wrap(payload)) }
            BufferedReader(InputStreamReader(Channels.newInputStream(channel), UTF_8)).readLines()
        } finally {
            channel.close()
        }
    }

    @Test
    fun `no socket and no token is no answer`() {
        ControlClient(socket, token).connect().shouldBeNull()
    }

    @Test
    fun `a token that is empty is no answer`() {
        server { _, _ -> 0 }
        Files.writeString(token, "  ")
        ControlClient(socket, token).connect().shouldBeNull()
    }

    private companion object {
        const val WAIT_SECONDS = 10L
        const val WAIT_MILLIS = 5_000L
    }
}
