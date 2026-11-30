/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.desktop

import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/** What a command printed and how it ended; [NOT_RUN] when it didn't run, or didn't end in time. */
data class CommandResult(val exitCode: Int, val output: String = "") {
    val succeeded: Boolean get() = exitCode == 0

    companion object {
        const val NOT_RUN = -1
    }
}

/**
 * Runs an operating system command. Everything in this module that touches the system goes through it, so the logic
 * around it is tested with a fake. Arguments are passed as they are, without a shell.
 */
interface CommandRunner {
    /**
     * [stdin], when given, is written to the command's standard input and then closed. It's how a secret reaches a
     * command without being in its arguments, where other users of the computer can see it.
     */
    fun run(vararg args: String, timeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS, stdin: String? = null): CommandResult

    companion object {
        const val DEFAULT_TIMEOUT_MILLIS = 15_000L
    }
}

/** The real thing: a process per command, killed when it runs past its timeout. */
class ProcessCommandRunner : CommandRunner {
    override fun run(vararg args: String, timeoutMillis: Long, stdin: String?): CommandResult {
        val process = try {
            ProcessBuilder(*args).redirectErrorStream(true).start()
        } catch (_: IOException) {
            return CommandResult(CommandResult.NOT_RUN)
        }
        // Closed even without input, so a command waiting for its input ends. A command that ends without reading it
        // is judged by its exit code.
        runCatching { process.outputStream.use { if (stdin != null) it.write(stdin.toByteArray(Charsets.UTF_8)) } }
        val output = CompletableFuture.supplyAsync { process.inputStream.bufferedReader().use { it.readText() } }
        return try {
            if (process.waitFor(timeoutMillis, TimeUnit.MILLISECONDS)) {
                CommandResult(process.exitValue(), output.join())
            } else {
                process.destroyForcibly()
                CommandResult(CommandResult.NOT_RUN)
            }
        } catch (_: InterruptedException) {
            process.destroyForcibly()
            Thread.currentThread().interrupt()
            CommandResult(CommandResult.NOT_RUN)
        }
    }
}
