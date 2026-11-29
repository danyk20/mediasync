/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import io.github.danyk20.mediasync.sync.android.PauseReason

/** The thermal state iOS reports (`ProcessInfo.thermalState`). */
enum class Thermal { NOMINAL, FAIR, SERIOUS, CRITICAL }

/** The battery state iOS reports (`UIDevice.batteryState`); [UNKNOWN] on the Simulator. */
enum class BatteryState { UNKNOWN, UNPLUGGED, CHARGING, FULL }

/** Below this, background work waits, even while charging (docs/PLAN.md §10.5, as on Android). */
const val MIN_BATTERY_PERCENT = 20

/** Below this, unplugged, Turbo transfer warns that it uses more power (as on Android). */
const val TURBO_WARNING_PERCENT = 30

/** A battery iOS can't read counts as full, as on Android. */
const val UNKNOWN_BATTERY_PERCENT = 100

/**
 * Why background work should wait, from the thermal state and the battery level ([batteryPercent], `null` when
 * unknown). Serious or critical heat is [PauseReason.HOT]; a battery below [MIN_BATTERY_PERCENT] is
 * [PauseReason.LOW_BATTERY].
 */
fun pauseReasonOf(thermal: Thermal, batteryPercent: Int?): PauseReason? = when {
    thermal == Thermal.SERIOUS || thermal == Thermal.CRITICAL -> PauseReason.HOT
    (batteryPercent ?: UNKNOWN_BATTERY_PERCENT) < MIN_BATTERY_PERCENT -> PauseReason.LOW_BATTERY
    else -> null
}

/** Whether Turbo transfer should warn: unplugged and below [TURBO_WARNING_PERCENT]. */
fun lowForTurboOf(state: BatteryState, batteryPercent: Int?): Boolean =
    state == BatteryState.UNPLUGGED && (batteryPercent ?: UNKNOWN_BATTERY_PERCENT) < TURBO_WARNING_PERCENT
