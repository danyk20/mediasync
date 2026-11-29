/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import platform.Foundation.NSNumber
import platform.Foundation.NSUserDefaults

/** [KeyValueStore] over the app's standard NSUserDefaults. */
class UserDefaultsStore(private val defaults: NSUserDefaults = NSUserDefaults.standardUserDefaults) : KeyValueStore {
    override fun getLong(key: String): Long? = (defaults.objectForKey(key) as? NSNumber)?.longLongValue

    override fun putLong(key: String, value: Long) = defaults.setObject(NSNumber(longLong = value), key)

    override fun getString(key: String): String? = defaults.stringForKey(key)

    override fun putString(key: String, value: String) = defaults.setObject(value, key)

    override fun remove(key: String) = defaults.removeObjectForKey(key)
}
