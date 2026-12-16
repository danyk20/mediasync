/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.feature.diagnostics.InstallDismissed
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/**
 * Records the programs an installer would start. Answers come from [outcomes] in order; without one, every run succeeds
 * and `plutil` reads MediaSync's own bundle identifier.
 */
private class FakeRunner(private val outcomes: MutableList<Outcome> = mutableListOf()) : ProcessRunner {
    val runs = mutableListOf<List<String>>()
    val detached = mutableListOf<List<String>>()

    /** Sees each run before it is answered, with the folders as they are at that moment. */
    var onRun: (List<String>) -> Unit = {}

    override fun run(command: List<String>): Outcome {
        runs += command
        onRun(command)
        return when {
            outcomes.isNotEmpty() -> outcomes.removeAt(0)
            "plutil" in command -> Outcome(0, MacInstaller.BUNDLE_ID)
            else -> Outcome(0, "")
        }
    }

    override fun detach(command: List<String>, log: File, extraEnvironment: Map<String, String>) {
        detached += command
    }
}

class DesktopInstallersTest {
    @TempDir
    lateinit var folder: Path

    private fun request(launcher: Path, download: String = "MediaSync-0.5.0-macos-arm64.dmg") = InstallRequest(
        download = folder.resolve(download),
        launcher = launcher,
        folder = folder,
        pid = 4242,
    )

    /** `<folder>/Apps/MediaSync.app` with the launcher inside it, as the installer lays the app out. */
    private fun installedApp(): Path {
        val launcher = folder.resolve("Apps/MediaSync.app/Contents/MacOS/MediaSync")
        Files.createDirectories(launcher.parent)
        Files.createFile(launcher)
        return launcher
    }

    @Test
    fun aMacAppIsUpdatableOnlyWhereItIsInstalledAndWritable() {
        val installer = MacInstaller(FakeRunner(), arch = "aarch64")
        installer.supports(installedApp()) shouldBe true
        installer.supports(null) shouldBe false
        installer.supports(Paths.get("/Volumes/MediaSync/MediaSync.app/Contents/MacOS/MediaSync")) shouldBe false
        val translocated = "/private/var/AppTranslocation/X/d/MediaSync.app/Contents/MacOS/MediaSync"
        installer.supports(Paths.get(translocated)) shouldBe false
        installer.supports(Paths.get("/usr/local/bin/mediasync")) shouldBe false
    }

    @Test
    fun aMacUpdateCopiesVerifiesAndDetachesTheDiskImageThenStartsTheHelper() {
        val launcher = installedApp()
        val runner = FakeRunner()

        val prepared = MacInstaller(runner, arch = "aarch64").prepare(request(launcher))
        runner.detached shouldBe emptyList()
        prepared.launch()

        val mount = folder.resolve("mount").toString()
        val app = launcher.parent.parent.parent.toString()
        val staging = folder.resolve("Apps/.MediaSync-update").toString()
        runner.runs.map { it.take(2) } shouldBe listOf(
            listOf("hdiutil", "attach"),
            listOf("ditto", "$mount/MediaSync.app"),
            listOf("codesign", "--verify"),
            listOf("plutil", "-extract"),
            listOf("hdiutil", "detach"),
        )
        runner.runs[0] shouldBe listOf(
            "hdiutil",
            "attach",
            "-nobrowse",
            "-readonly",
            "-noautoopen",
            "-mountpoint",
            mount,
            folder.resolve("MediaSync-0.5.0-macos-arm64.dmg").toString(),
        )
        runner.detached shouldBe listOf(
            listOf(
                "/bin/sh",
                folder.resolve("mac-update.sh").toString(),
                "4242",
                app,
                "$staging/MediaSync.app",
                staging,
            ),
        )
    }

    @Test
    fun aFolderLeftByAnEarlierUpdateIsRemovedBeforeTheCopy() {
        val staging = folder.resolve("Apps/.MediaSync-update")
        Files.createDirectories(staging)
        Files.createFile(staging.resolve("previous.app-leftover"))
        val runner = FakeRunner()
        var leftoverGoneAtCopy = false
        runner.onRun = { command ->
            if (command.first() == "ditto") leftoverGoneAtCopy = !Files.exists(staging.resolve("previous.app-leftover"))
        }

        MacInstaller(runner, arch = "aarch64").prepare(request(installedApp()))

        leftoverGoneAtCopy shouldBe true
    }

    @Test
    fun aFailedPrepareRemovesTheStagingFolder() {
        val staging = folder.resolve("Apps/.MediaSync-update")
        val runner = FakeRunner(mutableListOf(Outcome(1, "image is damaged")))
        shouldThrow<InstallFailed> { MacInstaller(runner, arch = "aarch64").prepare(request(installedApp())) }
        staging.toFile().exists() shouldBe false
    }

    @Test
    fun aRejectedAppRemovesTheStagingFolderToo() {
        val staging = folder.resolve("Apps/.MediaSync-update")
        val runner = FakeRunner(mutableListOf(Outcome(0, ""), Outcome(0, ""), Outcome(0, "com.example.other")))
        shouldThrow<InstallFailed> { MacInstaller(runner, arch = "x86_64").prepare(request(installedApp())) }
        staging.toFile().exists() shouldBe false
    }

    @Test
    fun anIntelMacDoesNotCheckTheSignatureItDoesNotHave() {
        val runner = FakeRunner()
        MacInstaller(runner, arch = "x86_64").prepare(request(installedApp()))
        runner.runs.any { it.first() == "codesign" } shouldBe false
    }

    @Test
    fun aDiskImageOfAnotherAppIsNotInstalledAndIsDetached() {
        // Intel: no signature check, so the answers are attach, ditto, then the bundle identifier.
        val runner = FakeRunner(mutableListOf(Outcome(0, ""), Outcome(0, ""), Outcome(0, "com.example.other")))
        shouldThrow<InstallFailed> { MacInstaller(runner, arch = "x86_64").prepare(request(installedApp())) }
        runner.runs.last() shouldBe listOf("hdiutil", "detach", folder.resolve("mount").toString())
        runner.detached shouldBe emptyList()
    }

    @Test
    fun aDiskImageThatWontOpenStopsTheUpdate() {
        val runner = FakeRunner(mutableListOf(Outcome(1, "image is damaged")))
        shouldThrow<InstallFailed> { MacInstaller(runner, arch = "aarch64").prepare(request(installedApp())) }
        runner.runs.size shouldBe 1
    }

    @Test
    fun aWindowsInstallRunsPowerShellWithEveryPathAsAnArgument() {
        val launcher = Paths.get("C:/Program Files/MediaSync/MediaSync.exe")
        val runner = FakeRunner()
        WindowsInstaller(runner).supports(launcher) shouldBe true
        WindowsInstaller(runner).supports(Paths.get("/usr/bin/mediasync")) shouldBe false

        WindowsInstaller(runner).prepare(request(launcher, "MediaSync-0.5.0-windows-x64.msi")).launch()

        runner.runs shouldBe emptyList()
        runner.detached shouldBe listOf(
            listOf(
                "powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass",
                "-WindowStyle", "Hidden", "-File", folder.resolve("windows-update.ps1").toString(),
                "4242",
                folder.resolve("MediaSync-0.5.0-windows-x64.msi").toString(),
                launcher.parent.toString(),
                launcher.toString(),
            ),
        )
    }

    @Test
    fun aDebianInstallAsksPkexecAndThenStartsTheHelper() {
        val launcher = Paths.get("/opt/mediasync/bin/MediaSync")
        val runner = FakeRunner()
        val installer = LinuxInstaller(runner, hasDnf = true, pkexec = "/bin/sh")
        installer.supports(launcher) shouldBe true
        installer.supports(Paths.get("/home/me/MediaSync")) shouldBe false

        installer.prepare(request(launcher, "MediaSync-0.5.0-linux-amd64.deb")).launch()

        val deb = folder.resolve("MediaSync-0.5.0-linux-amd64.deb").toString()
        runner.runs shouldBe listOf(listOf("/bin/sh", "/usr/bin/apt-get", "install", "--yes", deb))
        runner.detached shouldBe listOf(
            listOf("/bin/sh", folder.resolve("linux-update.sh").toString(), "4242", launcher.toString()),
        )
    }

    @Test
    fun anRpmInstallUsesDnfWhenItIsThereAndRpmWhenItIsNot() {
        val launcher = Paths.get("/opt/mediasync/My Apps/bin/MediaSync")
        val rpm = folder.resolve("MediaSync-0.5.0-linux-x86_64.rpm").toString()
        val withDnf = FakeRunner()
        val rpmRequest = request(launcher, "MediaSync-0.5.0-linux-x86_64.rpm")
        LinuxInstaller(withDnf, hasDnf = true, pkexec = "/bin/sh").prepare(rpmRequest)
        withDnf.runs shouldBe listOf(listOf("/bin/sh", "/usr/bin/dnf", "install", "--assumeyes", rpm))

        val withoutDnf = FakeRunner()
        LinuxInstaller(withoutDnf, hasDnf = false, pkexec = "/bin/sh").prepare(rpmRequest)
        withoutDnf.runs shouldBe listOf(listOf("/bin/sh", "/usr/bin/rpm", "-U", rpm))
    }

    @Test
    fun aDismissedPasswordPromptChangesNothing() {
        val runner = FakeRunner(mutableListOf(Outcome(126, "")))
        val installer = LinuxInstaller(runner, hasDnf = false, pkexec = "/bin/sh")
        shouldThrow<InstallDismissed> {
            installer.prepare(request(Paths.get("/opt/mediasync/bin/MediaSync"), "MediaSync-0.5.0-linux-x86_64.rpm"))
        }
        runner.detached shouldBe emptyList()
    }

    @Test
    fun pkexecExit127IsAFailureNotADismissal() {
        // 127: no authentication agent, or pkexec's own error. Nothing was refused by the user: the download page is
        // offered instead of quietly going back to Idle.
        val runner = FakeRunner(mutableListOf(Outcome(127, "No authentication agent found.")))
        val installer = LinuxInstaller(runner, hasDnf = false, pkexec = "/bin/sh")
        val failure = shouldThrow<InstallFailed> {
            installer.prepare(request(Paths.get("/opt/mediasync/bin/MediaSync"), "MediaSync-0.5.0-linux-x86_64.rpm"))
        }
        failure.message!!.contains("No authentication agent") shouldBe true
        runner.detached shouldBe emptyList()
    }

    @Test
    fun aFailedPackageInstallIsReportedAndNothingStarts() {
        val runner = FakeRunner(mutableListOf(Outcome(1, "dependency problem")))
        val failure = shouldThrow<InstallFailed> {
            LinuxInstaller(runner, hasDnf = false, pkexec = "/bin/sh")
                .prepare(request(Paths.get("/opt/mediasync/bin/MediaSync"), "MediaSync-0.5.0-linux-amd64.deb"))
        }
        failure.message!!.contains("dependency problem") shouldBe true
        runner.detached shouldBe emptyList()
    }
}
