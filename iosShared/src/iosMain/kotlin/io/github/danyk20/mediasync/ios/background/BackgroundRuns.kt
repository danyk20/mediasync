/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
@file:OptIn(ExperimentalForeignApi::class, ExperimentalAtomicApi::class, ExperimentalNativeApi::class)

package io.github.danyk20.mediasync.ios.background

import io.github.danyk20.mediasync.core.diagnostics.Area
import io.github.danyk20.mediasync.core.diagnostics.Diagnostics
import io.github.danyk20.mediasync.core.diagnostics.FileDiagnosticLog
import io.github.danyk20.mediasync.ios.AppHost
import io.github.danyk20.mediasync.ios.model.AppPreferences
import io.github.danyk20.mediasync.platform.ios.AppleBatteryProbe
import io.github.danyk20.mediasync.platform.ios.BackgroundDeadline
import io.github.danyk20.mediasync.platform.ios.IosDeviceConditions
import io.github.danyk20.mediasync.platform.ios.IosPaths
import io.github.danyk20.mediasync.platform.ios.IosSender
import io.github.danyk20.mediasync.platform.ios.UserDefaultsStore
import io.github.danyk20.mediasync.platform.ios.applicationSupportPath
import io.github.danyk20.mediasync.platform.ios.cachesPath
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.Platform
import kotlin.time.Clock
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toKString
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import okio.FileSystem
import okio.Path.Companion.toPath
import platform.BackgroundTasks.BGTask
import platform.Foundation.NSHomeDirectory
import platform.posix.getenv

/**
 * The background runs of the sync, as iOS starts them. [attach] gives them the sender's sync once it is made; [handle]
 * runs one task; [scheduleAfterBackground] asks for the next run when the app leaves the screen. Each run asks for the
 * next one before it syncs, because iOS can end a task at any time.
 */
internal object BackgroundRuns {
    private var target: BackgroundSyncTarget? = null
    private var runner: BackgroundSyncRunner? = null

    /** The app's diagnostic log: the one file log, for the sync's own entries as well as these. */
    val diagnostics by lazy {
        FileDiagnosticLog(
            FileSystem.SYSTEM,
            IosPaths(applicationSupportPath(), cachesPath()).diagnostics.toPath(),
            Clock.System,
            TimeZone.currentSystemDefault(),
        )
    }

    /** Gives the runs the sender's sync. Called once, when the sender is made. */
    fun attach(sender: IosSender) {
        Diagnostics.install(diagnostics)
        val sync = IosSenderSyncTarget(sender)
        target = sync
        runner = BackgroundSyncRunner(sync, IosDeviceConditions(AppleBatteryProbe()), sender.network)
        runAtLaunchForTests()
    }

    /** iOS starts [task] (a processing or refresh task): runs the sync for it, then tells iOS how it went. */
    fun handle(kind: RequestKind, task: BGTask) {
        val now = nowMillis()
        val onlyWhileCharging = onlyWhileCharging()
        if (manualSyncOnly()) {
            // Manual sync only: iOS started the task anyway, so it ends at once, with no sync and no next request.
            cancelBackgroundRequests()
            diagnostics.log(Area.WORK, "background ${kind.name} skipped: manual sync only")
            task.setTaskCompletedWithSuccess(true)
            return
        }
        // Asked before the sync starts: a task iOS ends early still leaves the next run pending.
        submit(BackgroundPlan.nextRequests(BackgroundResult.INCOMPLETE, now, onlyWhileCharging))
        val sync = target
        val run = runner
        if (sync == null || run == null) {
            diagnostics.log(Area.WORK, "background ${kind.name} started without a sender")
            task.setTaskCompletedWithSuccess(false)
            return
        }
        val expired = AtomicBoolean(false)
        // iOS gives no deadline for a task, so the run sets its own: connections wait no longer than the time left.
        BackgroundDeadline.begin(now + windowMillis(kind))
        task.expirationHandler = {
            expired.store(true)
            BackgroundDeadline.begin(nowMillis())
            sync.cancel()
        }
        AppHost.scope.launch {
            val result = run.run { expired.load() }
            BackgroundDeadline.end()
            diagnostics.log(Area.WORK, "background ${kind.name} ended: $result")
            submit(BackgroundPlan.nextRequests(result, nowMillis(), onlyWhileCharging, manualSyncOnly()))
            task.setTaskCompletedWithSuccess(result != BackgroundResult.FAILED)
        }
    }

    /** The app is leaving the screen: asks for a long background run, unless one is already due sooner. */
    fun scheduleAfterBackground() {
        submit(BackgroundPlan.afterBackground(nowMillis(), onlyWhileCharging(), manualSyncOnly()))
    }

    private fun submit(requests: List<RequestSpec>) {
        requests.forEach { spec ->
            submitBackgroundRequest(backgroundRequest(spec)) { reason ->
                diagnostics.log(Area.SCHEDULE, "iOS refused the ${spec.kind.name} request: $reason")
            }
        }
    }

    private fun onlyWhileCharging(): Boolean = AppPreferences(UserDefaultsStore()).backgroundOnlyWhileCharging

    private fun manualSyncOnly(): Boolean = AppPreferences(UserDefaultsStore()).manualSyncOnly

    private fun nowMillis(): Long = Clock.System.now().toEpochMilliseconds()

    /**
     * How long a run may take, as the app plans it: the refresh task is about 30 s (iOS' figure); a processing task
     * has no published figure, so 2 minutes is assumed, and iOS' expiration ends it earlier when it wants.
     */
    private fun windowMillis(kind: RequestKind): Long = when (kind) {
        RequestKind.REFRESH -> REFRESH_WINDOW_MILLIS
        RequestKind.PROCESSING -> PROCESSING_WINDOW_MILLIS
    }

    private const val REFRESH_WINDOW_MILLIS = 30_000L
    private const val PROCESSING_WINDOW_MILLIS = 120_000L

    /**
     * The launch hook of the end-to-end test, for debug builds only: with the environment variable
     * `MEDIASYNC_BG_TEST=1` it runs the sync once at launch and writes the result (its name) to
     * `Documents/bg-result.txt`.
     */
    private fun runAtLaunchForTests() {
        val asked = getenv("MEDIASYNC_BG_TEST")?.toKString() == "1"
        val run = runner ?: return
        if (!asked || !Platform.isDebugBinary) return
        AppHost.scope.launch {
            val result = run.run { false }
            FileSystem.SYSTEM.write("${NSHomeDirectory()}/Documents/bg-result.txt".toPath()) {
                writeUtf8(result.name)
            }
        }
    }
}
