/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.model

import io.github.danyk20.mediasync.platform.ios.PhotoAccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch

/**
 * How long the photo library must stay quiet before a change starts a sync: one import is many change callbacks.
 */
const val LIBRARY_CHANGE_DEBOUNCE_MILLIS = 2_000L

/**
 * Whether a change of the photo library starts a sync while the app is open: the app is in the [inForeground], the
 * iPhone is paired, the "sync on open" setting is on, the network allows a sync, and photo access is granted. Unlike
 * the foreground start there is no minimum time since the last start: a sync already running is joined, not doubled.
 * With [manualOnly] (manual sync only) a change starts no sync.
 */
@Suppress("LongParameterList") // One input per condition of the rule: a plain list reads best.
fun shouldSyncOnLibraryChange(
    paired: Boolean,
    settingOn: Boolean,
    wifiOk: Boolean,
    access: PhotoAccess,
    inForeground: Boolean,
    manualOnly: Boolean = false,
): Boolean {
    val allowed = paired && settingOn && wifiOk && inForeground && !manualOnly
    if (!allowed) return false
    return access == PhotoAccess.FULL || access == PhotoAccess.LIMITED
}

/**
 * Starts [sync] when the library [changes], once the changes have been quiet for [LIBRARY_CHANGE_DEBOUNCE_MILLIS], if
 * [shouldSync] says so at that time. [start] begins watching and [stop] ends it.
 */
@OptIn(FlowPreview::class) // debounce is still marked preview; it is the plain tool for a burst of library changes.
class LibraryChangeSync(
    private val changes: Flow<Unit>,
    private val scope: CoroutineScope,
    private val shouldSync: () -> Boolean,
    private val sync: () -> Unit,
) {
    private var job: Job? = null

    /** Watches the library from now on; a second call restarts the watch. */
    fun start() {
        job?.cancel()
        job = scope.launch {
            changes.debounce(LIBRARY_CHANGE_DEBOUNCE_MILLIS).collect {
                if (shouldSync()) sync()
            }
        }
    }

    /** Stops watching: later changes start nothing. */
    fun stop() {
        job?.cancel()
        job = null
    }
}
