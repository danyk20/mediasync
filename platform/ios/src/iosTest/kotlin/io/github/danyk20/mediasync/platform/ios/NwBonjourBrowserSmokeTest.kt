/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import kotlin.test.Test

/** Starting and stopping a browse on the Simulator must not crash; discovery itself is in [NwBonjourLoopbackTest]. */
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
