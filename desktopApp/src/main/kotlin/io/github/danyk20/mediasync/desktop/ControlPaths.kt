/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import java.nio.charset.StandardCharsets
import java.nio.file.Path
import java.nio.file.Paths
import java.security.MessageDigest

/**
 * Where the control socket is. Unix socket paths are short (about 100 bytes), so a data folder with a long path
 * gets its socket in the temporary folder instead, under a name from a hash of the data folder.
 * The app and the command line
 * compute the same path from the same folder, with no file to look up.
 */
object ControlPaths {
    const val SOCKET_NAME = "control.sock"
    private const val MAX_SOCKET_BYTES = 100
    private const val HASH_CHARS = 12
    private const val FALLBACK_FOLDER = "mediasync-"

    fun socketFor(root: Path, tempDir: Path = defaultTempDir()): Path {
        val direct = root.resolve(SOCKET_NAME)
        if (direct.toString().toByteArray(StandardCharsets.UTF_8).size <= MAX_SOCKET_BYTES) return direct
        return tempDir.resolve("$FALLBACK_FOLDER${hash(root)}").resolve(SOCKET_NAME)
    }

    /** The temporary folder: `/tmp` on macOS and Linux, the user's temporary folder on Windows. */
    fun defaultTempDir(os: String = System.getProperty("os.name").orEmpty()): Path =
        if ("win" in os.lowercase()) Paths.get(System.getProperty("java.io.tmpdir")) else Paths.get("/tmp")

    private fun hash(root: Path): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(root.toString().toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(HASH_CHARS)
    }
}
