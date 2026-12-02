/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.model

import io.github.danyk20.mediasync.platform.ios.PhotoAccess

/** How long after a sync starts the next one waits: opening the app again at once does not start another. */
const val FOREGROUND_SYNC_DEBOUNCE_MILLIS = 60_000L

/**
 * Whether the app starts a sync when it comes to the foreground: the iPhone is paired, the "sync on open" setting is
 * on, the network allows a sync (Wi-Fi, not Low Data Mode), the photo library may be read, and the last start was at
 * least [FOREGROUND_SYNC_DEBOUNCE_MILLIS] ago ([lastStartMillis] is `null` when none has started). With [manualOnly]
 * (manual sync only) it never starts one.
 */
@Suppress("LongParameterList") // One input per condition of the rule: a plain list reads best.
fun shouldSyncOnForeground(
    paired: Boolean,
    settingOn: Boolean,
    wifiOk: Boolean,
    access: PhotoAccess,
    lastStartMillis: Long?,
    nowMillis: Long,
    manualOnly: Boolean = false,
): Boolean {
    if (manualOnly) return false
    if (!paired || !settingOn || !wifiOk) return false
    if (access != PhotoAccess.FULL && access != PhotoAccess.LIMITED) return false
    return lastStartMillis == null || nowMillis - lastStartMillis >= FOREGROUND_SYNC_DEBOUNCE_MILLIS
}
