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
 * gets its socket in a private folder under a temporary one instead. That folder's name holds the user name and a hash
 * of the data folder, so the app and the command line compute the same path without a file to look up. The folder is
 * checked before use (see `ControlFolder`): another user cannot have made it.
 */
object ControlPaths {
    const val SOCKET_NAME = "control.sock"
    private const val MAX_SOCKET_BYTES = 100
    private const val HASH_CHARS = 12
    private const val MAX_USER_CHARS = 32
    private const val FALLBACK_PREFIX = "mediasync-"

    fun socketFor(
        root: Path,
        tempDir: Path = defaultTempDir(),
        user: String = System.getProperty("user.name").orEmpty(),
    ): Path {
        val direct = root.resolve(SOCKET_NAME)
        if (direct.toString().toByteArray(StandardCharsets.UTF_8).size <= MAX_SOCKET_BYTES) return direct
        return tempDir.resolve(fallbackFolderName(root, user)).resolve(SOCKET_NAME)
    }

    /** `mediasync-<user>-<hash of the data folder>`: the user name made of ASCII letters, digits, `-` and `_` only. */
    fun fallbackFolderName(root: Path, user: String): String {
        val safeUser = user.filter { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' || it == '_' }
            .take(MAX_USER_CHARS)
            .ifEmpty { "user" }
        return "$FALLBACK_PREFIX$safeUser-${hash(root)}"
    }

    /**
     * The temporary folder for the fallback: the runtime folder of the session on Linux when there is one (private to
     * the user already), else `/tmp`; the user's temporary folder on Windows.
     */
    fun defaultTempDir(
        os: String = System.getProperty("os.name").orEmpty(),
        runtimeDir: String? = System.getenv("XDG_RUNTIME_DIR"),
    ): Path {
        val name = os.lowercase()
        return when {
            "win" in name -> Paths.get(System.getProperty("java.io.tmpdir"))
            ("linux" in name || "nix" in name) && !runtimeDir.isNullOrBlank() -> Paths.get(runtimeDir)
            else -> Paths.get("/tmp")
        }
    }

    private fun hash(root: Path): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(root.toString().toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(HASH_CHARS)
    }
}
