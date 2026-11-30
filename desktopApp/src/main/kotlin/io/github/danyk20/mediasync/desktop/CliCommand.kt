/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.sync.engine.PairingLink

/** A command from the command line (`mediasync ...`), or the link a browser passes when a link is clicked. */
sealed interface CliCommand {
    /** Whether the command starts MediaSync when none is running; the others need the running copy (or none). */
    val startsApp: Boolean

    /** Shows the window; [hidden] (`--background`, the login item's argument) keeps it in the tray. */
    data class Show(val hidden: Boolean = false) : CliCommand {
        override val startsApp: Boolean get() = true
    }

    /** Starts MediaSync without a window, for a server: no AWT, no tray, the log on the standard output. */
    data object Headless : CliCommand {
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

    /**
     * Pairs a sending computer with the receiving one that shows [link]. Without [yes] the window asks first; with it
     * (typed by the user) the pairing runs here, and the receiving computer still asks its own user.
     */
    data class Pair(val link: String, val yes: Boolean = false) : CliCommand {
        override val startsApp: Boolean get() = true
    }

    /** A receiving computer shows its pairing code and waits for a phone; [yes] approves the phone without asking. */
    data class PairShow(val yes: Boolean = false) : CliCommand {
        override val startsApp: Boolean get() = false
    }

    /** Settings from the command line; see [ConfigRequest]. */
    data class Config(val request: ConfigRequest) : CliCommand {
        override val startsApp: Boolean get() = false
    }

    /** The last [count] lines of the log; [follow] keeps printing new lines until interrupted. */
    data class Log(val follow: Boolean = false, val count: Int = DEFAULT_LOG_LINES) : CliCommand {
        override val startsApp: Boolean get() = false
    }

    /** A sending computer's test file: add one of [size], remove the waiting one, or show the result. */
    data class TestFile(val request: TestFileRequest) : CliCommand {
        override val startsApp: Boolean get() = false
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

    companion object {
        const val DEFAULT_LOG_LINES = 50
    }
}

/** What `mediasync test-file` asks for. */
sealed interface TestFileRequest {
    /** A test file of [size] as typed (`10`, `5m`, see [ByteSizeParser]). */
    data class Add(val size: String) : TestFileRequest

    data object Remove : TestFileRequest

    data object Result : TestFileRequest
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
        if (rest.isEmpty()) pair(link, yes = false) else unknownOption(rest.first())

    private fun word(first: String, rest: List<String>): CliCommand = when (first) {
        "show" -> only(rest) { CliCommand.Show() }
        "--background" -> only(rest) { CliCommand.Show(hidden = true) }
        "--headless" -> only(rest) { CliCommand.Headless }
        "status" -> status(rest)
        "sync-now" -> only(rest) { CliCommand.SyncNow }
        "quit" -> only(rest) { CliCommand.Quit }
        "pair" -> pairWords(rest)
        "config" -> CliCommand.Config(ConfigParser.parse(rest))
        "log" -> log(rest)
        "test-file" -> testFile(rest)
        "--help", "-h", "help" -> only(rest) { CliCommand.Help }
        "--version", "-V" -> only(rest) { CliCommand.Version }
        else -> CliCommand.Invalid("Unknown command: $first. Try mediasync --help")
    }

    private fun status(rest: List<String>): CliCommand =
        rest.firstOrNull { it != JSON_FLAG }?.let { unknownOption(it) } ?: CliCommand.Status(json = JSON_FLAG in rest)

    private fun pairWords(rest: List<String>): CliCommand {
        val yes = YES_FLAG in rest
        val words = rest.filterNot { it == YES_FLAG }
        return when {
            words == listOf(SHOW_FLAG) -> CliCommand.PairShow(yes = yes)
            words.isEmpty() -> CliCommand.Invalid("pair needs a link: mediasync pair mediasync://pair?...")
            words.size == 1 -> pair(words.single(), yes)
            else -> unknownOption(words[1])
        }
    }

    private fun pair(link: String, yes: Boolean): CliCommand =
        if (PairingLink.parse(link) != null) CliCommand.Pair(link, yes) else CliCommand.Invalid(NOT_A_LINK)

    private fun log(rest: List<String>): CliCommand {
        var follow = false
        var count = CliCommand.DEFAULT_LOG_LINES
        var index = 0
        while (index < rest.size) {
            when (val word = rest[index]) {
                FOLLOW_FLAG -> follow = true

                COUNT_FLAG -> {
                    val value = rest.getOrNull(index + 1)?.toIntOrNull()?.takeIf { it > 0 }
                        ?: return CliCommand.Invalid("-n needs a number of lines, 1 or more")
                    count = value
                    index++
                }

                else -> return unknownOption(word)
            }
            index++
        }
        return CliCommand.Log(follow = follow, count = count)
    }

    private fun testFile(rest: List<String>): CliCommand = when (rest.singleOrNull()) {
        "--remove" -> CliCommand.TestFile(TestFileRequest.Remove)

        "--result" -> CliCommand.TestFile(TestFileRequest.Result)

        null -> CliCommand.Invalid("test-file needs a size (10, 5m, 1g), --remove or --result")

        else -> if (rest.single().startsWith(
                "-",
            )
        ) {
            unknownOption(rest.single())
        } else {
            CliCommand.TestFile(TestFileRequest.Add(rest.single()))
        }
    }

    private fun only(rest: List<String>, command: () -> CliCommand): CliCommand =
        rest.firstOrNull()?.let { unknownOption(it) } ?: command()

    private fun unknownOption(option: String): CliCommand = CliCommand.Invalid("Unknown option: $option")

    /** The message for a text that is not a pairing link. */
    const val NOT_A_LINK = "Not a MediaSync pairing link"

    /** The scheme of the pairing links, `mediasync://pair?...`. */
    const val LINK_SCHEME = "mediasync://"
    private const val MAC_SERIAL_PREFIX = "-psn_"
    private const val JSON_FLAG = "--json"
    private const val YES_FLAG = "--yes"
    private const val SHOW_FLAG = "--show"
    private const val FOLLOW_FLAG = "--follow"
    private const val COUNT_FLAG = "-n"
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
  mediasync                         Show the MediaSync window (starts MediaSync if it is not running)
  mediasync --background            Start MediaSync hidden in the tray, if it is not running
  mediasync --headless              Start MediaSync without a window (servers): see the docs
  mediasync status [--json]         What MediaSync is doing now
  mediasync config show             This computer's settings, as settings set accepts them
  mediasync config set <key> <value>
                                    role sender|receiver; backup-folder <path>|none; schedule <schedule>;
                                    start-at-login on|off; photo-details keep-all|remove-location|remove-all;
                                    sending-order <order>
  mediasync config source-folders list|add <path>|remove <path>
  mediasync pair --show [--yes]     Receiving computer: show the pairing code, wait for a sending device
  mediasync pair <link> [--yes]     Sending computer: pair with the link of a receiving computer
  mediasync sync-now                Sending computer: start a sync now
  mediasync log [-n N] [--follow]   The last lines of the log (default 50); --follow keeps printing
  mediasync test-file <size>|--remove|--result
                                    Sending computer: a test file of that size (10 means 10 MB; 5m, 1g, 100k);
                                    remove the waiting one; or show the last result
  mediasync quit                    Quit MediaSync
  mediasync --help                  This help
  mediasync --version               The version

A mediasync:// link opens the same confirmation as "pair <link>", and asks before pairing.
Without --yes, "pair --show" asks in the terminal before it allows a sending device.

Exit codes: 0 done; 1 the command failed or its arguments are wrong; 2 MediaSync is not running;
3 MediaSync did not answer."""
