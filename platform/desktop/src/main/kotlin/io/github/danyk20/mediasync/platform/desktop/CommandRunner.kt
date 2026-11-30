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
    fun run(vararg args: String, timeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS): CommandResult

    companion object {
        const val DEFAULT_TIMEOUT_MILLIS = 15_000L
    }
}

/** The real thing: a process per command, killed when it runs past its timeout. */
class ProcessCommandRunner : CommandRunner {
    override fun run(vararg args: String, timeoutMillis: Long): CommandResult {
        val process = try {
            ProcessBuilder(*args).redirectErrorStream(true).start()
        } catch (_: IOException) {
            return CommandResult(CommandResult.NOT_RUN)
        }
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
