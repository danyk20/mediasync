/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import java.io.IOException
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.attribute.PosixFilePermissions

/**
 * The folder that holds the control socket when it is not in the data folder. A folder in a shared temporary folder
 * is only used when it is what this user made: a real directory (no symbolic link), owned by the same user as the data
 * folder, with mode exactly 0700. Anything else is refused, and the command line is off.
 */
internal object ControlFolder {
    private val OWNER_ONLY = PosixFilePermissions.fromString("rwx------")
    private const val UID = "unix:uid"

    /**
     * Makes [folder] if it is missing, atomically with mode 0700, then says whether it is private to the owner of
     * [dataFolder]. An existing folder is never repaired: it is accepted only if it already is private.
     */
    fun prepare(folder: Path, dataFolder: Path): Boolean = try {
        if (!Files.exists(folder, LinkOption.NOFOLLOW_LINKS)) {
            if (posix()) {
                Files.createDirectory(folder, java.nio.file.attribute.PosixFilePermissions.asFileAttribute(OWNER_ONLY))
            } else {
                Files.createDirectory(folder)
            }
        }
        isPrivate(folder, dataFolder)
    } catch (_: IOException) {
        false
    }

    /** Whether [folder] is a real directory, private to the owner of [dataFolder], as [prepare] requires. */
    fun isPrivate(folder: Path, dataFolder: Path): Boolean {
        if (!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)) return false
        if (!posix()) return true
        return try {
            Files.getPosixFilePermissions(folder, LinkOption.NOFOLLOW_LINKS) == setOf(
                PosixFilePermission.OWNER_READ,
                PosixFilePermission.OWNER_WRITE,
                PosixFilePermission.OWNER_EXECUTE,
            ) && owner(folder) == owner(dataFolder)
        } catch (_: IOException) {
            false
        } catch (_: UnsupportedOperationException) {
            false
        }
    }

    private fun owner(path: Path): Any? = Files.getAttribute(path, UID)

    private fun posix(): Boolean = "posix" in FileSystems.getDefault().supportedFileAttributeViews()
}
