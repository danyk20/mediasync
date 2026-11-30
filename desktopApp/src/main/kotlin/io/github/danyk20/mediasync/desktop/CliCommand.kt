/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.sync.engine.PairingLink

/** A command from the command line (`mediasync ...`), or the link a browser passes when a link is clicked. */
sealed interface CliCommand {
    /** Whether the command starts MediaSync when none is running; the others need the running copy. */
    val startsApp: Boolean

    /** Shows the window; [hidden] (`--background`, the login item's argument) keeps it in the tray. */
    data class Show(val hidden: Boolean = false) : CliCommand {
        override val startsApp: Boolean get() = true
    }

    /** What the running copy is doing; [json] prints one line of JSON. */
    data class Status(val json: Boolean = false) : CliCommand {
        override val startsApp: Boolean get() = false
    }

    /** A sending computer starts a sync now. */
    data object SyncNow : CliCommand {
        override val startsApp: Boolean get() = false
    }

    /** Opens the pairing confirmation of a sending computer for [link] (a `mediasync://pair` link). */
    data class Pair(val link: String) : CliCommand {
        override val startsApp: Boolean get() = true
    }

    data object Quit : CliCommand {
        override val startsApp: Boolean get() = false
    }

    data object Help : CliCommand {
        override val startsApp: Boolean get() = false
    }

    data object Version : CliCommand {
        override val startsApp: Boolean get() = false
    }

    /** Not a command: [message] goes to the error output and the exit code is 1. */
    data class Invalid(val message: String) : CliCommand {
        override val startsApp: Boolean get() = false
    }
}

/** The command line's grammar. The running copy parses the same arguments again, so there is one grammar. */
object CliParser {
    fun parse(arguments: List<String>): CliCommand {
        // macOS may add a process serial number argument when it starts an app: it is not a command.
        val words = arguments.filterNot { it.startsWith(MAC_SERIAL_PREFIX) }
        val first = words.firstOrNull() ?: return CliCommand.Show()
        val rest = words.drop(1)
        return if (first.startsWith(LINK_SCHEME)) bareLink(first, rest) else word(first, rest)
    }

    /** What a browser passes when a pairing link is clicked: the link, as the only argument. */
    private fun bareLink(link: String, rest: List<String>): CliCommand =
        if (rest.isEmpty()) pair(link) else unknownOption(rest.first())

    private fun word(first: String, rest: List<String>): CliCommand = when (first) {
        "show" -> only(rest) { CliCommand.Show() }
        "--background" -> only(rest) { CliCommand.Show(hidden = true) }
        "status" -> status(rest)
        "sync-now" -> only(rest) { CliCommand.SyncNow }
        "quit" -> only(rest) { CliCommand.Quit }
        "pair" -> pairWords(rest)
        "--help", "-h", "help" -> only(rest) { CliCommand.Help }
        "--version", "-V" -> only(rest) { CliCommand.Version }
        else -> CliCommand.Invalid("Unknown command: $first. Try mediasync --help")
    }

    private fun status(rest: List<String>): CliCommand =
        rest.firstOrNull { it != JSON_FLAG }?.let { unknownOption(it) } ?: CliCommand.Status(json = JSON_FLAG in rest)

    private fun pairWords(rest: List<String>): CliCommand = when (rest.size) {
        0 -> CliCommand.Invalid("pair needs a link: mediasync pair mediasync://pair?...")
        1 -> pair(rest.single())
        else -> unknownOption(rest[1])
    }

    private fun pair(link: String): CliCommand =
        if (PairingLink.parse(link) != null) CliCommand.Pair(link) else CliCommand.Invalid(NOT_A_LINK)

    private fun only(rest: List<String>, command: () -> CliCommand): CliCommand =
        rest.firstOrNull()?.let { unknownOption(it) } ?: command()

    private fun unknownOption(option: String): CliCommand = CliCommand.Invalid("Unknown option: $option")

    /** The message for a text that is not a pairing link. */
    const val NOT_A_LINK = "Not a MediaSync pairing link"

    /** The scheme of the pairing links, `mediasync://pair?...`. */
    const val LINK_SCHEME = "mediasync://"
    private const val MAC_SERIAL_PREFIX = "-psn_"
    private const val JSON_FLAG = "--json"
}

/** The exit codes of the command line (see [HELP_TEXT]). */
object CliExit {
    const val OK = 0
    const val FAILED = 1
    const val NOT_RUNNING = 2
    const val NO_ANSWER = 3
}

/** What `mediasync --help` prints. */
const val HELP_TEXT = """MediaSync receives photos and videos from your phones, and sends them from a computer.

Usage:
  mediasync                    Show the MediaSync window (starts MediaSync if it is not running)
  mediasync --background       Start MediaSync hidden in the tray, if it is not running
  mediasync status [--json]    What MediaSync is doing now
  mediasync sync-now           Sending computer: start a sync now
  mediasync pair <link>        Sending computer: confirm pairing with the link from a receiving computer
  mediasync quit               Quit MediaSync
  mediasync --help             This help
  mediasync --version          The version

A mediasync:// link opens the same confirmation as "pair <link>", and asks before pairing.

Exit codes: 0 done; 1 the command failed or its arguments are wrong; 2 MediaSync is not running;
3 MediaSync did not answer."""
