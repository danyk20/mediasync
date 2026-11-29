/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import io.github.danyk20.mediasync.core.model.DeviceId

/**
 * The name the iPhone shows to the receiving device: the name the user gave it in settings, or "iPhone-" and the first
 * four hex characters of the device id (decision D4). The device's own name (UIDevice) is not used: it is often
 * personal, and it is not unique.
 */
object IosDeviceName {
    /** The settings key of the user's name, in the app's [KeyValueStore]. */
    const val OVERRIDE_KEY = "deviceName"

    private const val PREFIX = "iPhone-"
    private const val SUFFIX_LENGTH = 4

    /** The name when the user has not set one. */
    fun default(id: DeviceId): String = PREFIX + id.hex.take(SUFFIX_LENGTH)

    /** The name in use now: the stored override when it is not blank, otherwise [default]. */
    fun resolve(store: KeyValueStore, id: DeviceId): String =
        store.getString(OVERRIDE_KEY)?.trim()?.takeIf { it.isNotEmpty() } ?: default(id)
}
