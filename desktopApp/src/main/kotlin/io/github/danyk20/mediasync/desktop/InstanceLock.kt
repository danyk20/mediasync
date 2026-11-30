/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption

/**
 * The right to be the one running copy of MediaSync for a data folder, held while this process lives. The operating
 * system drops it when the process ends, even after a crash, so there is no stale lock to clean up.
 */
class InstanceLock private constructor(private val channel: FileChannel, private val lock: FileLock) : AutoCloseable {
    override fun close() {
        // Closing the channel releases the lock too; nothing useful is left to do if either step fails.
        runCatching { lock.release() }
        runCatching { channel.close() }
    }

    companion object {
        /** The lock on [file], or `null` when another copy (or another holder in this process) has it. */
        fun tryAcquire(file: Path): InstanceLock? = try {
            Files.createDirectories(file.parent)
            val channel = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE)
            acquire(channel)
        } catch (_: IOException) {
            null
        }

        private fun acquire(channel: FileChannel): InstanceLock? {
            val lock = try {
                channel.tryLock()
            } catch (_: OverlappingFileLockException) {
                null
            } catch (_: IOException) {
                null
            }
            if (lock == null) {
                runCatching { channel.close() }
                return null
            }
            return InstanceLock(channel, lock)
        }
    }
}
