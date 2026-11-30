/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import dev.zacsweers.metro.createGraphFactory
import kotlinx.coroutines.runBlocking

/**
 * Runs a `config` request while no MediaSync runs. Holds the instance lock for the whole run, so no copy can start on
 * the same settings meanwhile (the settings file must have one process at a time). Returns `null` when the lock is
 * held: a copy is starting or running, and the request goes to it instead.
 */
fun runConfigOffline(paths: AppPaths, request: ConfigRequest): ConfigResult? {
    val lock = InstanceLock.tryAcquire(paths.controlLock) ?: return null
    return try {
        val graph = createGraphFactory<DesktopGraph.Factory>().create(paths)
        try {
            runBlocking {
                DesktopConfig(graph.settings, graph.folders, graph.startAtLogin).run(request)
            }
        } finally {
            AppShutdown(graph.shutdownSteps()).run()
        }
    } finally {
        lock.close()
    }
}
