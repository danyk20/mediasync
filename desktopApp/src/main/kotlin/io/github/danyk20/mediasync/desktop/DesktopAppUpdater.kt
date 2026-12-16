/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.github.danyk20.mediasync.core.diagnostics.Area
import io.github.danyk20.mediasync.core.diagnostics.Diagnostics
import io.github.danyk20.mediasync.core.model.Release
import io.github.danyk20.mediasync.core.model.ReleaseAsset
import io.github.danyk20.mediasync.feature.diagnostics.AppUpdater
import io.github.danyk20.mediasync.feature.diagnostics.UpdateProgress
import io.github.danyk20.mediasync.feature.diagnostics.UpdateRunner
import io.github.danyk20.mediasync.feature.diagnostics.UpdateSteps
import io.github.danyk20.mediasync.feature.diagnostics.downloadVerified
import io.github.danyk20.mediasync.feature.diagnostics.pickInstaller
import java.io.File
import java.io.IOException
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.attribute.PosixFilePermissions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow

/**
 * Updates the installed desktop app from its release installer (docs/adr/0011-in-app-updates.md). The installer is
 * downloaded and verified, then the OS's [DesktopInstaller] prepares it. Once that succeeds, its helper starts and
 * MediaSync quits, so the running copies finish and the helper replaces the app.
 *
 * A Gradle run, or a copy outside its installer's folder, has nothing installed to update: the screen links the page.
 */
@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
@Inject
class DesktopAppUpdater(
    private val paths: AppPaths,
    private val launcher: Launcher,
    private val exit: AppExit,
    private val runner: ProcessRunner,
    @ApplicationScope scope: CoroutineScope,
) : AppUpdater {
    private val updates = UpdateRunner(scope)
    override val progress: StateFlow<UpdateProgress> = updates.progress
    override val installing: StateFlow<Release?> = updates.installing

    init {
        // Leftovers of an earlier update (its installer). The log stays until the next update replaces it.
        emptyFolder(folder())
    }

    override fun canInstall(release: Release): Boolean {
        val asset = installAsset(release) ?: return false
        return asset.isTrusted && installerFor(asset)?.supports(launcher.path()) == true
    }

    override fun install(release: Release) {
        val target = installTarget(release) ?: return
        updates.start(release) { downloadAndInstall(release, target) }
    }

    override fun cancel() = updates.cancel()

    /** What an install of [release] needs, or `null` while one runs or this copy can't be updated. */
    private fun installTarget(release: Release): InstallTarget? {
        val busy = progress.value is UpdateProgress.Downloading || progress.value == UpdateProgress.Installing
        val asset = installAsset(release)?.takeIf { !busy && canInstall(release) } ?: return null
        val installer = installerFor(asset)
        val app = launcher.path()
        return if (installer != null && app != null) InstallTarget(asset, installer, app) else null
    }

    /** The release file to install, the installer that handles it, and the running app's launcher. */
    private class InstallTarget(val asset: ReleaseAsset, val installer: DesktopInstaller, val app: Path)

    /** Runs after the runner has stopped any earlier run, so emptying the folder can't delete its download. */
    private suspend fun UpdateSteps.downloadAndInstall(release: Release, target: InstallTarget) {
        val folder = folder()
        emptyFolder(folder)
        copyHelpers(folder)
        val file = downloadVerified(target.asset, folder.resolve(target.asset.name).toFile()) { percent ->
            downloading(percent)
        }
        Diagnostics.log(Area.APP, "Update to ${release.version} verified, preparing ${target.asset.name}")
        installing()
        val request = InstallRequest(file.toPath(), target.app, folder, ProcessHandle.current().pid())
        target.installer.prepare(request).launch()
        exit.quit()
    }

    /** The installer for this computer, by the names the Release workflow gives them. */
    private fun installAsset(release: Release): ReleaseAsset? = pickInstaller(
        release.assets,
        System.getProperty("os.name").orEmpty(),
        System.getProperty("os.arch").orEmpty(),
        hasDpkg = File(DPKG_PATH).exists(),
    )

    /** The installer that handles this file type on this computer, or `null` if none does. */
    private fun installerFor(asset: ReleaseAsset): DesktopInstaller? = when {
        asset.name.endsWith(".dmg") -> MacInstaller(runner, System.getProperty("os.arch").orEmpty())

        asset.name.endsWith(".msi") -> WindowsInstaller(runner)

        asset.name.endsWith(".deb") || asset.name.endsWith(".rpm") ->
            LinuxInstaller(runner, hasDnf = File(DNF_PATH).exists())

        else -> null
    }?.takeIf { installer -> installer.supports(launcher.path()) }

    private fun folder(): Path = paths.updates

    /** Writes the helper scripts beside the download. Their text is a resource, so the installed app has it too. */
    private fun copyHelpers(folder: Path) {
        listOf(MacInstaller.SCRIPT, WindowsInstaller.SCRIPT, LinuxInstaller.SCRIPT).forEach { name ->
            val text = DesktopAppUpdater::class.java.getResourceAsStream("/update/$name")?.use { it.readBytes() }
                ?: throw IOException("The update helper $name is missing from the app")
            folder.resolve(name).toFile().writeBytes(text)
        }
    }

    private fun emptyFolder(folder: Path) {
        createFolder(folder)
        folder.toFile().listFiles().orEmpty()
            .filterNot { it.name == UPDATE_LOG }
            .forEach { it.deleteRecursively() }
    }

    /** A new folder is owner-only on POSIX systems: the installer stays private until verified. */
    private fun createFolder(folder: Path) {
        if (POSIX_SUPPORTED) {
            Files.createDirectories(folder, PosixFilePermissions.asFileAttribute(OWNER_ONLY))
        } else {
            Files.createDirectories(folder)
        }
    }

    private companion object {
        const val DPKG_PATH = "/usr/bin/dpkg"
        const val DNF_PATH = "/usr/bin/dnf"
        val POSIX_SUPPORTED = "posix" in FileSystems.getDefault().supportedFileAttributeViews()
        val OWNER_ONLY = setOf(
            PosixFilePermission.OWNER_READ,
            PosixFilePermission.OWNER_WRITE,
            PosixFilePermission.OWNER_EXECUTE,
        )
    }
}
