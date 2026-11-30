/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg

/**
 * The registry of this user (`HKEY_CURRENT_USER`) that MediaSync writes: the start-at-login value and the URL scheme.
 * Values are written as they are, with no command line in between, so a path with spaces needs no quoting. A fake in
 * tests; [Advapi32Registry] is the real one.
 */
interface WindowsRegistry {
    /** Sets the string [name] of [key] to [value] (`""` is the default value), creating [key] and its parents. */
    fun setString(key: String, name: String, value: String)

    /** Whether the value [name] exists under [key]. */
    fun hasValue(key: String, name: String): Boolean

    /** Deletes the value [name] under [key]; nothing to do when it is not there. */
    fun deleteValue(key: String, name: String)
}

/** The real registry, through Advapi32 (JNA). */
class Advapi32Registry : WindowsRegistry {
    override fun setString(key: String, name: String, value: String) {
        createKeys(key)
        Advapi32Util.registrySetStringValue(WinReg.HKEY_CURRENT_USER, key, name, value)
    }

    override fun hasValue(key: String, name: String): Boolean =
        Advapi32Util.registryValueExists(WinReg.HKEY_CURRENT_USER, key, name)

    override fun deleteValue(key: String, name: String) {
        if (hasValue(key, name)) Advapi32Util.registryDeleteValue(WinReg.HKEY_CURRENT_USER, key, name)
    }

    /** Creates each part of [key] that is missing, from the top down. */
    private fun createKeys(key: String) {
        var parent = ""
        key.split('\\').forEach { segment ->
            Advapi32Util.registryCreateKey(WinReg.HKEY_CURRENT_USER, parent, segment)
            parent = if (parent.isEmpty()) segment else "$parent\\$segment"
        }
    }
}
