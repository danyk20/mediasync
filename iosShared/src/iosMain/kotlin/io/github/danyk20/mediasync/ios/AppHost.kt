/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios

import io.github.danyk20.mediasync.ios.background.BackgroundRuns
import io.github.danyk20.mediasync.ios.model.AppModel
import io.github.danyk20.mediasync.platform.ios.IosInternetBridge
import io.github.danyk20.mediasync.platform.ios.IosSender
import io.github.danyk20.mediasync.platform.ios.createIosSender
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * The app's one scope, shared by the sender and the screens: it lives as long as the process, as iOS never ends the app
 * in a way that would need it cancelled (the database is safe without a termination hook). It also holds the model the
 * lifecycle calls reach.
 */
object AppHost {
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var model: AppModel? = null

    /** Keeps the [model] the lifecycle calls go to; the entry point calls it once. */
    internal fun attach(model: AppModel) {
        this.model = model
    }

    /** The app came to the foreground (Swift: the scene became active). */
    fun onForeground() {
        model?.onForeground()
    }

    /**
     * The app went to the background (Swift: the scene left active). A running sync gets a short grace period to finish
     * its current file; the grace ends when no sync is running any more, or when iOS ends it.
     */
    fun onBackground() {
        BackgroundRuns.scheduleAfterBackground()
        val current = model ?: return
        current.onLeaveForeground()
        BackgroundGrace.begin()
        scope.launch {
            current.awaitSyncIdle()
            BackgroundGrace.end()
        }
    }
}

/**
 * Builds the iPhone's sender for the Swift shell, over the app's [AppHost.scope]. Throws when the sender cannot be
 * made (the database cannot open): the shell then shows the message instead of starting. Swift cannot pass
 * [createIosSender]'s test parameters, so it calls this. [internetBridge] is the Swift side of internet sync; without
 * it, the sender never sends over the internet.
 */
@Throws(Throwable::class)
fun createAppSender(internetBridge: IosInternetBridge?): IosSender = (
    E2eHook.gatewayIfRequested()?.let {
        createIosSender(AppHost.scope, gateway = it, internetBridge = internetBridge)
    } ?: createIosSender(AppHost.scope, internetBridge = internetBridge)
    ).also {
    BackgroundRuns.attach(it)
    E2eHook.runIfRequested(it)
}
