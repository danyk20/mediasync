/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.model

import io.github.danyk20.mediasync.platform.ios.IosDeviceName
import io.github.danyk20.mediasync.platform.ios.KeyValueStore

/**
 * The app's own settings, kept in the [store] (NSUserDefaults on the iPhone): the things the sync settings repository
 * does not hold. Flags are stored as 1 and 0.
 */
class AppPreferences(private val store: KeyValueStore) {
    /** Whether the Local Network question was asked already, by the first-run card's *Find receivers*. */
    var localNetworkAsked: Boolean
        get() = store.getLong(LOCAL_NETWORK_ASKED) == ON
        set(value) = store.putLong(LOCAL_NETWORK_ASKED, if (value) ON else OFF)

    /** The name the user gave this iPhone for the receiving device, or `null` for the default name. */
    var deviceName: String?
        get() = store.getString(DEVICE_NAME)
        set(value) {
            if (value == null) store.remove(DEVICE_NAME) else store.putString(DEVICE_NAME, value)
        }

    /** Whether a sync starts when the app opens; on until the user turns it off. */
    var syncOnOpen: Boolean
        get() = store.getLong(SYNC_ON_OPEN)?.let { it == ON } ?: true
        set(value) = store.putLong(SYNC_ON_OPEN, if (value) ON else OFF)

    private companion object {
        const val LOCAL_NETWORK_ASKED = "localNetworkAsked"
        const val DEVICE_NAME = IosDeviceName.OVERRIDE_KEY
        const val SYNC_ON_OPEN = "syncOnOpen"
        const val ON = 1L
        const val OFF = 0L
    }
}
