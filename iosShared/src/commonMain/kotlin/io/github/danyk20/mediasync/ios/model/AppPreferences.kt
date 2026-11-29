/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.model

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

    private companion object {
        const val LOCAL_NETWORK_ASKED = "localNetworkAsked"
        const val ON = 1L
        const val OFF = 0L
    }
}
