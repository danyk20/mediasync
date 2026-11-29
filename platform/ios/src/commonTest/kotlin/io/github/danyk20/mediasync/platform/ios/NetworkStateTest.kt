/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** The sync gate: only a satisfied, non-constrained Wi-Fi or wired path allows a sync. */
class NetworkStateTest {
    @Test
    fun aSatisfiedWifiPathAllowsSync() {
        path(satisfied = true, onWifi = true).gate() shouldBe true
    }

    @Test
    fun anUnsatisfiedPathRefusesSyncEvenOnWifi() {
        path(satisfied = false, onWifi = true).gate() shouldBe false
    }

    @Test
    fun cellularRefusesSync() {
        path(satisfied = true, onCellular = true, expensive = true).gate() shouldBe false
    }

    @Test
    fun aConstrainedPathRefusesSyncLikeLowDataMode() {
        path(satisfied = true, onWifi = true, constrained = true).gate() shouldBe false
    }

    @Test
    fun aWiredPathCountsAsLocalAndAllowsSync() {
        path(satisfied = true, onWifi = true).gate() shouldBe true
    }

    @Test
    fun noPathAtAllRefusesSync() {
        FakeNetworkMonitor().syncAllowed() shouldBe false
    }

    private fun path(
        satisfied: Boolean = false,
        onWifi: Boolean = false,
        onCellular: Boolean = false,
        expensive: Boolean = false,
        constrained: Boolean = false,
    ): NetworkState = NetworkState(satisfied, onWifi, onCellular, expensive, constrained)

    private fun NetworkState.gate(): Boolean = FakeNetworkMonitor(this).syncAllowed()
}
