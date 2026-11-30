/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.core.model.DeviceRole
import io.github.danyk20.mediasync.feature.pairing.qrAsText
import io.github.danyk20.mediasync.sync.android.PairingResult
import io.github.danyk20.mediasync.sync.android.PairingWindow
import io.github.danyk20.mediasync.sync.android.PendingApproval
import io.github.danyk20.mediasync.sync.engine.PairingLink
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * `mediasync pair --show` (a receiving computer shows its code and approves a phone) and `mediasync pair <link> --yes`
 * (a sending computer pairs from the command line). Both run in the app's handler, with the app's graph.
 */
class PairingCommands(private val graph: DesktopGraph) {
    /**
     * Shows the pairing code, waits for a phone to present it, and asks before allowing it ([approveWithoutAsking]
     * allows it at once: only when the user typed `--yes`). The code is withdrawn and the listening released on every
     * way out, including the client going away.
     */
    @Suppress("ReturnCount") // Each way out of the wait is a return; the finally block is the one cleanup.
    suspend fun showCode(output: ControlOutput, approveWithoutAsking: Boolean): Int {
        if (graph.settings.role.first() != DeviceRole.CONSUMER) {
            output.err(ONLY_RECEIVER_SHOWS)
            return CliExit.FAILED
        }
        graph.receiver.hold(HOLDER)
        var waiting: PendingApproval? = null
        try {
            val link = graph.receiver.openPairing()
            if (link == null) {
                output.err(NO_WIFI)
                return CliExit.FAILED
            }
            printCode(output, link)
            val request = withTimeoutOrNull(PairingWindow.DEFAULT_VALIDITY_MILLIS) {
                graph.receiver.pendingApproval.filterNotNull().first()
            }
            if (request == null) {
                output.err(NOBODY_IN_TIME)
                return CliExit.FAILED
            }
            waiting = request
            output.out("A sending device asks to pair: ${request.producerName}")
            val allowed = approveWithoutAsking ||
                isYes(output.ask("Allow \"${request.producerName}\" to send photos to this computer? [y/N] "))
            if (!allowed) {
                request.decline()
                output.err(DECLINED)
                return CliExit.FAILED
            }
            request.accept()
            waiting = null
            val paired = withTimeoutOrNull(PAIRED_WAIT_MILLIS) { graph.receiver.state.first { it.lastPaired != null } }
            if (paired == null) {
                output.err(NOT_FINISHED)
                return CliExit.FAILED
            }
            output.out("Paired with ${request.producerName}")
            return CliExit.OK
        } finally {
            waiting?.decline()
            graph.receiver.closePairing()
            graph.receiver.release(HOLDER)
        }
    }

    /** `pair <link> --yes`: pairs this sending computer with the receiving one the link is from. */
    suspend fun pairWithLink(link: String, output: ControlOutput): Int {
        val parsed = PairingLink.parse(link)
        if (parsed == null) {
            output.err(CliParser.NOT_A_LINK)
            return CliExit.FAILED
        }
        return when (val result = graph.producerSync.pair(parsed)) {
            is PairingResult.Paired -> {
                output.out("Paired with ${result.consumerName}")
                CliExit.OK
            }

            is PairingResult.Refused -> {
                output.err("The receiving computer refused the pairing: ${result.decision}")
                CliExit.FAILED
            }

            is PairingResult.Failed -> {
                output.err("The pairing failed: ${result.reason}")
                CliExit.FAILED
            }
        }
    }

    private fun printCode(output: ControlOutput, link: PairingLink) {
        output.out("Scan this code with the MediaSync app on the sending device, or paste the link:")
        qrAsText(link.toString()).lines().filter { it.isNotEmpty() }.forEach(output::out)
        output.out(link.toString())
        val minutes = TimeUnit.MILLISECONDS.toMinutes(PairingWindow.DEFAULT_VALIDITY_MILLIS)
        output.out("Valid for $minutes minutes. Waiting for the sending device (press Ctrl-C to cancel)...")
    }

    private fun isYes(answer: String) = answer.trim().lowercase().let { it == "y" || it == "yes" }

    private companion object {
        const val HOLDER = "cli-pairing"
        const val PAIRED_WAIT_MILLIS = 15_000L
        const val ONLY_RECEIVER_SHOWS = "Only a receiving computer shows a pairing code. Use: mediasync pair <link>"
        const val NO_WIFI = "No Wi-Fi address found: connect this computer to the network"
        const val NOBODY_IN_TIME = "Nobody paired in time"
        const val DECLINED = "Declined"
        const val NOT_FINISHED = "The pairing did not finish"
    }
}
