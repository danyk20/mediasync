/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import okio.FileSystem
import okio.Path.Companion.toPath

/**
 * Where the iPhone keeps its files: [root] is the app's Application Support folder (kept and backed up), [cacheRoot]
 * its Caches folder (which the system may clear). Paths are strings, as the iOS database takes its folder as one.
 */
class IosPaths(val root: String, val cacheRoot: String) {
    /** The Room database (`iosDatabase`). */
    val database: String = "$root/db"

    /** The DataStore settings file. */
    val settingsFile: String = "$root/settings.preferences_pb"

    /** The device identity, kept by the identity store in transport:lan-apple. */
    val identity: String = "$root/identity"

    /** The diagnostic log folder. */
    val diagnostics: String = "$root/diagnostics"

    /** Photos copied out of the library for sending; deleted once they are sent or withdrawn. */
    val exports: String = "$cacheRoot/photo-exports"

    /** Creates the folders (the settings and identity files are created by their owners). Harmless to call twice. */
    fun ensure(fs: FileSystem) {
        listOf(root, database, diagnostics, exports).forEach { fs.createDirectories(it.toPath()) }
    }
}
