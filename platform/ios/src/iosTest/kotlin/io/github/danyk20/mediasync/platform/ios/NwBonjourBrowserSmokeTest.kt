/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import kotlin.test.Test

/**
 * The real browser on the Simulator, as a smoke test only: starting and stopping a browse must not crash. It does not
 * assert that a service is found. An in-process loopback listener was tried and found the service, but its resolve
 * did not complete, so the loopback discovery check is deferred (see the PR description).
 */
class NwBonjourBrowserSmokeTest {
    @Test
    fun browsingStartsAndStopsWithoutCrashing() {
        val handle = NwBonjourBrowser().browse(SERVICE_TYPE) { _, _ -> }

        handle.close()
    }

    @Test
    fun closingTheBrowseTwiceDoesNotThrow() {
        val handle = NwBonjourBrowser().browse(SERVICE_TYPE) { _, _ -> }

        handle.close()
        handle.close()
    }

    private companion object {
        const val SERVICE_TYPE = "_mediasync._tcp"
    }
}
