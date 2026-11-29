/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
@file:OptIn(ExperimentalForeignApi::class, ExperimentalAtomicApi::class)

package io.github.danyk20.mediasync.platform.ios

import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okio.Closeable
import platform.Network.nw_interface_type_cellular
import platform.Network.nw_interface_type_wifi
import platform.Network.nw_interface_type_wired
import platform.Network.nw_path_get_status
import platform.Network.nw_path_is_constrained
import platform.Network.nw_path_is_expensive
import platform.Network.nw_path_monitor_cancel
import platform.Network.nw_path_monitor_create
import platform.Network.nw_path_monitor_set_queue
import platform.Network.nw_path_monitor_set_update_handler
import platform.Network.nw_path_monitor_start
import platform.Network.nw_path_status_satisfied
import platform.Network.nw_path_t
import platform.Network.nw_path_uses_interface_type
import platform.darwin.dispatch_queue_create

/**
 * The [NetworkMonitor] over Network.framework's path monitor. Its updates arrive on a private serial queue (never a
 * default global queue) and are written to [state].
 *
 * Call [close] when the sender stops: it cancels the monitor, and a second call does nothing.
 */
class NwNetworkMonitor :
    NetworkMonitor,
    Closeable {
    private val mutable = MutableStateFlow(UNKNOWN)
    override val state: StateFlow<NetworkState> = mutable.asStateFlow()

    /** Completed with the first path Network.framework reports. Tests wait on it; the sender does not need it. */
    internal val firstReport = CompletableDeferred<NetworkState>()

    private val monitor = nw_path_monitor_create()
    private val cancelled = AtomicBoolean(false)

    init {
        nw_path_monitor_set_queue(monitor, dispatch_queue_create("mediasync.net", null))
        nw_path_monitor_set_update_handler(monitor) { path ->
            if (path != null) {
                val next = path.toNetworkState()
                mutable.value = next
                firstReport.complete(next)
            }
        }
        nw_path_monitor_start(monitor)
    }

    override fun close() {
        if (cancelled.compareAndSet(expectedValue = false, newValue = true)) nw_path_monitor_cancel(monitor)
    }

    private fun nw_path_t.toNetworkState(): NetworkState = NetworkState(
        satisfied = nw_path_get_status(this) == nw_path_status_satisfied,
        onWifi = nw_path_uses_interface_type(this, nw_interface_type_wifi) ||
            nw_path_uses_interface_type(this, nw_interface_type_wired),
        onCellular = nw_path_uses_interface_type(this, nw_interface_type_cellular),
        expensive = nw_path_is_expensive(this),
        constrained = nw_path_is_constrained(this),
    )

    private companion object {
        val UNKNOWN =
            NetworkState(satisfied = false, onWifi = false, onCellular = false, expensive = false, constrained = false)
    }
}
