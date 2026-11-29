/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import kotlin.test.Test
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/**
 * The real path monitor on the Simulator. The Simulator follows the Mac's network and CI runners may be offline, so
 * only the arrival of a first report and idempotent closing are asserted, never the kind of path.
 */
class NwNetworkMonitorTest {
    @Test
    fun aFirstStateArrivesWithinFiveSeconds() {
        val monitor = NwNetworkMonitor()
        try {
            runBlocking { withTimeout(FIVE_SECONDS) { monitor.firstReport.await() } }
        } finally {
            monitor.close()
        }
    }

    @Test
    fun closingTwiceDoesNotThrow() {
        val monitor = NwNetworkMonitor()

        monitor.close()
        monitor.close()
    }

    private companion object {
        const val FIVE_SECONDS = 5_000L
    }
}
