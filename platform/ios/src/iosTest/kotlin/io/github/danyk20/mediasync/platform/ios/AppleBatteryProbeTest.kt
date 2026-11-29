/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import io.kotest.matchers.ints.shouldBeInRange
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** A smoke test on the Simulator: the readings are valid, whatever the Simulator reports. */
class AppleBatteryProbeTest {
    private val probe = AppleBatteryProbe()

    @Test
    fun theBatteryLevelIsUnknownOrAPercentage() {
        probe.level()?.let { it shouldBeInRange 0..100 }
    }

    @Test
    fun theBatteryStateIsOneOfTheKnownStates() {
        probe.state().shouldNotBeNull()
    }

    @Test
    fun theThermalStateIsOneOfTheKnownStates() {
        probe.thermal().shouldNotBeNull()
    }

    @Test
    fun theConditionsCanBeReadWithoutCrashing() {
        val conditions = IosDeviceConditions(probe)

        conditions.pauseReason()
        conditions.lowForTurbo()
        conditions.pluggedIn() shouldBe (probe.state() != BatteryState.UNPLUGGED)
    }

    @Test
    fun theApplicationSupportFolderIsAbsolute() {
        applicationSupportPath().startsWith("/") shouldBe true
    }
}
