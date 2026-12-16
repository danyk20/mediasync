/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.core.model.Release
import io.github.danyk20.mediasync.core.model.ReleaseAsset
import io.github.danyk20.mediasync.feature.diagnostics.downloadVerified
import io.github.danyk20.mediasync.feature.diagnostics.fetchLatestRelease
import io.github.danyk20.mediasync.feature.diagnostics.pickInstaller
import io.kotest.matchers.shouldBe
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test

/**
 * The whole update, for real: an INSTALLED older MediaSync (the launcher given with `-Pmediasync.realUpdate.launcher`)
 * is updated to the latest GitHub release, through the same downloadVerified, installer and helper as the app uses.
 * Skipped without the property. The dummy process that stands for MediaSync has already ended, so the helper goes on
 * at once. On macOS a stand-in `open` is first on the helper's PATH, so the real app never starts.
 *
 * Output: desktopApp/build/real-update (the download and update.log).
 */
class RealUpdateTest {
    private val launcherText = System.getProperty(LAUNCHER_PROPERTY).orEmpty()
    private val folder: Path = Paths.get("build", "real-update").toAbsolutePath()
    private val os = System.getProperty("os.name").orEmpty().lowercase()

    @Test
    fun anInstalledOlderCopyUpdatesToTheLatestRelease() {
        assumeTrue(launcherText.isNotBlank(), "set -P$LAUNCHER_PROPERTY=<installed launcher> to run this test")
        val installed = Paths.get(launcherText).toAbsolutePath()
        check(Files.isRegularFile(installed)) { "no installed MediaSync launcher at $installed" }
        folder.toFile().deleteRecursively()
        Files.createDirectories(folder)

        val release = checkNotNull(fetchLatestRelease()) { "GitHub didn't give the latest release" }
        val asset = checkNotNull(
            pickInstaller(
                release.assets,
                System.getProperty("os.name").orEmpty(),
                System.getProperty("os.arch").orEmpty(),
                File(DPKG).exists(),
            ),
        ) { "the latest release has no installer for this computer" }
        assertTrue(asset.isTrusted, "the release's installer isn't trusted: ${asset.url}")
        val download = runBlocking { downloadVerified(asset, folder.resolve(asset.name).toFile()) }

        // The helpers are written beside the download, as the app does before every download.
        listOf("mac-update.sh", "windows-update.ps1", "linux-update.sh").forEach { name ->
            val text = RealUpdateTest::class.java.getResourceAsStream("/update/$name")!!.use { it.readBytes() }
            folder.resolve(name).toFile().writeBytes(text)
        }

        val fakeBin = folder.resolve("bin").toFile().apply { mkdirs() }
        val openLog = folder.resolve("open.log")
        if (os.startsWith("mac")) writeStandInOpen(fakeBin, openLog)
        val runner = if (os.startsWith("mac")) StandInOpenRunner(fakeBin) else SystemProcessRunner
        val installer = installerFor(asset, runner)
        installer.prepare(InstallRequest(download.toPath(), installed, folder, deadProcessId())).launch()

        waitForHelper(installed, asset)
        assertUpdated(installed, release, openLog)
    }

    private fun installerFor(asset: ReleaseAsset, runner: ProcessRunner): DesktopInstaller = when {
        asset.name.endsWith(".dmg") -> MacInstaller(runner, System.getProperty("os.arch").orEmpty())
        asset.name.endsWith(".msi") -> WindowsInstaller(runner)
        else -> LinuxInstaller(runner, hasDnf = File(DNF).exists(), pkexec = SUDO)
    }

    /**
     * The helper finishes by removing what it used: the staging folder (macOS) or the MSI (Windows). Linux installs
     * before its helper starts, so there is nothing to wait for.
     */
    private fun waitForHelper(installed: Path, asset: ReleaseAsset) {
        val done: () -> Boolean = when {
            asset.name.endsWith(".dmg") -> {
                { !installed.parent.parent.parent.parent.resolve(".MediaSync-update").toFile().exists() }
            }

            asset.name.endsWith(".msi") -> {
                { !folder.resolve(asset.name).toFile().exists() }
            }

            else -> {
                { true }
            }
        }
        val deadline = System.currentTimeMillis() + HELPER_WAIT_MILLIS
        while (!done() && System.currentTimeMillis() < deadline) Thread.sleep(POLL_MILLIS)
        check(done()) {
            "the update helper didn't finish within ${HELPER_WAIT_MILLIS / 1000} s (see $folder/update.log)"
        }
    }

    private fun assertUpdated(installed: Path, release: Release, openLog: Path) {
        when {
            os.startsWith("mac") -> {
                val app = installed.parent.parent.parent
                val version = SystemProcessRunner.run(
                    listOf(
                        "plutil",
                        "-extract",
                        "CFBundleShortVersionString",
                        "raw",
                        "-o",
                        "-",
                        "$app/Contents/Info.plist",
                    ),
                ).output.trim()
                version shouldBe macVersion(release.version)
                SystemProcessRunner.run(listOf("codesign", "--verify", "--deep", "--strict", "$app")).exitCode shouldBe
                    0
                Files.readString(openLog).trim() shouldBe app.toString()
            }

            os.startsWith("windows") -> {
                val versions = windowsUninstallVersions()
                versions shouldBe listOf(release.version)
                installed.toFile().exists() shouldBe true
            }

            else -> {
                val version = SystemProcessRunner.run(
                    listOf("dpkg-query", "-W", "-f=\${Version}", "mediasync"),
                ).output.trim()
                assertTrue(version.startsWith(release.version), "installed package version is $version")
            }
        }
    }

    /** Only one MediaSync uninstall entry may exist, and its version is the new one. */
    private fun windowsUninstallVersions(): List<String> {
        val script =
            "Get-ChildItem HKCU:\\Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall | Get-ItemProperty | " +
                "Where-Object { \$_.DisplayName -like 'MediaSync*' } | ForEach-Object { \$_.DisplayVersion }"
        val output = SystemProcessRunner.run(
            listOf("powershell.exe", "-NoProfile", "-NonInteractive", "-Command", script),
        ).output
        return output.lines().map { it.trim() }.filter { it.isNotEmpty() }
    }

    /** A process that has ended: its PID stands for the MediaSync that quit. */
    private fun deadProcessId(): Long {
        val command = if (os.startsWith("windows")) listOf("cmd", "/c", "exit 0") else listOf("/bin/sh", "-c", "exit 0")
        return ProcessBuilder(command).start().also { it.waitFor() }.pid()
    }

    private fun writeStandInOpen(bin: File, log: Path) {
        File(bin, "open").apply {
            writeText("#!/bin/sh\necho \"\$1\" >> \"$log\"\n")
            setExecutable(true)
        }
    }

    /** Runs the helper with the stand-in `open` first on its PATH; everything else as the app runs it. */
    private class StandInOpenRunner(private val bin: File) : ProcessRunner by SystemProcessRunner {
        override fun detach(command: List<String>, log: File, extraEnvironment: Map<String, String>) {
            SystemProcessRunner.detach(
                command,
                log,
                extraEnvironment + ("PATH" to "${bin.absolutePath}:${System.getenv("PATH")}"),
            )
        }
    }

    private companion object {
        const val LAUNCHER_PROPERTY = "mediasync.realUpdate.launcher"
        const val DPKG = "/usr/bin/dpkg"
        const val DNF = "/usr/bin/dnf"
        const val SUDO = "/usr/bin/sudo"
        const val HELPER_WAIT_MILLIS = 180_000L
        const val POLL_MILLIS = 500L

        /** The macOS package version is 1.x.y for 0.x.y (docs/desktop.md). */
        fun macVersion(version: String): String {
            val parts = version.split(".")
            return if (parts[0] == "0") "1.${parts[1]}.${parts[2]}" else version
        }
    }
}
