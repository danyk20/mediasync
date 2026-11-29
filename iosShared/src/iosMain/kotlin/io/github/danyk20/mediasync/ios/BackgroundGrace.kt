/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios

import platform.UIKit.UIApplication
import platform.UIKit.UIBackgroundTaskIdentifier
import platform.UIKit.UIBackgroundTaskInvalid

/**
 * The short grace period iOS gives an app that goes to the background: a sync that is running can finish its current
 * file in it. [end] is called when the grace is no longer needed, or when iOS ends it (the expiration handler).
 */
internal object BackgroundGrace {
    private const val TASK_NAME = "MediaSync sync"

    private var task: UIBackgroundTaskIdentifier = UIBackgroundTaskInvalid

    /** Asks iOS for the grace period; a second call while one is running changes nothing. */
    fun begin() {
        if (task != UIBackgroundTaskInvalid) return
        task = UIApplication.sharedApplication.beginBackgroundTaskWithName(TASK_NAME) { end() }
    }

    /** Gives the grace period back to iOS. Safe to call when none is running. */
    fun end() {
        val id = task
        if (id == UIBackgroundTaskInvalid) return
        task = UIBackgroundTaskInvalid
        UIApplication.sharedApplication.endBackgroundTask(id)
    }
}
