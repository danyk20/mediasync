/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.core.model.DeviceRole
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.first

/**
 * Does what a command line request asks of the running app. Answers are written to [ControlOutput] and the exit code
 * is returned; the window, the sync and the pairing confirmation are the app's own (see [AppCommands]).
 */
class DesktopCommandHandler(private val graph: DesktopGraph, private val commands: AppCommands) : ControlHandler {
    override suspend fun handle(arguments: List<String>, output: ControlOutput): Int =
        when (val command = CliParser.parse(arguments)) {
            is CliCommand.Show -> {
                // The window opens; a login item's `--background` finds the app running and changes nothing.
                if (!command.hidden) commands.showWindow()
                CliExit.OK
            }

            is CliCommand.Status -> {
                val facts = graph.statusFacts()
                if (command.json) output.out(facts.json()) else facts.lines().forEach(output::out)
                CliExit.OK
            }

            CliCommand.SyncNow -> syncNow(output)

            is CliCommand.Pair -> pair(command.link, output)

            CliCommand.Quit -> quit(output)

            CliCommand.Help -> {
                HELP_TEXT.lines().forEach(output::out)
                CliExit.OK
            }

            CliCommand.Version -> {
                output.out("MediaSync ${AppVersion.current}")
                CliExit.OK
            }

            is CliCommand.Invalid -> {
                output.err(command.message)
                CliExit.FAILED
            }
        }

    private suspend fun syncNow(output: ControlOutput): Int {
        if (graph.settings.role.first() != DeviceRole.PRODUCER) {
            output.err(ONLY_SENDER_SYNCS)
            return CliExit.FAILED
        }
        if (senderActivity(graph.producerSync.state.value) == TrayActivity.SENDING) {
            output.out("A sync is already running")
            return CliExit.OK
        }
        graph.producerSync.syncNow(turbo = false)
        output.out("Sync started")
        return CliExit.OK
    }

    /** Only a sending computer pairs from a link, and the window asks the user before it does. */
    private suspend fun pair(link: String, output: ControlOutput): Int = when (graph.settings.role.first()) {
        null -> {
            output.err(CHOOSE_ROLE_FIRST)
            CliExit.FAILED
        }

        DeviceRole.CONSUMER -> {
            output.err(RECEIVER_NO_LINKS)
            CliExit.FAILED
        }

        DeviceRole.PRODUCER -> if (commands.openLink(link)) {
            output.out(CONFIRM_IN_WINDOW)
            CliExit.OK
        } else {
            output.err(CliParser.NOT_A_LINK)
            CliExit.FAILED
        }
    }

    /** Answers first, then quits: the reply must reach the command line before the connection closes. */
    private fun quit(output: ControlOutput): Int {
        output.out("Quitting MediaSync")
        thread(name = "mediasync-quit-request", isDaemon = true) {
            Thread.sleep(QUIT_AFTER_REPLY_MILLIS)
            commands.quit()
        }
        return CliExit.OK
    }

    private companion object {
        const val QUIT_AFTER_REPLY_MILLIS = 300L
        const val ONLY_SENDER_SYNCS = "Only a sending computer can sync now"
        const val CHOOSE_ROLE_FIRST = "Choose what this computer does first (open MediaSync)."
        const val RECEIVER_NO_LINKS =
            "This computer receives photos. Pairing links are for sending computers. Use \"Pair device\" in the window."
        const val CONFIRM_IN_WINDOW = "Opened the pairing screen. Confirm the pairing in the MediaSync window."
    }
}
