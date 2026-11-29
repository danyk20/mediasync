/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A [NetworkMonitor] whose path the test sets by hand. */
class FakeNetworkMonitor(initial: NetworkState = OFFLINE) : NetworkMonitor {
    private val mutable = MutableStateFlow(initial)
    override val state: StateFlow<NetworkState> = mutable.asStateFlow()

    fun set(next: NetworkState) {
        mutable.value = next
    }

    companion object {
        val OFFLINE =
            NetworkState(satisfied = false, onWifi = false, onCellular = false, expensive = false, constrained = false)
    }
}
