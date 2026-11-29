/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.background

import io.github.danyk20.mediasync.platform.ios.NetworkMonitor
import io.github.danyk20.mediasync.platform.ios.PhotoAccess
import io.github.danyk20.mediasync.sync.android.DeviceConditions
import io.github.danyk20.mediasync.sync.android.ProducerState

/**
 * How one background run ended. [NOT_PAIRED], [NO_ACCESS] and [NO_WIFI] stop before any photo is read; [DONE] means the
 * sync ran to its end, [INCOMPLETE] that it was stopped (time ran out, the phone got hot or low) with more to send,
 * and [FAILED] that it could not run.
 */
enum class BackgroundResult { NOT_PAIRED, NO_ACCESS, NO_WIFI, DONE, INCOMPLETE, FAILED }

/** The sending side of a background run: the paired receiver, the photo library and the sync itself. */
interface BackgroundSyncTarget {
    /** Whether a receiving phone is paired. */
    fun isPaired(): Boolean

    /** The photo library's access now. */
    suspend fun photoAccess(): PhotoAccess

    /**
     * Syncs now, or joins the sync running, and returns the state it ended in. The sync stops after its current file
     * when [pauseWhen] is true.
     */
    suspend fun syncAndWait(pauseWhen: () -> Boolean): ProducerState

    /** Stops a running sync after its current file. */
    fun cancel()
}

/**
 * One background run of the sync, as iOS gives it time: it checks the things that stop a sync before it reads a photo
 * (paired, photo access, Wi-Fi), then syncs until the sync ends or [run]'s `expired` says the time is up, or the phone
 * gets hot or low on battery ([DeviceConditions.pauseReason]).
 */
class BackgroundSyncRunner(
    private val sync: BackgroundSyncTarget,
    private val conditions: DeviceConditions,
    private val network: NetworkMonitor,
) {
    /** Runs the sync once; `expired` is asked while the sync runs and returns true once iOS wants the run to end. */
    suspend fun run(expired: () -> Boolean): BackgroundResult {
        if (!sync.isPaired()) return BackgroundResult.NOT_PAIRED
        if (!sync.photoAccess().allowsReading()) return BackgroundResult.NO_ACCESS
        if (!network.syncAllowed()) return BackgroundResult.NO_WIFI
        val state = sync.syncAndWait(pauseWhen = { expired() || conditions.pauseReason() != null })
        return when (state) {
            // A run that was stopped says so in its result: it has more to send, so the next run should come sooner.
            is ProducerState.Idle ->
                if (state.lastResult?.cancelled == false) BackgroundResult.DONE else BackgroundResult.INCOMPLETE

            else -> BackgroundResult.FAILED
        }
    }

    private fun PhotoAccess.allowsReading(): Boolean = this == PhotoAccess.FULL || this == PhotoAccess.LIMITED
}
