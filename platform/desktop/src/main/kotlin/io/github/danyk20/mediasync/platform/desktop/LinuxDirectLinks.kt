/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.desktop

import io.github.danyk20.mediasync.sync.android.TurboAvailability
import io.github.danyk20.mediasync.sync.engine.DirectLink

/**
 * Turbo's sending side on Linux, with NetworkManager's `nmcli`, which most desktop distributions have. Joining connects
 * the Wi-Fi device to the phone's network with its passphrase, and leaving deletes the connection NetworkManager made
 * for it. A system without NetworkManager (or without a Wi-Fi device) has no Turbo.
 */
class LinuxDirectLinks(
    private val runner: CommandRunner = ProcessCommandRunner(),
    interfaces: () -> List<LocalInterface> = LocalInterface::system,
    reachable: (host: String, port: Int) -> Boolean = ::tcpReachable,
    pollMillis: Long = POLL_MILLIS,
    log: (String) -> Unit = {},
) : WifiGroupLinks(interfaces, reachable, pollMillis, log) {

    /** The Wi-Fi device [prepare] found for the join in progress. */
    private var device: String? = null

    override fun availability(): TurboAvailability =
        if (wifiDevice() != null) TurboAvailability.AVAILABLE else TurboAvailability.UNSUPPORTED

    override fun prepare(link: DirectLink): Boolean {
        device = wifiDevice()
        return device != null
    }

    override fun connect(link: DirectLink): Boolean {
        val wifi = device ?: return false
        // The passphrase goes on standard input: `--ask` makes nmcli read it there, out of reach of the process list.
        return runner.run(
            "nmcli", "--ask", "--wait", CONNECT_WAIT_SECONDS, "device", "wifi", "connect", link.networkName,
            "ifname", wifi,
            timeoutMillis = CONNECT_TIMEOUT_MILLIS,
            stdin = "${link.passphrase}\n",
        ).succeeded
    }

    override fun disconnect(networkName: String) {
        runner.run("nmcli", "connection", "down", "id", networkName)
    }

    override fun unprepare(networkName: String) {
        runner.run("nmcli", "connection", "delete", "id", networkName)
    }

    /** The first Wi-Fi device NetworkManager lists, as `DEVICE:TYPE` lines; `null` without one. */
    private fun wifiDevice(): String? {
        val listing = runner.run("nmcli", "-t", "-f", "DEVICE,TYPE", "device")
        if (!listing.succeeded) return null
        return listing.output.lines()
            .map { it.split(':') }
            .firstOrNull { it.size >= 2 && it[1] == "wifi" }
            ?.first()
    }

    private companion object {
        const val POLL_MILLIS = 500L
        const val CONNECT_WAIT_SECONDS = "30"
        const val CONNECT_TIMEOUT_MILLIS = 45_000L
    }
}
