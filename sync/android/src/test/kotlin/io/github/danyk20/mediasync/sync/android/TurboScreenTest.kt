/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.sync.android

import io.kotest.matchers.shouldBe
import org.junit.Test

/** When a receiving phone asks to bring MediaSync on screen for a Turbo link (docs/PLAN.md §8.3). */
class TurboScreenTest {
    @Test
    fun beforeAndroid13InTheBackgroundTheTapToStartNotificationIsAsked() {
        screenAction(sdk = 30, inForeground = false) shouldBe ScreenAction.SHOW
    }

    @Test
    fun onScreenAlreadyOrFromAndroid13NothingIsShown() {
        screenAction(sdk = 32, inForeground = true) shouldBe ScreenAction.NOTHING
        screenAction(sdk = 33, inForeground = false) shouldBe ScreenAction.NOTHING
        screenAction(sdk = 36, inForeground = false) shouldBe ScreenAction.NOTHING
    }
}
