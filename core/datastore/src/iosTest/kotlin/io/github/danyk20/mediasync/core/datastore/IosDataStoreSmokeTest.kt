/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.core.datastore

import io.github.danyk20.mediasync.core.model.DeviceRole
import io.kotest.matchers.shouldBe
import kotlin.random.Random
import kotlin.test.Test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okio.FileSystem

/** The settings store on iPhone and the Simulator: one setting written through the common factory and read back. */
class IosDataStoreSmokeTest {

    @Test
    fun aSettingRoundTripsThroughTheStore() = runTest {
        val directory = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "mediasync-${Random.nextLong()}"
        FileSystem.SYSTEM.createDirectories(directory)
        val repository = DataStoreSettingsRepository(
            createSettingsDataStore(scope = backgroundScope) { directory / "settings.preferences_pb" },
        )

        repository.setRole(DeviceRole.CONSUMER)

        repository.role.first() shouldBe DeviceRole.CONSUMER
    }
}
