/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import io.github.danyk20.mediasync.sync.android.PauseReason
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class DeviceConditionsMathTest {

    @Test
    fun seriousAndCriticalHeatPauseAsHot() {
        pauseReasonOf(Thermal.SERIOUS, 90) shouldBe PauseReason.HOT
        pauseReasonOf(Thermal.CRITICAL, 90) shouldBe PauseReason.HOT
    }

    @Test
    fun nominalAndFairHeatDoNotPause() {
        pauseReasonOf(Thermal.NOMINAL, 90) shouldBe null
        pauseReasonOf(Thermal.FAIR, 90) shouldBe null
    }

    @Test
    fun aBatteryBelowTwentyPercentPausesAsLow() {
        pauseReasonOf(Thermal.NOMINAL, MIN_BATTERY_PERCENT - 1) shouldBe PauseReason.LOW_BATTERY
    }

    @Test
    fun aBatteryOfExactlyTwentyPercentDoesNotPause() {
        pauseReasonOf(Thermal.NOMINAL, MIN_BATTERY_PERCENT) shouldBe null
    }

    @Test
    fun anUnknownBatteryCountsAsFullAndDoesNotPause() {
        pauseReasonOf(Thermal.NOMINAL, null) shouldBe null
    }

    @Test
    fun heatWinsOverALowBattery() {
        pauseReasonOf(Thermal.SERIOUS, 5) shouldBe PauseReason.HOT
    }

    @Test
    fun turboWarnsUnpluggedBelowThirtyPercent() {
        lowForTurboOf(BatteryState.UNPLUGGED, TURBO_WARNING_PERCENT - 1) shouldBe true
    }

    @Test
    fun turboDoesNotWarnAtThirtyPercentOrAbove() {
        lowForTurboOf(BatteryState.UNPLUGGED, TURBO_WARNING_PERCENT) shouldBe false
    }

    @Test
    fun turboDoesNotWarnWhilePluggedIn() {
        lowForTurboOf(BatteryState.CHARGING, 5) shouldBe false
        lowForTurboOf(BatteryState.FULL, 5) shouldBe false
    }

    @Test
    fun turboDoesNotWarnForAnUnknownBattery() {
        lowForTurboOf(BatteryState.UNPLUGGED, null) shouldBe false
        lowForTurboOf(BatteryState.UNKNOWN, 5) shouldBe false
    }
}
