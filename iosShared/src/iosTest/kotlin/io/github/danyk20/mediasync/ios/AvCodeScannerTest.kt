/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios

import kotlin.test.Test
import kotlin.test.assertFalse

/** The Simulator has no camera: the scanner must say so without crashing (the real camera is checked by hand). */
class AvCodeScannerTest {
    @Test
    fun theSimulatorReportsNoCameraWithoutCrashing() {
        assertFalse(AvCodeScanner.hasCamera())
        AvCodeScanner.access()
    }
}
