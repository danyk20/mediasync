/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import io.github.danyk20.mediasync.sync.android.DeviceConditions
import io.github.danyk20.mediasync.sync.android.PauseReason

/** What the phone reports about its battery and heat, read through this (the Apple adapter lives in iosMain). */
interface BatteryProbe {
    /** The charge in percent, or `null` while iOS doesn't know it (the Simulator). */
    fun level(): Int?

    fun state(): BatteryState

    fun thermal(): Thermal

    /** Whether the user turned on Low Power Mode. */
    fun lowPowerMode(): Boolean
}

/**
 * The iPhone's [DeviceConditions]. iOS reports a held charge (optimized charging) as charging, so there is no
 * "charging held" state to report: [chargingHeld] stays false.
 *
 * Low Power Mode is the user's own switch for saving battery. Unplugged, it pauses background work as a low battery
 * does (reported as [PauseReason.LOW_BATTERY]); plugged in, it changes nothing.
 */
class IosDeviceConditions(private val probe: BatteryProbe) : DeviceConditions {
    override fun pauseReason(): PauseReason? {
        pauseReasonOf(probe.thermal(), probe.level())?.let { return it }
        return if (probe.lowPowerMode() && !pluggedIn()) PauseReason.LOW_BATTERY else null
    }

    override fun lowForTurbo(): Boolean = lowForTurboOf(probe.state(), probe.level())

    /** An unknown state counts as plugged in, as an unknown battery does on Android. */
    override fun pluggedIn(): Boolean = probe.state() != BatteryState.UNPLUGGED
}
