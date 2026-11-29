/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
#ifndef MEDIASYNC_POWER_H
#define MEDIASYNC_POWER_H

#include <Foundation/Foundation.h>

/**
 * NSProcessInfo.thermalState for Kotlin/Native. The Kotlin binding of the SDK does not export this property (it is
 * declared in a category), so the shim reads it and passes on a plain number: NSProcessInfoThermalState, 0 to 3.
 */
static inline long ms_thermal_state(void) {
    return (long)[NSProcessInfo processInfo].thermalState;
}

/** NSProcessInfo.lowPowerModeEnabled as 1 or 0, for the same reason. */
static inline int ms_low_power_mode(void) {
    return [NSProcessInfo processInfo].lowPowerModeEnabled ? 1 : 0;
}

#endif
