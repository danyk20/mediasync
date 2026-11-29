/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.core.database

import io.kotest.matchers.shouldBe
import kotlin.random.Random
import kotlin.test.Test
import kotlinx.coroutines.test.runTest
import okio.FileSystem

/** The database on iPhone and the Simulator: it opens in a fresh folder, stores a peer and reads it back. */
class IosDatabaseTest {

    @Test
    fun peersRoundTripThroughTheBundledDriver() = runTest {
        val directory = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "mediasync-${Random.nextLong()}"
        FileSystem.SYSTEM.createDirectories(directory)
        val database = iosDatabase(directory.toString())
        try {
            database.peerDao().upsert(PeerEntity("ab", "iPhone", "PRODUCER", 1))

            database.peerDao().get("ab")?.name shouldBe "iPhone"
            database.peerDao().get("cd") shouldBe null
        } finally {
            database.close()
        }
    }
}
