/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.feature.diagnostics

import io.github.danyk20.mediasync.core.model.Release
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Where an in-app update of a GitHub copy stands. Only the user's taps start one (docs/adr/0011-in-app-updates.md). */
sealed interface UpdateProgress {
    /** Nothing is happening: the user may update now. */
    data object Idle : UpdateProgress

    /** The new version is downloading; [percent] is `null` while its size isn't known. */
    data class Downloading(val percent: Int?) : UpdateProgress

    /** The verified file is with the system installer. The app closes, or restarts, by itself. */
    data object Installing : UpdateProgress

    /** Android: the user hasn't allowed MediaSync to install apps yet (Settings opens the switch). */
    data object NeedsPermission : UpdateProgress

    /** The update didn't happen. The screen offers Try again and the download page. */
    data object Failed : UpdateProgress
}

/**
 * Downloads, verifies and installs a newer MediaSync from GitHub, for each platform that can do it. Where the platform
 * can't, [canInstall] is `false` and the screen keeps offering the download page (docs/adr/0011-in-app-updates.md).
 *
 * Implementations run their work in the application's scope, so leaving Settings doesn't stop a download.
 */
interface AppUpdater {
    /** Where the current update stands; [UpdateProgress.Idle] when none is running. */
    val progress: StateFlow<UpdateProgress>

    /** Whether [release] can be installed here: the copy is not from Google Play and the release has a trusted file. */
    fun canInstall(release: Release): Boolean

    /** Starts the update to [release]. Does nothing while a download or an install is already running. */
    fun install(release: Release)

    /** Stops a running download, and deletes what it had written. */
    fun cancel()

    /** Opens the system setting that lets MediaSync install apps (Android). Other platforms do nothing. */
    fun openPermissionSettings() {}
}

/**
 * The updater of a platform that can't install: it never offers an update, so the screen shows the download page only.
 * Bound until a platform installs its own updates.
 */
class LinkOnlyUpdater : AppUpdater {
    private val state = MutableStateFlow<UpdateProgress>(UpdateProgress.Idle)
    override val progress: StateFlow<UpdateProgress> = state.asStateFlow()

    override fun canInstall(release: Release): Boolean = false

    override fun install(release: Release) = Unit

    override fun cancel() = Unit
}
