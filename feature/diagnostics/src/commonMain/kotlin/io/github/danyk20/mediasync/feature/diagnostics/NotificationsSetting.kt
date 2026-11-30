/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.feature.diagnostics

/** Whether a computer shows system notifications (a finished or failed sync, the relay allowance running low). */
interface NotificationsSetting {
    /** The setting as it stands; `null` if this device has no such setting. */
    suspend fun enabled(): Boolean?

    /** Turns it [on] or off, and returns how it stands afterwards. */
    suspend fun set(on: Boolean): Boolean?
}
