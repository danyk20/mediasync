/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import io.github.danyk20.mediasync.sync.android.PauseReason
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class IosDeviceConditionsTest {
    private val probe = FakeBatteryProbe()
    private val conditions = IosDeviceConditions(probe)

    @Test
    fun anUnknownBatteryStateCountsAsPluggedIn() {
        probe.state = BatteryState.UNKNOWN

        conditions.pluggedIn() shouldBe true
    }

    @Test
    fun anUnpluggedPhoneIsNotPluggedIn() {
        probe.state = BatteryState.UNPLUGGED

        conditions.pluggedIn() shouldBe false
    }

    @Test
    fun aChargingOrFullPhoneIsPluggedIn() {
        probe.state = BatteryState.CHARGING
        conditions.pluggedIn() shouldBe true

        probe.state = BatteryState.FULL
        conditions.pluggedIn() shouldBe true
    }

    @Test
    fun iOsNeverReportsAHeldCharge() {
        probe.state = BatteryState.UNPLUGGED

        conditions.chargingHeld() shouldBe false
    }

    @Test
    fun lowPowerModeUnpluggedPausesAsLowBattery() {
        probe.state = BatteryState.UNPLUGGED
        probe.lowPower = true

        conditions.pauseReason() shouldBe PauseReason.LOW_BATTERY
    }

    @Test
    fun lowPowerModeWhilePluggedInDoesNotPause() {
        probe.state = BatteryState.CHARGING
        probe.lowPower = true

        conditions.pauseReason() shouldBe null
    }

    @Test
    fun heatPausesEvenWithAFullBatteryAndNoLowPowerMode() {
        probe.thermal = Thermal.SERIOUS
        probe.level = 100

        conditions.pauseReason() shouldBe PauseReason.HOT
    }

    @Test
    fun aLowBatteryPausesWhileCharging() {
        probe.state = BatteryState.CHARGING
        probe.level = MIN_BATTERY_PERCENT - 1

        conditions.pauseReason() shouldBe PauseReason.LOW_BATTERY
    }

    @Test
    fun turboWarnsOnlyWhenUnplugged() {
        probe.level = TURBO_WARNING_PERCENT - 1
        probe.state = BatteryState.UNPLUGGED
        conditions.lowForTurbo() shouldBe true

        probe.state = BatteryState.CHARGING
        conditions.lowForTurbo() shouldBe false
    }

    private class FakeBatteryProbe : BatteryProbe {
        var level: Int? = 100
        var state = BatteryState.UNKNOWN
        var thermal = Thermal.NOMINAL
        var lowPower = false

        override fun level(): Int? = level

        override fun state(): BatteryState = state

        override fun thermal(): Thermal = thermal

        override fun lowPowerMode(): Boolean = lowPower
    }
}
