/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import java.io.File
import java.nio.file.Path

/**
 * Installs the Debian or Fedora package with the system's package manager, through pkexec (docs/adr/0011). The
 * password prompt comes first, while MediaSync still runs: cancelling it loses nothing. Then `linux-update.sh` waits
 * for MediaSync to quit and starts the installed version. Only a copy under /opt/mediasync (the packages' folder) can
 * be updated.
 */
class LinuxInstaller(
    private val runner: ProcessRunner,
    private val hasDnf: Boolean,
    private val pkexec: String = PKEXEC,
) : DesktopInstaller {
    override fun supports(launcher: Path?): Boolean =
        launcher?.toAbsolutePath()?.startsWith(PACKAGE_FOLDER) == true && File(pkexec).exists()

    override fun prepare(request: InstallRequest): Prepared {
        val file = request.download.toString()
        val command = when {
            file.endsWith(".deb") -> listOf(pkexec, APT_GET, "install", "--yes", file)
            hasDnf -> listOf(pkexec, DNF, "install", "--assumeyes", file)
            else -> listOf(pkexec, RPM, "-U", file)
        }
        val result = runner.run(command)
        when (result.exitCode) {
            0 -> Unit

            // pkexec's own codes: 126 when the prompt was dismissed, 127 when the user isn't allowed to install.
            PKEXEC_DISMISSED, PKEXEC_NOT_AUTHORIZED -> throw InstallDismissed()

            else -> throw InstallFailed("The package didn't install (exit ${result.exitCode}): ${result.output.trim()}")
        }
        val script = request.folder.resolve(SCRIPT)
        return Prepared {
            runner.detach(
                listOf("/bin/sh", script.toString(), request.pid.toString(), request.launcher.toString()),
                request.folder.resolve(UPDATE_LOG).toFile(),
            )
        }
    }

    companion object {
        const val SCRIPT = "linux-update.sh"
        const val PKEXEC = "/usr/bin/pkexec"
        const val APT_GET = "/usr/bin/apt-get"
        const val DNF = "/usr/bin/dnf"
        const val RPM = "/usr/bin/rpm"
        const val PACKAGE_FOLDER = "/opt/mediasync"
        private const val PKEXEC_DISMISSED = 126
        private const val PKEXEC_NOT_AUTHORIZED = 127
    }
}
