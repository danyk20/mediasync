/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.github.danyk20.mediasync.core.diagnostics.Area
import io.github.danyk20.mediasync.core.diagnostics.Diagnostics
import io.github.danyk20.mediasync.feature.consumer.SignInListener
import java.io.IOException
import java.net.BindException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * The browser's way back to MediaSync on the computer (docs/PLAN.md §8.4): a one-shot HTTP listener on the loopback
 * address only, at [PORT], for the redirect of the sign-in with Cloudflare. [answer] completes with the address the
 * browser came back to (its query carries the code and state, which [io.github.danyk20.mediasync.transport.rendezvous.
 * CloudflareOAuth] checks), or with `null` after [timeoutMillis]. It never logs or echoes what it's given.
 *
 * The constructor throws [BindException] when [port] is in use; [port] 0 takes any free port (for tests).
 */
class LoopbackRedirectServer(port: Int = PORT, timeoutMillis: Long = TIMEOUT_MILLIS) : AutoCloseable {
    private val server: HttpServer = HttpServer.create(InetSocketAddress(LOOPBACK, port), 0)

    /** The port this listener is bound to (the chosen one, once started). */
    val port: Int get() = server.address.port

    /** The address this listener answers at, with the port it is bound to. */
    val redirectUri: String get() = "http://127.0.0.1:$port$PATH"

    /** The address the browser came back to, or `null` when nothing came in time. Cancelled by [close]. */
    val answer: CompletableFuture<String?> = CompletableFuture<String?>().also { future ->
        future.completeOnTimeout(null, timeoutMillis, TimeUnit.MILLISECONDS)
    }

    /** One daemon thread for the answers: they're few, and nothing else runs on it. */
    private val executor: ExecutorService = Executors.newSingleThreadExecutor { task ->
        Thread(task, "mediasync-sign-in").apply { isDaemon = true }
    }

    init {
        server.executor = executor
        server.createContext(PATH) { exchange -> handle(exchange) }
        server.start()
    }

    private fun handle(exchange: HttpExchange) {
        try {
            val query = exchange.requestURI.rawQuery
            when {
                exchange.requestMethod != "GET" -> respond(exchange, METHOD_NOT_ALLOWED, NOT_SIGN_IN)

                exchange.requestHeaders.getFirst(
                    "Host",
                ) != "127.0.0.1:$port" -> respond(exchange, BAD_REQUEST, NOT_SIGN_IN)

                // The context matches by prefix, so the path must be exactly PATH; an answer has its state and either
                // a code or an error. Anything else is refused, and the listener keeps waiting.
                exchange.requestURI.path != PATH || !isAnswer(query) -> respond(exchange, BAD_REQUEST, NOT_SIGN_IN)

                else -> {
                    // The query is passed on as it came, and never echoed back.
                    respond(exchange, OK, DONE)
                    Diagnostics.log(Area.RECEIVE, "Internet: the browser's sign-in answer came back")
                    answer.complete(redirectUri + "?$query")
                }
            }
        } catch (e: IOException) {
            Diagnostics.log(Area.RECEIVE, "Internet: the sign-in answer couldn't be answered", e)
        }
    }

    /** Whether [query] has the state and a code or an error, the parameters of an OAuth answer. */
    private fun isAnswer(query: String?): Boolean {
        val names = query.orEmpty().split('&').map { it.substringBefore('=') }.toSet()
        return "state" in names && ("code" in names || "error" in names)
    }

    private fun respond(exchange: HttpExchange, status: Int, text: String) {
        val body = PAGE.format(text).toByteArray(Charsets.UTF_8)
        exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
        exchange.responseHeaders.add("Cache-Control", "no-store")
        exchange.responseHeaders.add("Referrer-Policy", "no-referrer")
        exchange.responseHeaders.add("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'")
        exchange.sendResponseHeaders(status, body.size.toLong())
        exchange.responseBody.use { it.write(body) }
    }

    /** Stops listening. An answer that hasn't come is cancelled, so nothing is called for it. */
    override fun close() {
        answer.cancel(false)
        server.stop(0)
        executor.shutdownNow()
    }

    companion object {
        /** The desktop's redirect port, fixed: the OAuth client must list its address (infra/rendezvous/README.md). */
        const val PORT = 53682

        /** The path of the redirect address. */
        const val PATH = "/callback"

        /** The redirect address MediaSync registers for desktop sign-in. */
        const val REDIRECT_URI = "http://127.0.0.1:$PORT$PATH"

        /** Five minutes to sign in in the browser. */
        const val TIMEOUT_MILLIS = 5 * 60_000L

        private const val OK = 200
        private const val BAD_REQUEST = 400
        private const val METHOD_NOT_ALLOWED = 405
        private const val DONE = "You can close this tab and return to MediaSync."
        private const val NOT_SIGN_IN = "Not a MediaSync sign-in."
        private const val PAGE =
            "<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\"><title>MediaSync</title></head>" +
                "<body><p>%s</p></body></html>"
        private val LOOPBACK: InetAddress = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))
    }
}

/**
 * Waits for the browser's answer on [LoopbackRedirectServer]'s fixed port. Busy port: a clear [IOException], and the
 * token can still be pasted.
 */
class LoopbackSignInListener(private val port: Int = LoopbackRedirectServer.PORT) : SignInListener {
    override fun listen(redirectUri: String, onAnswer: (String?) -> Unit): (() -> Unit)? {
        val server = try {
            LoopbackRedirectServer(port)
        } catch (e: BindException) {
            throw IOException(
                "Port $port is in use by another program, so the answer from Cloudflare can't come back. " +
                    "Close that program, or paste a token instead.",
                e,
            )
        }
        if (server.redirectUri != redirectUri) {
            server.close()
            throw IOException("The sign-in can only listen at ${server.redirectUri}")
        }
        server.answer.thenAccept { onAnswer(it) }
        return server::close
    }
}
