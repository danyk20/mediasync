/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.core.database

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO

/** Opens `mediasync.db` inside [directory] on the bundled SQLite; the caller closes it. */
fun iosDatabase(directory: String): MediaSyncDatabase = Room.databaseBuilder<MediaSyncDatabase>(
    name = "$directory/${MediaSyncDatabase.NAME}",
)
    .setDriver(BundledSQLiteDriver())
    .setQueryCoroutineContext(Dispatchers.IO)
    .build()
