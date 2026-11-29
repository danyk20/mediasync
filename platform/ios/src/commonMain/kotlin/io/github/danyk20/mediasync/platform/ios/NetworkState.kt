/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import kotlinx.coroutines.flow.StateFlow

/**
 * What the network path looks like right now, as the Apple path monitor reports it.
 *
 * [onWifi] counts wired Ethernet too (a local network). [constrained] is Low Data Mode, which iOS reports as a
 * constrained path. [expensive] is cellular or a personal hotspot: reported, but the sync gate does not read it.
 */
data class NetworkState(
    val satisfied: Boolean,
    val onWifi: Boolean,
    val onCellular: Boolean,
    val expensive: Boolean,
    val constrained: Boolean,
)

/** Watches the network path. The iPhone only sends over the local network, so [syncAllowed] gates every sync. */
interface NetworkMonitor {
    /** The latest path. Starts unsatisfied until the first report arrives. */
    val state: StateFlow<NetworkState>

    /**
     * Whether a sync may run now: the path is usable, it is Wi-Fi (or wired), and Low Data Mode is off.
     * Cellular and constrained paths are refused.
     */
    fun syncAllowed(): Boolean = state.value.let { it.satisfied && it.onWifi && !it.constrained }
}
