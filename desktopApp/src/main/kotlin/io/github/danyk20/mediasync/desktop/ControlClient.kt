/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.StandardProtocolFamily
import java.net.URLEncoder
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.Channels
import java.nio.channels.SocketChannel
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.nio.file.Path

/** The command line's end: finds the running copy through its socket and token. Never builds the graph. */
class ControlClient(private val socket: Path, private val tokenFile: Path) {
    /** A session with the running copy, or `null` when nobody answers (no socket, a stale one, no readable token). */
    fun connect(): ControlSession? = if (trustedFolder()) connectTrusted() else null

    /** The token is only sent to a socket in a folder that is this user's (see [ControlFolder]). */
    private fun trustedFolder(): Boolean {
        val folder = socket.parent
        return folder == tokenFile.parent || ControlFolder.isPrivate(folder, tokenFile.parent)
    }

    private fun connectTrusted(): ControlSession? {
        val token = readToken() ?: return null
        val channel = openOrNull() ?: return null
        return ControlSession(channel, token)
    }

    private fun readToken(): String? = try {
        Files.readString(tokenFile).trim().takeIf { it.isNotEmpty() }
    } catch (_: IOException) {
        null
    }

    /** The socket connected, or `null`: nothing listens there, or the path is too long for a socket. */
    private fun openOrNull(): SocketChannel? = try {
        open(socket)
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun open(path: Path): SocketChannel {
        val channel = SocketChannel.open(StandardProtocolFamily.UNIX)
        try {
            channel.connect(UnixDomainSocketAddress.of(path))
        } catch (failure: IOException) {
            channel.close()
            throw failure
        } catch (failure: IllegalArgumentException) {
            channel.close()
            throw failure
        }
        return channel
    }
}

/** One request to the running copy. Close it when done. */
class ControlSession internal constructor(private val channel: SocketChannel, private val token: String) :
    AutoCloseable {
    /**
     * Sends [arguments] and hands each answer line to [out] or [err] as it arrives. Returns the exit code the copy
     * answered with, or [CliExit.NO_ANSWER] when the answer ends early or does not come.
     */
    fun run(
        arguments: List<String>,
        out: (String) -> Unit,
        err: (String) -> Unit,
        input: () -> String? = { null },
    ): Int {
        val request = (listOf(token) + arguments.map { URLEncoder.encode(it, UTF_8) }).joinToString(" ") + "\n"
        return try {
            write(request.toByteArray(UTF_8))
            readAnswer(out, err, input)
        } catch (_: IOException) {
            err(NO_ANSWER_TEXT)
            CliExit.NO_ANSWER
        }
    }

    private fun readAnswer(out: (String) -> Unit, err: (String) -> Unit, input: () -> String?): Int {
        val reader = BufferedReader(InputStreamReader(Channels.newInputStream(channel), UTF_8))
        while (true) {
            val line = reader.readLine() ?: break
            val text = line.drop(TAG_WIDTH)
            when (line.firstOrNull()) {
                OUT -> out(text)

                ERR -> err(text)

                // A question: the prompt is printed, and the line typed (none: an empty answer) goes back.
                QUESTION -> {
                    out(text)
                    write((ANSWER_TAG + URLEncoder.encode(input().orEmpty(), UTF_8) + "\n").toByteArray(UTF_8))
                }

                FINISH -> return text.trim().toIntOrNull() ?: CliExit.NO_ANSWER
            }
        }
        err(NO_ANSWER_TEXT)
        return CliExit.NO_ANSWER
    }

    private fun write(bytes: ByteArray) {
        val buffer = ByteBuffer.wrap(bytes)
        while (buffer.hasRemaining()) channel.write(buffer)
    }

    override fun close() {
        runCatching { channel.close() }
    }

    private companion object {
        const val OUT = 'O'
        const val ERR = 'E'
        const val QUESTION = 'Q'
        const val FINISH = 'X'
        const val TAG_WIDTH = 2
        const val ANSWER_TAG = "A "
    }
}

/** What is printed when the running copy does not answer to the end. */
internal const val NO_ANSWER_TEXT = "MediaSync stopped answering"
