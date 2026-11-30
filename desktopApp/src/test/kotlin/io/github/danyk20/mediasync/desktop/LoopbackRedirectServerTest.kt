/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.BindException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.Socket
import java.net.URI
import java.util.concurrent.TimeUnit
import org.junit.jupiter.api.Test

class LoopbackRedirectServerTest {

    private fun get(port: Int, path: String, method: String = "GET"): HttpURLConnection =
        (URI("http://127.0.0.1:$port$path").toURL().openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = TIMEOUT_MILLIS
            readTimeout = TIMEOUT_MILLIS
        }

    @Test
    fun `listens on the loopback address only and says where the browser comes back to`() {
        LoopbackRedirectServer(port = 0).use { server ->
            server.redirectUri shouldBe "http://127.0.0.1:${server.port}/callback"
            server.answer.isDone.shouldBeFalse()
            Socket(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), server.port).use {
                it.isConnected.shouldBeTrue()
            }
        }
    }

    @Test
    fun `the callback completes the answer with the query as it came and says nothing back`() {
        LoopbackRedirectServer(port = 0).use { server ->
            val connection = get(server.port, "/callback?code=secret-code&state=secret-state")

            connection.responseCode shouldBe 200
            val page = connection.inputStream.bufferedReader().readText()
            page shouldNotContain "secret-code"
            page shouldNotContain "secret-state"
            connection.getHeaderField("Cache-Control") shouldBe "no-store"

            server.answer.get(TIMEOUT_MILLIS.toLong(), TimeUnit.MILLISECONDS) shouldBe
                "http://127.0.0.1:${server.port}/callback?code=secret-code&state=secret-state"
        }
    }

    @Test
    fun `a path that only starts with the callback path, or a callback without an answer, is refused and waits on`() {
        LoopbackRedirectServer(port = 0).use { server ->
            get(server.port, "/callbackX?code=x&state=y").responseCode shouldBe 400
            get(server.port, "/callback").responseCode shouldBe 400
            get(server.port, "/callback?code=x").responseCode shouldBe 400 // No state.
            get(server.port, "/callback?state=y").responseCode shouldBe 400 // Neither code nor error.
            server.answer.isDone.shouldBeFalse()

            get(server.port, "/callback?state=y&error=access_denied").responseCode shouldBe 200
            server.answer.get(TIMEOUT_MILLIS.toLong(), TimeUnit.MILLISECONDS) shouldBe
                "http://127.0.0.1:${server.port}/callback?state=y&error=access_denied"
        }
    }

    @Test
    fun `another path is not found and does not answer`() {
        LoopbackRedirectServer(port = 0).use { server ->
            get(server.port, "/elsewhere?code=x").responseCode shouldBe 404
            server.answer.isDone.shouldBeFalse()
        }
    }

    @Test
    fun `only GET answers, and a Host other than the loopback address is refused`() {
        LoopbackRedirectServer(port = 0).use { server ->
            get(server.port, "/callback?code=x", method = "POST").responseCode shouldBe 405
            server.answer.isDone.shouldBeFalse()

            val status = Socket(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), server.port).use { socket ->
                socket.getOutputStream().write(
                    "GET /callback?code=x HTTP/1.1\r\nHost: evil.example\r\nConnection: close\r\n\r\n".toByteArray(),
                )
                BufferedReader(InputStreamReader(socket.getInputStream())).readLine()
            }
            status shouldContain "400"
            server.answer.isDone.shouldBeFalse()
        }
    }

    @Test
    fun `an answer that never comes times out with null`() {
        LoopbackRedirectServer(port = 0, timeoutMillis = 50).use { server ->
            server.answer.get(TIMEOUT_MILLIS.toLong(), TimeUnit.MILLISECONDS) shouldBe null
        }
    }

    @Test
    fun `closing before an answer cancels it, so nothing is called for it`() {
        val server = LoopbackRedirectServer(port = 0)
        val port = server.port
        server.close()

        server.answer.isCancelled.shouldBeTrue()
        var rebound = false
        LoopbackRedirectServer(port = port).use { rebound = true }
        rebound.shouldBeTrue()
    }

    @Test
    fun `a port in use is a bind failure, not a listener`() {
        LoopbackRedirectServer(port = 0).use { first ->
            val failure = runCatching { LoopbackRedirectServer(port = first.port) }.exceptionOrNull()
            (failure is BindException).shouldBeTrue()
        }
    }

    @Test
    fun `the listener turns a busy port into a clear message`() {
        LoopbackRedirectServer(port = 0).use { first ->
            val failure = runCatching {
                LoopbackSignInListener(port = first.port).listen(first.redirectUri) { }
            }.exceptionOrNull()
            (failure is IOException).shouldBeTrue()
            failure?.message.orEmpty() shouldContain "in use"
        }
    }

    private companion object {
        const val TIMEOUT_MILLIS = 5_000
    }
}
