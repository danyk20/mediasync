/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.desktop

import io.github.danyk20.mediasync.sync.android.TurboAvailability
import io.github.danyk20.mediasync.sync.engine.DirectLink
import java.io.IOException
import java.nio.file.Files

/**
 * Turbo's sending side on Windows, with `netsh wlan`, which needs no administrator rights. Joining writes a manual WLAN
 * profile for the phone's network, connects to it, and deletes the profile again when leaving. `netsh` output is
 * localized, so only exit codes are read.
 */
class WindowsDirectLinks(
    private val runner: CommandRunner = ProcessCommandRunner(),
    interfaces: () -> List<LocalInterface> = LocalInterface::system,
    reachable: (host: String, port: Int) -> Boolean = ::tcpReachable,
    pollMillis: Long = POLL_MILLIS,
    log: (String) -> Unit = {},
) : WifiGroupLinks(interfaces, reachable, pollMillis, log) {

    /** A WLAN adapter is there when `netsh` can show its interfaces. */
    override fun availability(): TurboAvailability = if (runner.run("netsh", "wlan", "show", "interfaces").succeeded) {
        TurboAvailability.AVAILABLE
    } else {
        TurboAvailability.UNSUPPORTED
    }

    override fun prepare(link: DirectLink): Boolean = try {
        val file = Files.createTempFile("mediasync-wlan", ".xml")
        try {
            Files.write(file, wlanProfileXml(link.networkName, link.passphrase).toByteArray(Charsets.UTF_8))
            runner.run("netsh", "wlan", "add", "profile", "filename=$file", "user=current").succeeded
        } finally {
            Files.deleteIfExists(file)
        }
    } catch (_: IOException) {
        false
    }

    override fun connect(link: DirectLink): Boolean =
        runner.run("netsh", "wlan", "connect", "name=${link.networkName}", "ssid=${link.networkName}").succeeded

    override fun disconnect(networkName: String) {
        runner.run("netsh", "wlan", "disconnect")
    }

    override fun unprepare(networkName: String) {
        runner.run("netsh", "wlan", "delete", "profile", "name=$networkName")
    }

    private companion object {
        const val POLL_MILLIS = 500L
    }
}
