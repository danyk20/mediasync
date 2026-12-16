/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.feature.diagnostics

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

/**
 * The in-app updater of the Android app. Until it can install (step 3 of docs/adr/0011), the screen offers the download
 * page only. One instance for the whole process, so a running download survives leaving Settings.
 */
@ContributesTo(AppScope::class)
@BindingContainer
object AndroidUpdaterModule {
    @Provides
    @SingleIn(AppScope::class)
    fun provideAppUpdater(): AppUpdater = LinkOnlyUpdater()
}
