/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import java.nio.file.Path

/**
 * Installs the Windows MSI over the installed MediaSync (docs/adr/0011-in-app-updates.md). The per-user MSI needs no
 * administrator rights. `windows-update.ps1` waits for MediaSync to quit, runs msiexec, and starts MediaSync again
 * whatever msiexec answers: a failed upgrade rolls back to the version that was there.
 */
class WindowsInstaller(private val runner: ProcessRunner) : DesktopInstaller {
    override fun supports(launcher: Path?): Boolean =
        launcher?.fileName?.toString()?.endsWith(".exe", ignoreCase = true) == true

    override fun prepare(request: InstallRequest): Prepared {
        val script = request.folder.resolve(SCRIPT)
        val installDir = request.launcher.parent ?: throw InstallFailed("MediaSync has no folder to install into")
        return Prepared {
            runner.detach(
                listOf(
                    "powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-WindowStyle", "Hidden",
                    "-File", script.toString(),
                    request.pid.toString(),
                    request.download.toString(),
                    installDir.toString(),
                    request.launcher.toString(),
                    request.folder.resolve(UPDATE_LOG).toString(),
                ),
                request.folder.resolve(UPDATE_LOG).toFile(),
            )
        }
    }

    companion object {
        const val SCRIPT = "windows-update.ps1"
    }
}
