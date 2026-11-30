/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

/** A registry kept in memory, keyed by (key, value name), so tests never touch the real registry. */
class FakeWindowsRegistry : WindowsRegistry {
    val values = mutableMapOf<Pair<String, String>, String>()

    override fun setString(key: String, name: String, value: String) {
        values[key to name] = value
    }

    override fun hasValue(key: String, name: String): Boolean = (key to name) in values

    override fun deleteValue(key: String, name: String) {
        values.remove(key to name)
    }
}
