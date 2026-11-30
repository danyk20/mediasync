/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import java.nio.file.Path

/** What a start of `mediasync` does, decided before any graph or window exists. */
sealed interface Launch {
    /** A running copy answered: its answer was printed, and the command line exits with [exitCode]. */
    data class Forwarded(val exitCode: Int) : Launch

    /** Nothing answers and nothing starts here: [message] goes to the error output, and the exit is [exitCode]. */
    data class Failed(val exitCode: Int, val message: String) : Launch

    /** This process is the running copy: it holds [lock] and starts the app, showing [initialLink] if set. */
    data class StartHere(val lock: InstanceLock, val initialLink: String?) : Launch
}

/**
 * Decides between forwarding a command to the running copy, starting this process as the running copy, or failing.
 * [pause] is injected so tests need no real time; [out] and [err] get the answers of a forwarded command.
 */
class LaunchDecision(
    private val client: ControlClient,
    private val lockFile: Path,
    private val out: (String) -> Unit,
    private val err: (String) -> Unit,
    private val pause: (Long) -> Unit = Thread::sleep,
    /** Answers the running copy's questions (`pair --show` asks before it allows a phone): one line, or null. */
    private val input: () -> String? = { null },
) {
    fun decide(arguments: List<String>, command: CliCommand): Launch = forwardIfRunning(arguments)
        ?: if (command.startsApp) startHere(arguments, command) else notRunning(arguments, command)

    /** A command that needs no app: a copy that is just starting may not answer yet, so look a few more times. */
    private fun notRunning(arguments: List<String>, command: CliCommand): Launch =
        forwardAfterPauses(arguments, STARTING_CHECKS)
            ?: Launch.Failed(if (command == CliCommand.Quit) CliExit.OK else CliExit.NOT_RUNNING, NOT_RUNNING)

    /**
     * A command that starts the app when none runs. If another copy holds the lock but has not bound its socket yet, it
     * is starting: wait for it to answer.
     */
    private fun startHere(arguments: List<String>, command: CliCommand): Launch =
        InstanceLock.tryAcquire(lockFile)?.let { lock -> Launch.StartHere(lock, (command as? CliCommand.Pair)?.link) }
            ?: forwardAfterPauses(arguments, START_WAIT_CHECKS)
            ?: Launch.Failed(CliExit.NO_ANSWER, STARTING_NO_ANSWER)

    private fun forwardAfterPauses(arguments: List<String>, checks: Int): Launch.Forwarded? {
        repeat(checks) {
            pause(CHECK_MILLIS)
            forwardIfRunning(arguments)?.let { return it }
        }
        return null
    }

    private fun forwardIfRunning(arguments: List<String>): Launch.Forwarded? {
        val session = client.connect() ?: return null
        return try {
            Launch.Forwarded(session.run(arguments, out, err, input))
        } finally {
            session.close()
        }
    }

    companion object {
        /** The message when nothing answers and nothing can start. */
        const val NOT_RUNNING = "MediaSync isn't running"
        const val STARTING_NO_ANSWER = "MediaSync is running but doesn't answer commands; see the diagnostic log"
        private const val CHECK_MILLIS = 200L
        private const val STARTING_CHECKS = 3
        private const val START_WAIT_CHECKS = 25
    }
}
