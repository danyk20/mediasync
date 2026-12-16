/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn

/**
 * Quits the running app the way its window's Quit does (docs/adr/0011-in-app-updates.md). An update quits this copy
 * through it, so the copy shuts down cleanly before its helper replaces the app. The window sets [quit] once it exists.
 */
@SingleIn(AppScope::class)
@Inject
class AppExit {
    var quit: () -> Unit = {}
}
