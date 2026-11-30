/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.core.diagnostics.Area
import io.github.danyk20.mediasync.core.diagnostics.Diagnostics
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.StandardProtocolFamily
import java.net.URLDecoder
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.Channels
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull

/** What a command may print while it runs: lines for the output and for the error output. */
interface ControlOutput {
    fun out(text: String)

    fun err(text: String)
}

/** Runs one command from the command line with its [arguments]; returns the exit code. */
fun interface ControlHandler {
    suspend fun handle(arguments: List<String>, output: ControlOutput): Int
}

/**
 * The running copy's end of the command line. Protocol v1, one request per connection, UTF-8 lines:
 * the client sends `<token> <argument> ...` (each argument URL-encoded, so spaces are `+`); the server answers with
 * `O <text>` (standard output), `E <text>` (error output) lines as they happen, and finally `X <exit code>`.
 *
 * Only a client that can read the token file (the same operating-system user) is served. The socket is bound while
 * this process holds the [InstanceLock], so a stale socket file of a crashed copy is simply replaced.
 */
class ControlServer(
    private val socket: Path,
    private val tokenFile: Path,
    private val handler: ControlHandler,
    private val scope: CoroutineScope,
    private val requestTimeoutMillis: Long = REQUEST_TIMEOUT_MILLIS,
) : AutoCloseable {
    private val random = SecureRandom()
    private var server: ServerSocketChannel? = null
    private var acceptor: Job? = null

    /** Writes the token, binds the socket and starts accepting. Throws when the socket cannot be bound. */
    @Suppress("TooGenericExceptionCaught") // Whatever fails, the token must not be left behind for others to read.
    fun start() {
        val secret = newToken()
        ControlFiles.writeOwnerOnly(tokenFile, secret)
        try {
            ControlFiles.ensureSocketFolder(socket.parent)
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

    private fun newToken(): String = ByteArray(TOKEN_BYTES).also(random::nextBytes).joinToString("") {
        "%02x".format(it)
    }

    private fun acceptLoop(channel: ServerSocketChannel, secret: String) {
        while (channel.isOpen) {
            val connection = try {
                channel.accept()
            } catch (_: IOException) {
                return
            }
            scope.launch(Dispatchers.IO) {
                // A client that vanishes mid-request is not an error of the app: the connection is just dropped.
                try {
                    serve(connection, secret)
                } catch (_: IOException) {
                    connection.close()
                }
            }
        }
    }

    private suspend fun serve(channel: SocketChannel, secret: String) {
        channel.use { connection ->
            val reader = BufferedReader(InputStreamReader(Channels.newInputStream(connection), UTF_8))
            // Nothing (or nothing in time) is no request: the connection is simply closed.
            val line = withTimeoutOrNull(requestTimeoutMillis) {
                runInterruptible(Dispatchers.IO) { reader.readLine() }
            } ?: return
            val output = ChannelOutput(connection)
            val words = line.split(' ')
            if (!sameText(words.first(), secret)) {
                output.err(NOT_ALLOWED)
                output.finish(CliExit.NO_ANSWER)
                return
            }
            runCommand(words.drop(1).map { URLDecoder.decode(it, UTF_8) }, output, reader)
        }
    }

    /** Runs the command. If the client goes away first, the command is cancelled. */
    // A failing command is reported to its client, not left to end the connection.
    @Suppress("TooGenericExceptionCaught")
    private suspend fun runCommand(arguments: List<String>, output: ChannelOutput, reader: BufferedReader) =
        coroutineScope {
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
                // The client sends nothing after its request: the read ends when the client closes.
                runCatching { runInterruptible { reader.read() } }
                work.cancel()
            }
            work.join()
            watcher.cancel()
        }

    private fun sameText(given: String, secret: String): Boolean =
        MessageDigest.isEqual(given.toByteArray(UTF_8), secret.toByteArray(UTF_8))

    /** Writes each line as it is made, so a client follows a long command. A failed write ends the output. */
    private class ChannelOutput(private val channel: SocketChannel) : ControlOutput {
        private var open = true

        override fun out(text: String) = send('O', text)

        override fun err(text: String) = send('E', text)

        fun finish(code: Int) = synchronized(this) { write("$FINISH $code\n") }

        private fun send(tag: Char, text: String) = synchronized(this) {
            text.split('\n').forEach { line -> write("$tag $line\n") }
        }

        private fun write(line: String) {
            if (!open) return
            try {
                val buffer = ByteBuffer.wrap(line.toByteArray(UTF_8))
                while (buffer.hasRemaining()) channel.write(buffer)
            } catch (_: IOException) {
                open = false
            }
        }

        private companion object {
            const val FINISH = 'X'
        }
    }

    private companion object {
        const val REQUEST_TIMEOUT_MILLIS = 5_000L
        const val TOKEN_BYTES = 32
        const val NOT_ALLOWED = "Not allowed: this command line is not MediaSync's"
    }
}

/** Files of the command line: the token and the socket, owner-only wherever the system keeps permissions. */
internal object ControlFiles {
    private val OWNER_FILE = setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE)
    private val OWNER_FOLDER = OWNER_FILE + PosixFilePermission.OWNER_EXECUTE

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

    /** Makes [folder] if it is missing; a folder made here is owner-only. An existing folder keeps its permissions. */
    fun ensureSocketFolder(folder: Path) {
        if (Files.isDirectory(folder)) return
        Files.createDirectories(folder)
        if (posix()) Files.setPosixFilePermissions(folder, OWNER_FOLDER)
    }

    /** Owner-only for the socket file; a failure leaves it as the system made it, and the token still protects it. */
    fun restrictToOwner(file: Path) {
        if (posix()) runCatching { Files.setPosixFilePermissions(file, OWNER_FILE) }
    }
}
