/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import java.io.File
import java.nio.file.Files
import java.nio.file.Path

/**
 * Installs the macOS disk image (docs/adr/0011-in-app-updates.md): the new `MediaSync.app` is copied beside the
 * installed one, on the same volume, so the swap is a rename. The helper `mac-update.sh` swaps them once MediaSync has
 * quit. Our own download has no quarantine flag, so Gatekeeper doesn't ask.
 */
class MacInstaller(private val runner: ProcessRunner, private val arch: String) : DesktopInstaller {
    override fun supports(launcher: Path?): Boolean {
        val app = launcher?.let(::appBundleOf) ?: return false
        val text = app.toString()
        if (text.startsWith("/Volumes/") || "AppTranslocation" in text) return false
        return Files.isWritable(app.parent)
    }

    override fun prepare(request: InstallRequest): Prepared {
        val app = appBundleOf(request.launcher) ?: throw InstallFailed("MediaSync isn't in an app bundle")
        val staging = app.parent.resolve(STAGING_FOLDER)
        val new = staging.resolve(APP_NAME)
        val mount = request.folder.resolve("mount")
        var ready = false
        try {
            // A folder left by an earlier, failed update: ditto would merge into it, and `mv` would move the installed
            // app into it. Start from nothing.
            staging.toFile().deleteRecursively()
            Files.createDirectories(staging)
            attach(request.download, mount)
            try {
                copyApp(mount.resolve(APP_NAME), new)
                verify(new)
            } finally {
                detach(mount)
            }
            ready = true
        } finally {
            // The helper needs the staging folder only once everything above worked.
            if (!ready) staging.toFile().deleteRecursively()
        }
        val swap =
            listOf(
                request.folder.resolve(SCRIPT).toString(),
                request.pid.toString(),
                app.toString(),
                new.toString(),
                staging.toString(),
            )
        return Prepared {
            runner.detach(listOf("/bin/sh") + swap, request.folder.resolve(UPDATE_LOG).toFile())
        }
    }

    private fun attach(image: Path, mount: Path) {
        Files.createDirectories(mount)
        val command = listOf("hdiutil", "attach", "-nobrowse", "-readonly", "-noautoopen")
        val result = runner.run(command + listOf("-mountpoint", mount.toString(), image.toString()))
        if (result.exitCode != 0) throw InstallFailed("The disk image didn't open: ${result.output.trim()}")
    }

    private fun detach(mount: Path) {
        runner.run(listOf("hdiutil", "detach", mount.toString()))
        mount.toFile().delete()
    }

    private fun copyApp(source: Path, target: Path) {
        val result = runner.run(listOf("ditto", source.toString(), target.toString()))
        if (result.exitCode != 0) throw InstallFailed("The new app couldn't be copied: ${result.output.trim()}")
    }

    /**
     * The new app must be properly signed where this Mac is Apple silicon (the Intel build isn't signed,
     * docs/desktop.md), and it must be MediaSync's own bundle, so an update can't swap in another app.
     */
    private fun verify(app: Path) {
        if (arch.lowercase() in ARM_ARCHITECTURES) {
            val signed = runner.run(listOf("codesign", "--verify", "--deep", "--strict", app.toString()))
            if (signed.exitCode != 0) throw InstallFailed("The new app's signature doesn't check out")
        }
        val plist = app.resolve("Contents/Info.plist")
        val identifier = runner.run(listOf("plutil", "-extract", "CFBundleIdentifier", "raw", "-o", "-", "$plist"))
        if (identifier.exitCode != 0 || identifier.output.trim() != BUNDLE_ID) {
            throw InstallFailed("The new app isn't MediaSync: ${identifier.output.trim()}")
        }
    }

    companion object {
        const val STAGING_FOLDER = ".MediaSync-update"
        const val APP_NAME = "MediaSync.app"
        const val SCRIPT = "mac-update.sh"
        const val BUNDLE_ID = "io.github.danyk20.mediasync.desktop"
        private val ARM_ARCHITECTURES = setOf("aarch64", "arm64")
    }
}
