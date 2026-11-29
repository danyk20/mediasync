/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
@file:OptIn(ExperimentalForeignApi::class)

package io.github.danyk20.mediasync.platform.ios

import kotlin.math.roundToInt
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSProcessInfo
import platform.Foundation.lowPowerModeEnabled
import platform.Foundation.thermalState
import platform.UIKit.UIDevice
import platform.UIKit.UIDeviceBatteryState

// NSProcessInfoThermalState, as the SDK numbers it (NS_ENUM, counted from 0).
private const val THERMAL_FAIR = 1
private const val THERMAL_SERIOUS = 2
private const val THERMAL_CRITICAL = 3

/** The battery and heat readings from UIKit and NSProcessInfo. Battery monitoring is switched on once, here. */
class AppleBatteryProbe : BatteryProbe {
    private val device = UIDevice.currentDevice.also { it.batteryMonitoringEnabled = true }

    /** `batteryLevel` is -1 while iOS doesn't know it. */
    override fun level(): Int? {
        val level = device.batteryLevel
        return if (level < 0f) null else (level * PERCENT).roundToInt().coerceIn(0, PERCENT.toInt())
    }

    override fun state(): BatteryState = when (device.batteryState) {
        UIDeviceBatteryState.UIDeviceBatteryStateUnplugged -> BatteryState.UNPLUGGED
        UIDeviceBatteryState.UIDeviceBatteryStateCharging -> BatteryState.CHARGING
        UIDeviceBatteryState.UIDeviceBatteryStateFull -> BatteryState.FULL
        else -> BatteryState.UNKNOWN
    }

    override fun thermal(): Thermal = when (NSProcessInfo.processInfo.thermalState.value.toInt()) {
        THERMAL_FAIR -> Thermal.FAIR
        THERMAL_SERIOUS -> Thermal.SERIOUS
        THERMAL_CRITICAL -> Thermal.CRITICAL
        else -> Thermal.NOMINAL
    }

    override fun lowPowerMode(): Boolean = NSProcessInfo.processInfo.lowPowerModeEnabled

    private companion object {
        const val PERCENT = 100f
    }
}
