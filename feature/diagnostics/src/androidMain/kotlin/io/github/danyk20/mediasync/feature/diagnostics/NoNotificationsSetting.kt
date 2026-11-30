/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.feature.diagnostics

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject

/** A phone shows its notifications in the system settings: Settings shows no such row. */
@ContributesBinding(AppScope::class)
@Inject
class NoNotificationsSetting : NotificationsSetting {
    override suspend fun enabled(): Boolean? = null

    override suspend fun set(on: Boolean): Boolean? = null
}
