/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.shouldBe
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import okio.FileSystem
import okio.Path.Companion.toPath

class IosPathsTest {
    private val fs = FileSystem.SYSTEM
    private val base = (FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "mediasync-paths-${Random.nextLong()}").toString()
    private val paths = IosPaths(root = "$base/support", cacheRoot = "$base/caches")

    @BeforeTest
    fun noFoldersYet() {
        fs.deleteRecursively(base.toPath(), mustExist = false)
    }

    @AfterTest
    fun removeTheFolders() {
        fs.deleteRecursively(base.toPath(), mustExist = false)
    }

    @Test
    fun theDatabaseAndSettingsLiveUnderTheSupportFolder() {
        paths.database shouldBe "$base/support/db"
        paths.settingsFile shouldBe "$base/support/settings.preferences_pb"
        paths.identity shouldBe "$base/support/identity"
        paths.diagnostics shouldBe "$base/support/diagnostics"
    }

    @Test
    fun theExportsLiveInTheCacheFolderNotTheSupportFolder() {
        paths.exports shouldBe "$base/caches/photo-exports"
    }

    @Test
    fun ensureCreatesTheFolders() {
        paths.ensure(fs)

        fs.exists("$base/support/db".toPath()).shouldBeTrue()
        fs.exists("$base/support/diagnostics".toPath()).shouldBeTrue()
        fs.exists("$base/caches/photo-exports".toPath()).shouldBeTrue()
    }

    @Test
    fun ensureLeavesTheSettingsFileAlone() {
        paths.ensure(fs)

        fs.exists(paths.settingsFile.toPath()).shouldBeFalse()
    }

    @Test
    fun aSecondEnsureIsHarmless() {
        paths.ensure(fs)

        paths.ensure(fs)

        fs.exists("$base/support/db".toPath()).shouldBeTrue()
    }
}
