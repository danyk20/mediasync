/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.feature.diagnostics

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.android.BroadcastReceiverKey
import io.github.danyk20.mediasync.core.diagnostics.Area
import io.github.danyk20.mediasync.core.diagnostics.Diagnostics
import io.github.danyk20.mediasync.core.model.Release
import io.github.danyk20.mediasync.core.model.ReleaseAsset
import io.github.danyk20.mediasync.sync.android.ApplicationScope
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow

/**
 * Updates the Android app from its GitHub APK (docs/adr/0011-in-app-updates.md). Google Play copies are never offered
 * one. The APK is downloaded and verified (downloadVerified), then handed to PackageInstaller as a session that
 * this app owns; the result comes back to [UpdateResultReceiver]. The install needs the REQUEST_INSTALL_PACKAGES
 * permission, which only the GitHub builds declare (app/src/selfUpdate).
 */
@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
@Inject
class AndroidAppUpdater(
    private val context: Context,
    private val releases: Releases,
    @ApplicationScope scope: CoroutineScope,
) : AppUpdater {
    private val runner = UpdateRunner(scope)
    override val progress: StateFlow<UpdateProgress> = runner.progress
    override val installing: StateFlow<Release?> = runner.installing

    override fun canInstall(release: Release): Boolean =
        !releases.fromPlay() && pickApk(release, abis())?.isTrusted == true && requestsInstallPermission()

    override fun install(release: Release) {
        val busy = progress.value is UpdateProgress.Downloading || progress.value == UpdateProgress.Installing
        if (busy || !canInstall(release)) return
        if (!context.packageManager.canRequestPackageInstalls()) {
            runner.resolve(UpdateProgress.NeedsPermission)
            return
        }
        val asset = pickApk(release, abis()) ?: return
        runner.start(release) { downloadAndInstall(release, asset) }
    }

    override fun cancel() = runner.cancel()

    override fun openPermissionSettings() {
        val uri = Uri.fromParts("package", context.packageName, null)
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, uri)
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** The system's answer to the install, from [UpdateResultReceiver]. */
    fun onInstallResult(status: Int, message: String?, confirmation: Intent?) {
        when (status) {
            // The system asks the user to confirm: its screen opens, and the answer comes back later.
            PackageInstaller.STATUS_PENDING_USER_ACTION -> confirmation?.let {
                context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }

            // The new version replaces this app, so there's no screen to update.
            PackageInstaller.STATUS_SUCCESS -> Diagnostics.log(Area.APP, "Update installed")

            // The user said no on the system's screen: nothing failed.
            PackageInstaller.STATUS_FAILURE_ABORTED -> runner.resolve(UpdateProgress.Idle)

            else -> {
                Diagnostics.log(Area.APP, "Update not installed: status $status, $message")
                runner.resolve(UpdateProgress.Failed)
            }
        }
    }

    private suspend fun UpdateSteps.downloadAndInstall(release: Release, asset: ReleaseAsset) {
        val folder = File(context.cacheDir, UPDATES_FOLDER).apply {
            deleteRecursively()
            mkdirs()
        }
        val apk = downloadVerified(asset, File(folder, asset.name)) { percent -> downloading(percent) }
        Diagnostics.log(Area.APP, "Update to ${release.version} verified, installing")
        installing()
        installWith(apk)
    }

    /**
     * Writes [apk] into a PackageInstaller session for this app and commits it. The session is abandoned whenever the
     * commit doesn't happen, so nothing half-written stays with the system.
     */
    private fun installWith(apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val sessionId = installer.createSession(params)
        var committed = false
        try {
            installer.openSession(sessionId).use { session ->
                writeApk(session, apk)
                session.commit(resultIntent(sessionId).intentSender)
            }
            committed = true
        } finally {
            if (!committed) installer.abandonSession(sessionId)
        }
    }

    private fun writeApk(session: PackageInstaller.Session, apk: File) {
        session.openWrite(apk.name, 0, apk.length()).use { out ->
            apk.inputStream().use { it.copyTo(out) }
            session.fsync(out)
        }
    }

    /** Where the system reports the install: [UpdateResultReceiver], which the system fills in with the result. */
    private fun resultIntent(sessionId: Int): PendingIntent {
        val intent = Intent(context, UpdateResultReceiver::class.java)
        val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getBroadcast(context, sessionId, intent, PendingIntent.FLAG_UPDATE_CURRENT or mutable)
    }

    /** Whether this build's manifest asks for REQUEST_INSTALL_PACKAGES: a build without it only links the download. */
    private fun requestsInstallPermission(): Boolean {
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        return info.requestedPermissions?.contains(Manifest.permission.REQUEST_INSTALL_PACKAGES) == true
    }

    private fun abis(): List<String> = Build.SUPPORTED_ABIS.toList()

    private companion object {
        const val UPDATES_FOLDER = "updates"
    }
}

/**
 * Receives the system's answer to an in-app update's install (AndroidAppUpdater). Not exported: only the PendingIntent
 * that AndroidAppUpdater hands to PackageInstaller reaches it.
 */
@ContributesIntoMap(AppScope::class, binding<BroadcastReceiver>())
@BroadcastReceiverKey
@Inject
class UpdateResultReceiver(private val updater: AndroidAppUpdater) : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        updater.onInstallResult(status, message, confirmation(intent))
    }

    @Suppress("DEPRECATION")
    private fun confirmation(intent: Intent): Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
    } else {
        intent.getParcelableExtra(Intent.EXTRA_INTENT)
    }
}
