/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath

/** The iPhone's sender builds in a fresh folder with a fake library, and closes cleanly. No PhotoKit access. */
class IosSenderFactoryTest {

    @Test
    fun theSenderBuildsInATempFolderAndClosesCleanly() {
        val root = tempRoot()
        val gateway = FakePhotoGateway()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val paths = pathsIn(root)
            val sender = createIosSender(scope, paths, gateway)
            assertTrue(FileSystem.SYSTEM.exists(paths.exports.toPath()))
            assertEquals(0, gateway.streams)
            assertEquals(0, gateway.exports)
            sender.close()
        } finally {
            scope.cancel()
            FileSystem.SYSTEM.deleteRecursively(root, mustExist = false)
        }
    }

    @Test
    fun leftoverExportsOfAnEarlierRunAreRemovedAtStart() {
        val root = tempRoot()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val paths = pathsIn(root)
            FileSystem.SYSTEM.createDirectories(paths.exports.toPath())
            val leftover = paths.exports.toPath() / "leftover.part"
            FileSystem.SYSTEM.write(leftover) { writeUtf8("killed run") }

            createIosSender(scope, paths, FakePhotoGateway()).close()

            assertFalse(FileSystem.SYSTEM.exists(leftover))
        } finally {
            scope.cancel()
            FileSystem.SYSTEM.deleteRecursively(root, mustExist = false)
        }
    }

    private fun tempRoot(): Path = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "mediasync-11g-${Random.nextLong()}"

    private fun pathsIn(root: Path) = IosPaths(root.toString(), (root / "caches").toString())
}
