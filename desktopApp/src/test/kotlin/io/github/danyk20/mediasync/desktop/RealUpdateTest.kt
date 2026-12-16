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
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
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

        val release = latestRelease()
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
                windowsInstalledVersions() shouldBe listOf(release.version)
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

    /**
     * The versions Windows Installer has for this project's upgrade code, one per line. Asked of Windows Installer
     * itself: a per-user MSI isn't always registered under the Uninstall key. stdout and stderr are kept apart, and a
     * failed query fails the test instead of being compared as a version.
     */
    private fun windowsInstalledVersions(): List<String> {
        val process = ProcessBuilder(
            "powershell.exe",
            "-NoProfile",
            "-NonInteractive",
            "-Command",
            WINDOWS_VERSIONS_SCRIPT,
        ).start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        val errors = process.errorStream.bufferedReader().use { it.readText() }
        val code = process.waitFor()
        check(code == 0 && errors.isBlank()) { "the Windows Installer query failed (exit $code): ${errors.trim()}" }
        return output.lines().map { it.trim() }.filter { it.isNotEmpty() }
    }

    /**
     * The latest release, from GitHub. Anonymous requests are rate-limited on shared runner addresses, so a token in
     * GH_TOKEN (when set) is sent, and a failed request is tried again. The token itself never appears in a message.
     */
    private fun latestRelease(): Release {
        var lastAnswer = "no answer"
        repeat(FETCH_ATTEMPTS) { attempt ->
            var status = -1
            val release = fetchLatestRelease { url -> getWithToken(url) { status = it } }
            if (release != null) return release
            lastAnswer = if (status < 0) "no connection" else "HTTP $status"
            if (attempt < FETCH_ATTEMPTS - 1) Thread.sleep(FETCH_PAUSE_MILLIS)
        }
        error("GitHub didn't give the latest release after $FETCH_ATTEMPTS tries (last answer: $lastAnswer)")
    }

    /** The body of [url] if GitHub answers 200 OK; [onStatus] gets the HTTP status (-1 when there was no answer). */
    private fun getWithToken(url: String, onStatus: (Int) -> Unit): String? {
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        connection.connectTimeout = FETCH_TIMEOUT_MILLIS
        connection.readTimeout = FETCH_TIMEOUT_MILLIS
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        System.getenv("GH_TOKEN")?.takeIf { it.isNotBlank() }?.let {
            connection.setRequestProperty("Authorization", "Bearer $it")
        }
        return try {
            val status = connection.responseCode
            onStatus(status)
            if (status ==
                HttpURLConnection.HTTP_OK
            ) {
                connection.inputStream.bufferedReader().use { it.readText() }
            } else {
                null
            }
        } catch (_: IOException) {
            onStatus(-1)
            null
        } finally {
            connection.disconnect()
        }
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
        const val FETCH_ATTEMPTS = 3
        const val FETCH_PAUSE_MILLIS = 20_000L
        const val FETCH_TIMEOUT_MILLIS = 10_000

        /** Windows Installer's answer for the project's upgrade code, as PowerShell: one line per installed version. */
        val WINDOWS_VERSIONS_SCRIPT = listOf(
            "\$i = New-Object -ComObject WindowsInstaller.Installer",
            "\$code = '{6F5B2C1E-8D4A-4E7B-9A31-52C0F7D0B6A4}'",
            "\$list = \$i.GetType().InvokeMember('RelatedProducts', 'GetProperty', \$null, \$i, @(\$code))",
            "\$type = \$list.GetType()",
            "\$count = \$type.InvokeMember('Count', 'GetProperty', \$null, \$list, \$null)",
            "for (\$n = 0; \$n -lt \$count; \$n++) {",
            "    try { \$product = \$type.InvokeMember('Item', 'GetProperty', \$null, \$list, @(\$n)) }",
            "    catch { \$product = \$type.InvokeMember('Item', 'GetProperty', \$null, \$list, @(\$n + 1)) }",
            "    \$i.GetType().InvokeMember('ProductInfo', 'GetProperty', \$null, \$i, @(\$product, 'VersionString'))",
            "}",
        ).joinToString("\n")

        const val POLL_MILLIS = 500L

        /** The macOS package version is 1.x.y for 0.x.y (docs/desktop.md). */
        fun macVersion(version: String): String {
            val parts = version.split(".")
            return if (parts[0] == "0") "1.${parts[1]}.${parts[2]}" else version
        }
    }
}
