/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package io.github.danyk20.mediasync.ios.background

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.BackgroundTasks.BGAppRefreshTaskRequest
import platform.BackgroundTasks.BGProcessingTaskRequest
import platform.BackgroundTasks.BGTaskRequest
import platform.BackgroundTasks.BGTaskScheduler
import platform.Foundation.NSDate
import platform.Foundation.NSError

/** The identifier of the long background run, which Info.plist lists in `BGTaskSchedulerPermittedIdentifiers`. */
const val PROCESSING_TASK_ID = "io.github.danyk20.mediasync.ios.sync"

/** The identifier of the short background run (about 30 s), listed in Info.plist as well. */
const val REFRESH_TASK_ID = "io.github.danyk20.mediasync.ios.refresh"

/** NSDate counts seconds from 2001-01-01, the Unix epoch is 978307200 s earlier. */
internal const val UNIX_TO_REFERENCE_SECONDS = 978_307_200.0

private const val MILLIS_PER_SECOND = 1_000.0

/**
 * The iOS request for [spec]. A processing request takes the network and power conditions; a refresh request has no
 * conditions of its own, so the sync's Wi-Fi check is the one that applies to it.
 */
fun backgroundRequest(spec: RequestSpec): BGTaskRequest {
    val seconds = spec.earliestBeginMillis / MILLIS_PER_SECOND - UNIX_TO_REFERENCE_SECONDS
    val earliest = NSDate(timeIntervalSinceReferenceDate = seconds)
    return when (spec.kind) {
        RequestKind.PROCESSING -> BGProcessingTaskRequest(PROCESSING_TASK_ID).apply {
            requiresNetworkConnectivity = spec.needsNetwork
            requiresExternalPower = spec.needsPower
            earliestBeginDate = earliest
        }

        RequestKind.REFRESH -> BGAppRefreshTaskRequest(REFRESH_TASK_ID).apply {
            earliestBeginDate = earliest
        }
    }
}

/**
 * Registers the handlers of both tasks with iOS, which must happen before the app finishes launching: the Swift shell
 * calls this from its App init, after the sender is made. [BackgroundRuns.handle] runs each task.
 */
fun registerBackgroundTasks() {
    val scheduler = BGTaskScheduler.sharedScheduler
    scheduler.registerForTaskWithIdentifier(PROCESSING_TASK_ID, usingQueue = null) { task ->
        task?.let { BackgroundRuns.handle(RequestKind.PROCESSING, it) }
    }
    scheduler.registerForTaskWithIdentifier(REFRESH_TASK_ID, usingQueue = null) { task ->
        task?.let { BackgroundRuns.handle(RequestKind.REFRESH, it) }
    }
}

/** Cancels the requests iOS still holds for this app: a manual-only iPhone runs none. */
fun cancelBackgroundRequests() {
    BGTaskScheduler.sharedScheduler.cancelAllTaskRequests()
}

/**
 * Submits [request] to iOS. A new request replaces the pending one of the same identifier. iOS refuses some requests
 * (too many, or an identifier that is not listed), and [onRefused] gets the reason.
 */
fun submitBackgroundRequest(request: BGTaskRequest, onRefused: (String) -> Unit) {
    memScoped {
        val error = alloc<ObjCObjectVar<NSError?>>()
        val accepted = BGTaskScheduler.sharedScheduler.submitTaskRequest(request, error.ptr)
        if (!accepted) onRefused(error.value?.localizedDescription ?: "unknown reason")
    }
}
