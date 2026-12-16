/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.feature.diagnostics

import io.github.danyk20.mediasync.core.diagnostics.Area
import io.github.danyk20.mediasync.core.diagnostics.Diagnostics
import io.github.danyk20.mediasync.core.model.Release
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The user refused the install (the password prompt was dismissed): nothing changed and nothing failed. */
class InstallDismissed : IOException("The install was dismissed")

/** What the work of one update reports while it runs. */
interface UpdateSteps {
    /** The download so far, `null` while its size is unknown. Ignored once the update is cancelled or superseded. */
    fun downloading(percent: Int?)

    /** The verified file goes to the system installer. Ignored once the update is cancelled or superseded. */
    fun installing()
}

/**
 * Runs one in-app update at a time, for the Android and desktop updaters (docs/adr/0011-in-app-updates.md).
 *
 * Every report is tied to the run that made it: a cancelled or superseded run can't change the state again. A new run
 * first stops the old one and waits for it to finish, so the old run's cleanup can't delete the new run's download.
 */
class UpdateRunner(private val scope: CoroutineScope) {
    private val state = MutableStateFlow<UpdateProgress>(UpdateProgress.Idle)

    /** Where the update stands. */
    val progress: StateFlow<UpdateProgress> = state.asStateFlow()

    private val running = MutableStateFlow<Release?>(null)

    /** The release being downloaded, installed or waiting after a failure; `null` when Idle. */
    val installing: StateFlow<Release?> = running.asStateFlow()

    private var job: Job? = null

    /** The run allowed to report; any other run is stale. */
    @Volatile
    private var current: Any? = null

    /**
     * Starts the update to [release]: [work] downloads and installs, reporting through [UpdateSteps]. It throws
     * [InstallDismissed] when the user refused, and an [IOException] when it failed. Starting over supersedes a run
     * that is still stopping.
     */
    fun start(release: Release, work: suspend UpdateSteps.() -> Unit) {
        val previous = job
        val token = Any()
        current = token
        running.value = release
        state.value = UpdateProgress.Downloading(null)
        job = scope.launch(Dispatchers.IO) {
            previous?.cancelAndJoin()
            val steps = Steps(token)
            try {
                steps.work()
            } catch (stopped: CancellationException) {
                throw stopped
            } catch (dismissed: InstallDismissed) {
                Diagnostics.log(Area.APP, "Update to ${release.version} not authorized: ${dismissed.message}")
                finish(token, UpdateProgress.Idle)
            } catch (failure: IOException) {
                Diagnostics.log(Area.APP, "Update to ${release.version} failed", failure)
                finish(token, UpdateProgress.Failed)
            } catch (failure: SecurityException) {
                Diagnostics.log(Area.APP, "Update to ${release.version} refused by the system", failure)
                finish(token, UpdateProgress.Failed)
            }
        }
    }

    /** Stops the download that is running, and deletes what it had written. Nothing happens once installing. */
    fun cancel() {
        if (state.value !is UpdateProgress.Downloading) return
        current = null
        job?.cancel()
        Diagnostics.log(Area.APP, "Update download cancelled")
        running.value = null
        state.value = UpdateProgress.Idle
    }

    /** Sets the state from the system's answer to an install (the Android result receiver). */
    fun resolve(progress: UpdateProgress) {
        state.value = progress
        if (progress == UpdateProgress.Idle) running.value = null
    }

    private fun finish(token: Any, progress: UpdateProgress) {
        if (current !== token) return
        current = null
        state.value = progress
        if (progress == UpdateProgress.Idle) running.value = null
    }

    /** The reports of one run; each changes the state only while that run is the current one and still in progress. */
    private inner class Steps(private val token: Any) : UpdateSteps {
        override fun downloading(percent: Int?) =
            update(token) { if (it is UpdateProgress.Downloading) UpdateProgress.Downloading(percent) else it }

        override fun installing() = update(token) {
            if (it is UpdateProgress.Downloading) UpdateProgress.Installing else it
        }
    }

    private fun update(token: Any, change: (UpdateProgress) -> UpdateProgress) {
        state.update { if (current === token) change(it) else it }
    }
}
