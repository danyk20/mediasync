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
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.github.danyk20.mediasync.core.diagnostics.Area
import io.github.danyk20.mediasync.core.diagnostics.Diagnostics
import io.github.danyk20.mediasync.core.model.Release
import io.github.danyk20.mediasync.core.model.ReleaseAsset
import io.github.danyk20.mediasync.sync.android.ApplicationScope
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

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
    @ApplicationScope private val scope: CoroutineScope,
) : AppUpdater {
    private val state = MutableStateFlow<UpdateProgress>(UpdateProgress.Idle)
    override val progress: StateFlow<UpdateProgress> = state.asStateFlow()

    /** The running download or install, so [cancel] can stop it. */
    private var running: Job? = null

    override fun canInstall(release: Release): Boolean =
        !releases.fromPlay() && pickApk(release, abis())?.isTrusted == true && requestsInstallPermission()

    override fun install(release: Release) {
        val busy = state.value is UpdateProgress.Downloading || state.value == UpdateProgress.Installing
        if (busy || !canInstall(release)) return
        if (!context.packageManager.canRequestPackageInstalls()) {
            state.value = UpdateProgress.NeedsPermission
            return
        }
        val asset = pickApk(release, abis()) ?: return
        Diagnostics.log(Area.APP, "Update to ${release.version} started: ${asset.name}")
        state.value = UpdateProgress.Downloading(null)
        running = scope.launch(Dispatchers.IO) { downloadAndInstall(release, asset) }
    }

    override fun cancel() {
        if (state.value !is UpdateProgress.Downloading) return
        running?.cancel()
        running = null
        Diagnostics.log(Area.APP, "Update download cancelled")
        state.value = UpdateProgress.Idle
    }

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
            PackageInstaller.STATUS_FAILURE_ABORTED -> state.value = UpdateProgress.Idle

            else -> {
                Diagnostics.log(Area.APP, "Update not installed: status $status, $message")
                state.value = UpdateProgress.Failed
            }
        }
    }

    private suspend fun downloadAndInstall(release: Release, asset: ReleaseAsset) {
        try {
            val folder = File(context.cacheDir, UPDATES_FOLDER).apply {
                deleteRecursively()
                mkdirs()
            }
            val apk = downloadVerified(asset, File(folder, asset.name)) { percent ->
                state.value = UpdateProgress.Downloading(percent)
            }
            Diagnostics.log(Area.APP, "Update to ${release.version} verified, installing")
            state.value = UpdateProgress.Installing
            installWith(apk)
        } catch (stopped: CancellationException) {
            throw stopped
        } catch (failure: IOException) {
            Diagnostics.log(Area.APP, "Update to ${release.version} failed", failure)
            state.value = UpdateProgress.Failed
        } catch (failure: SecurityException) {
            Diagnostics.log(Area.APP, "Update to ${release.version} refused by the system", failure)
            state.value = UpdateProgress.Failed
        }
    }

    /**
     * Writes [apk] into a PackageInstaller session for this app and commits it. The session is abandoned when that
     * fails, so nothing half-written stays with the system.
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
        try {
            installer.openSession(sessionId).use { session ->
                writeApk(session, apk)
                session.commit(resultIntent(sessionId).intentSender)
            }
        } catch (failure: IOException) {
            installer.abandonSession(sessionId)
            throw failure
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
