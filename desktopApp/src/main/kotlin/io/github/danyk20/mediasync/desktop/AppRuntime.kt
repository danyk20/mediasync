/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.core.diagnostics.Area
import io.github.danyk20.mediasync.core.diagnostics.DiagnosticLog
import io.github.danyk20.mediasync.core.diagnostics.Diagnostics
import io.github.danyk20.mediasync.core.diagnostics.logCrashes
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The system property that says this copy runs without a window (set by `--headless`, read by the identity). */
const val HEADLESS_PROPERTY = "mediasync.headless"

/**
 * What runs for the whole life of the app, with or without a window: diagnostics, the log's size limit, the stored
 * role and the background work. The window path and the headless path both start it; [stop] quits it once, whoever
 * asks first (the command line, a signal, the window).
 *
 * [server] (the command line's socket) closes first at quit, [lock] (the one running copy) last.
 */
class AppRuntime(
    val graph: DesktopGraph,
    private val scope: CoroutineScope,
    server: AutoCloseable,
    lock: AutoCloseable,
    /** Whether the `mediasync://` links are registered: a window copy only, nothing to click on a server. */
    private val withLinks: Boolean,
) {
    val shutdown = AppShutdown(listOf({ server.close() }) + graph.shutdownSteps(scope) + listOf({ lock.close() }))
    private val stopped = AtomicBoolean(false)

    /** [echoLog]: the log lines are printed too, for a headless copy (its standard output is kept by the service). */
    fun start(echoLog: Boolean = false) {
        Diagnostics.install(if (echoLog) echoing(graph.diagnosticLog) else graph.diagnosticLog)
        Diagnostics.logCrashes(graph.diagnosticLog::flush)
        println("MediaSync ${AppVersion.current}: data in ${graph.paths.root}")
        // Keeps the diagnostic log to the size chosen in Settings, from start-up on (a smaller size drops the oldest).
        scope.launch { graph.settings.diagnosticsLogBytes.collect(graph.diagnosticLog::limitTo) }
        // Starts the part of the stored role, now or once the user chooses one.
        scope.launch { graph.roles.run(scope) }
        startBackgroundWork(graph, scope, withLinks)
    }

    /** Quits: runs the [shutdown] steps, once. */
    fun stop() {
        if (stopped.compareAndSet(false, true)) shutdown.run()
    }

    private fun echoing(log: DiagnosticLog): DiagnosticLog = DiagnosticLog { area, message ->
        log.log(area, message)
        println("MediaSync ${area.label}: $message")
    }
}

/**
 * What runs for the life of the app, off the UI thread: the start-at-login entry, the last receive, and (with a window)
 * the `mediasync://` registration of this computer.
 */
private fun startBackgroundWork(graph: DesktopGraph, scope: CoroutineScope, withLinks: Boolean) {
    scope.launch(Dispatchers.IO) { runCatching { graph.startAtLogin.refreshEntry() } }
    scope.launch(Dispatchers.IO) { graph.lastReceive.keep(graph.receiver.state.map { it.lastSession }) }
    if (!withLinks) return
    graph.launcher.path()?.let { program ->
        scope.launch(Dispatchers.IO) {
            runCatching { graph.urlScheme.register(program) }
                .onFailure { Diagnostics.log(Area.APP, "The mediasync:// links are not registered: ${it.message}") }
        }
    }
}
