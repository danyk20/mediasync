/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.feature.diagnostics

import android.content.Context
import android.os.Build
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import io.github.danyk20.mediasync.core.model.ExercisedOnDevice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import io.github.danyk20.mediasync.core.model.Release

@ExercisedOnDevice(coveredBy = "UpdatesTest (version rules and the GitHub answer); a check on an emulator")
@ContributesBinding(AppScope::class)
@Inject
class GitHubReleases(private val context: Context) : Releases {
    override fun fromPlay(): Boolean = installer() == PLAY_STORE

    override fun installed(): String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

    override suspend fun latest(): Release? = withContext(Dispatchers.IO) { fetchLatestRelease() }

    private fun installer(): String? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
    } else {
        @Suppress("DEPRECATION")
        context.packageManager.getInstallerPackageName(context.packageName)
    }

    private companion object {
        const val PLAY_STORE = "com.android.vending"
    }
}
