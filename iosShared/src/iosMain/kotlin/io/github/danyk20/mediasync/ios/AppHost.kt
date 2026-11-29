/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios

import io.github.danyk20.mediasync.platform.ios.IosSender
import io.github.danyk20.mediasync.platform.ios.createIosSender
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * The app's one scope, shared by the sender and the screens: it lives as long as the process, as iOS never ends the app
 * in a way that would need it cancelled (the database is safe without a termination hook).
 */
object AppHost {
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
}

/**
 * Builds the iPhone's sender for the Swift shell, over the app's [AppHost.scope]. Throws when the sender cannot be
 * made (the database cannot open): the shell then shows the message instead of starting. Swift cannot pass
 * [createIosSender]'s test parameters, so it calls this.
 */
@Throws(Throwable::class)
fun createAppSender(): IosSender = createIosSender(AppHost.scope)
