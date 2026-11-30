/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.transport.webrtc.desktop

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class WebRtcNativeTest {

    // The native library loads on every OS the CI runs on: this is the check that the classifier is right.
    @Test
    fun theNativeLibraryLoadsOnThisComputer() {
        // The failure is the message: on Linux it names the system library that is missing.
        WebRtcNative.failure?.toString() shouldBe null
    }
}
