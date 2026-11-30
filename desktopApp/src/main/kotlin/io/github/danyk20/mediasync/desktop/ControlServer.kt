/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.core.diagnostics.Area
import io.github.danyk20.mediasync.core.diagnostics.Diagnostics
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.StandardProtocolFamily
import java.net.URLDecoder
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull

/** What a command may print while it runs: lines for the output and for the error output. */
interface ControlOutput {
    fun out(text: String)

    fun err(text: String)

    /** Asks the person at the command line [prompt] and waits for the line they type; "" when there is none. */
    suspend fun ask(prompt: String): String = ""
}

/** Runs one command from the command line with its [arguments]; returns the exit code. */
fun interface ControlHandler {
    suspend fun handle(arguments: List<String>, output: ControlOutput): Int
}

/**
 * The running copy's end of the command line. Protocol v1, one request per connection, UTF-8 lines:
 * the client sends `<token> <argument> ...` (each argument URL-encoded, so spaces are `+`); the server answers with
 * `O <text>` (standard output), `E <text>` (error output) lines as they happen, and finally `X <exit code>`.
 * While a command runs, the server may ask `Q <prompt>`; the client answers with `A <text>`.
 *
 * Only a client that can read the token file (the same operating-system user) is served. The socket is bound while
 * this process holds the instance lock, so a stale socket file of a crashed copy is simply replaced. Requests and
 * answers are bounded (see [MAX_REQUEST_BYTES]) and at most [MAX_CONNECTIONS] are served at once; the rest are told
 * they are busy. A client that stops reading for [WRITE_TIMEOUT_MILLIS] loses its connection.
 */
class ControlServer(
    private val socket: Path,
    private val tokenFile: Path,
    private val handler: ControlHandler,
    private val scope: CoroutineScope,
    private val requestTimeoutMillis: Long = REQUEST_TIMEOUT_MILLIS,
) : AutoCloseable {
    private val random = SecureRandom()
    private val slots = Semaphore(MAX_CONNECTIONS)
    private var server: ServerSocketChannel? = null
    private var acceptor: Job? = null

    /**
     * Makes the socket's folder (when it is not the data folder: it must be private to this user, see
     * [ControlFolder]), writes the token, binds the socket and starts accepting. Throws when any of that fails.
     */
    @Suppress("TooGenericExceptionCaught") // Whatever fails, the token must not be left behind for others to read.
    fun start() {
        val folder = socket.parent
        if (folder != tokenFile.parent) {
            check(ControlFolder.prepare(folder, tokenFile.parent)) { "$folder is not a private folder of this user" }
        } else {
            Files.createDirectories(folder)
        }
        val secret = newToken()
        ControlFiles.writeOwnerOnly(tokenFile, secret)
        try {
            Files.deleteIfExists(socket)
            val channel = ServerSocketChannel.open(StandardProtocolFamily.UNIX)
            try {
                channel.bind(UnixDomainSocketAddress.of(socket))
            } catch (failure: Exception) {
                channel.close()
                throw failure
            }
            ControlFiles.restrictToOwner(socket)
            server = channel
            acceptor = scope.launch(Dispatchers.IO) { acceptLoop(channel, secret) }
        } catch (failure: Exception) {
            runCatching { Files.deleteIfExists(tokenFile) }
            throw failure
        }
    }

    /** Stops accepting, removes the socket and the token file. Commands still running end with their client. */
    override fun close() {
        acceptor?.cancel()
        runCatching { server?.close() }
        runCatching { Files.deleteIfExists(socket) }
        runCatching { Files.deleteIfExists(tokenFile) }
    }

    private fun newToken(): String =
        ByteArray(TOKEN_BYTES).also(random::nextBytes).joinToString("") { "%02x".format(it) }

    private fun acceptLoop(channel: ServerSocketChannel, secret: String) {
        while (channel.isOpen) {
            // A closed socket is the normal end of accepting (see close()): nothing is logged for it.
            val connection = try {
                channel.accept()
            } catch (_: IOException) {
                return
            }
            if (slots.tryAcquire()) {
                scope.launch(Dispatchers.IO) {
                    try {
                        serveQuietly(connection, secret)
                    } finally {
                        slots.release()
                    }
                }
            } else {
                scope.launch(Dispatchers.IO) { refuseBusy(connection) }
            }
        }
    }

    /** A client that vanishes mid-request is not an error of the app: the connection is just dropped. */
    private suspend fun serveQuietly(connection: SocketChannel, secret: String) {
        try {
            serve(connection, secret)
        } catch (_: IOException) {
            runCatching { connection.close() }
        }
    }

    private suspend fun serve(connection: SocketChannel, secret: String) {
        connection.use {
            val lines = LineReader(connection)
            val answers = Channel<String>(Channel.UNLIMITED)
            val output = ChannelOutput(connection, answers)
            // Nothing (or nothing in time, or more than the limit) is answered: only the limit gets a message.
            val request = withTimeoutOrNull(requestTimeoutMillis) { runInterruptible(Dispatchers.IO) { lines.next() } }
                ?: Request.Closed
            when (request) {
                Request.Closed -> Unit

                Request.TooLong -> {
                    output.err(TOO_LONG)
                    output.finish(CliExit.FAILED)
                }

                is Request.Line -> answer(request.text, secret, output, lines, answers)
            }
        }
    }

    private suspend fun answer(
        line: String,
        secret: String,
        output: ChannelOutput,
        lines: LineReader,
        answers: Channel<String>,
    ) {
        val words = line.split(' ')
        if (!sameText(words.first(), secret)) {
            output.err(NOT_ALLOWED)
            output.finish(CliExit.NO_ANSWER)
            return
        }
        val arguments = try {
            words.drop(1).map { URLDecoder.decode(it, UTF_8) }
        } catch (_: IllegalArgumentException) {
            output.err(BAD_REQUEST)
            output.finish(CliExit.FAILED)
            return
        }
        runCommand(arguments, output, lines, answers)
    }

    /**
     * Runs the command. If the client goes away first, the command is cancelled. While it runs, the client sends only
     * answers to questions (`A ...`); reading them ends when the client closes the connection.
     */
    // A failing command is reported to its client, not left to end the connection.
    @Suppress("TooGenericExceptionCaught")
    private suspend fun runCommand(
        arguments: List<String>,
        output: ChannelOutput,
        lines: LineReader,
        answers: Channel<String>,
    ) = coroutineScope {
        val work = launch(Dispatchers.IO) {
            val code = try {
                handler.handle(arguments, output)
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                Diagnostics.log(Area.APP, "Command failed: ${failure.javaClass.simpleName}")
                output.err("MediaSync could not do that: ${failure.message ?: failure.javaClass.simpleName}")
                CliExit.FAILED
            }
            output.finish(code)
        }
        val watcher = launch(Dispatchers.IO) {
            while (true) {
                val next = runCatching { runInterruptible(Dispatchers.IO) { lines.next() } }.getOrNull()
                if (next !is Request.Line) break
                if (next.text.startsWith(ANSWER_TAG)) {
                    answers.trySend(decodeAnswer(next.text.drop(ANSWER_TAG.length)))
                }
            }
            answers.close()
            work.cancel()
        }
        work.join()
        watcher.cancel()
    }

    /** An answer's text, or "" when it is not valid URL encoding (it then counts as no answer). */
    private fun decodeAnswer(text: String): String = try {
        URLDecoder.decode(text, UTF_8)
    } catch (_: IllegalArgumentException) {
        ""
    }

    private fun sameText(given: String, secret: String): Boolean =
        MessageDigest.isEqual(given.toByteArray(UTF_8), secret.toByteArray(UTF_8))

    /** Tells a client that the server is at its limit of connections, and closes the connection. */
    private suspend fun refuseBusy(connection: SocketChannel) {
        runCatching {
            connection.use {
                val output = ChannelOutput(connection, Channel(Channel.UNLIMITED))
                output.err(BUSY)
                output.finish(CliExit.FAILED)
            }
        }
    }

    /**
     * Writes each line as it is made, so a client follows a long command. A failed write ends the output. A write that
     * the client does not take within [WRITE_TIMEOUT_MILLIS] closes the connection: the command then ends with it.
     */
    private class ChannelOutput(private val channel: SocketChannel, private val answers: Channel<String>) :
        ControlOutput {
        private var open = true

        override fun out(text: String) = send('O', text)

        override fun err(text: String) = send('E', text)

        override suspend fun ask(prompt: String): String {
            send('Q', prompt)
            return answers.receiveCatching().getOrNull() ?: ""
        }

        fun finish(code: Int) = synchronized(this) { write("$FINISH $code\n") }

        private fun send(tag: Char, text: String) = synchronized(this) {
            text.split('\n').forEach { line -> write("$tag $line\n") }
        }

        private fun write(line: String) {
            if (!open) return
            val guard = WRITE_GUARD.schedule({
                runCatching { channel.close() }
            }, WRITE_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
            try {
                val buffer = ByteBuffer.wrap(line.toByteArray(UTF_8))
                while (buffer.hasRemaining()) channel.write(buffer)
            } catch (_: IOException) {
                open = false
            } finally {
                guard.cancel(false)
            }
        }

        private companion object {
            const val FINISH = 'X'
            const val WRITE_TIMEOUT_MILLIS = 30_000L

            /** Closes a connection whose client stops reading; one daemon thread for all of them. */
            val WRITE_GUARD = Executors.newSingleThreadScheduledExecutor { task ->
                Thread(task, "mediasync-write-guard").apply { isDaemon = true }
            }
        }
    }

    private companion object {
        const val REQUEST_TIMEOUT_MILLIS = 5_000L
        const val TOKEN_BYTES = 32
        const val MAX_REQUEST_BYTES = 64 * 1024
        const val READ_CHUNK = 8 * 1024
        const val MAX_CONNECTIONS = 8
        const val NEWLINE = '\n'.code.toByte()
        const val NOT_ALLOWED = "Not allowed: this command line is not MediaSync's"
        const val BUSY = "Busy: MediaSync is answering other commands; try again"
        const val TOO_LONG = "Request too long"
        const val BAD_REQUEST = "Bad request"
        const val ANSWER_TAG = "A "
    }
}

/**
 * Reads the lines of one connection, each at most [MAX_REQUEST_BYTES] bytes without its line break. Bytes read past a
 * line's end are kept for the next line. Blocking: call it from an I/O thread.
 */
private class LineReader(private val channel: SocketChannel) {
    private var pending = ByteArray(0)

    fun next(): Request {
        val line = ByteArrayOutputStream()
        while (true) {
            for (index in pending.indices) {
                val byte = pending[index]
                if (byte == NEWLINE) {
                    pending = pending.copyOfRange(index + 1, pending.size)
                    return Request.Line(String(line.toByteArray(), UTF_8).trimEnd('\r'))
                }
                line.write(byte.toInt())
                if (line.size() > MAX_REQUEST_BYTES) {
                    pending = ByteArray(0)
                    return Request.TooLong
                }
            }
            val chunk = ByteBuffer.allocate(READ_CHUNK)
            if (channel.read(chunk) < 0) return Request.Closed
            pending = chunk.array().copyOf(chunk.position())
        }
    }

    private companion object {
        const val MAX_REQUEST_BYTES = 64 * 1024
        const val READ_CHUNK = 8 * 1024
        const val NEWLINE = '\n'.code.toByte()
    }
}

/** One line as the server reads it: a line, a line over the limit, or nothing (closed, or too slow). */
private sealed interface Request {
    data class Line(val text: String) : Request

    data object TooLong : Request

    data object Closed : Request
}

/** Files of the command line: the token and the socket, owner-only wherever the system keeps permissions. */
internal object ControlFiles {
    private val OWNER_FILE = setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE)

    private fun posix(): Boolean = "posix" in java.nio.file.FileSystems.getDefault().supportedFileAttributeViews()

    /** Creates [file] with [text], readable and writable by the owner only (where the system has permissions). */
    fun writeOwnerOnly(file: Path, text: String) {
        Files.deleteIfExists(file)
        if (posix()) {
            Files.createFile(file, PosixFilePermissions.asFileAttribute(OWNER_FILE))
        } else {
            Files.createFile(file)
        }
        Files.writeString(file, text)
    }

    /** Owner-only for the socket file; a failure leaves it as the system made it, and the token still protects it. */
    fun restrictToOwner(file: Path) {
        if (posix()) runCatching { Files.setPosixFilePermissions(file, OWNER_FILE) }
    }
}
