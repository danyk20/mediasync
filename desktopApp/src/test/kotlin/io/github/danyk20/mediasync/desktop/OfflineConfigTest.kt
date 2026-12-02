/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import java.nio.file.Files
import java.nio.file.Path
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** `mediasync config` with no copy running: it runs on its own, and not at all while the instance lock is held. */
class OfflineConfigTest {
    @TempDir
    lateinit var directory: Path

    @Test
    fun aSettingSetWithNoCopyRunningIsWritten() {
        val paths = AppPaths(directory.resolve("data"), isolated = true)

        runConfigOffline(paths, ConfigRequest.Set("role", "receiver")).shouldBeInstanceOf<ConfigResult.Done>()

        // A second graph on the same settings file would be a second DataStore in this JVM, which is refused: the
        // settings file is written, and the next start of the copy reads it.
        Files.size(paths.settings) shouldBeGreaterThan 0L
    }

    @Test
    fun withTheInstanceLockHeldElsewhereItIsNotRun() {
        val paths = AppPaths(directory.resolve("data"), isolated = true)
        val lock = InstanceLock.tryAcquire(paths.controlLock)!!
        try {
            runConfigOffline(paths, ConfigRequest.Set("role", "sender")).shouldBeNull()
        } finally {
            lock.close()
        }
        // Nothing was written: the settings file does not exist yet.
        Files.exists(paths.settings) shouldBe false
    }

    @Test
    fun aRejectedRequestIsAnswerNotAFailure() {
        val paths = AppPaths(directory.resolve("data"), isolated = true)
        runConfigOffline(paths, ConfigRequest.Set("bogus", "x")) shouldBe
            ConfigResult.Rejected(
                "Unknown setting: bogus. Settings: role, backup-folder, schedule, start-at-login, " +
                    "photo-details, sending-order, manual-only",
            )
    }
}
