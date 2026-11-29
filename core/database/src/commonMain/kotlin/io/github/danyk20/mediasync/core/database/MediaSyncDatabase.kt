/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.core.database

import androidx.room.AutoMigration
import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor

@ConstructedBy(MediaSyncDatabaseConstructor::class)
@Database(
    entities = [
        PeerEntity::class,
        SentItemEntity::class,
        ReceivedItemEntity::class,
        PartialTransferEntity::class,
        MediaFingerprintEntity::class,
        ConnectorAccountEntity::class,
        BackupReceiptEntity::class,
        LeftOutItemEntity::class,
    ],
    version = 7,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2), // peers.schedule
        AutoMigration(from = 2, to = 3), // peers.turboKey
        AutoMigration(from = 3, to = 4), // connector_accounts, backup_receipts
        AutoMigration(from = 4, to = 5), // peers.pairSecret, peers.rendezvousUrl
        AutoMigration(from = 5, to = 6), // left_out_items
        AutoMigration(from = 6, to = 7), // peers.wifiAddresses
    ],
)
abstract class MediaSyncDatabase : RoomDatabase() {
    abstract fun peerDao(): PeerDao

    abstract fun sentItemDao(): SentItemDao

    abstract fun receivedItemDao(): ReceivedItemDao

    abstract fun partialTransferDao(): PartialTransferDao

    abstract fun mediaFingerprintDao(): MediaFingerprintDao

    abstract fun backupDao(): BackupDao

    abstract fun leftOutItemDao(): LeftOutItemDao

    companion object {
        const val NAME = "mediasync.db"
    }
}

/** Room generates the per-platform implementation of this constructor; Kotlin/Native needs it to build the database. */
@Suppress("KotlinNoActualForExpect")
expect object MediaSyncDatabaseConstructor : RoomDatabaseConstructor<MediaSyncDatabase> {
    override fun initialize(): MediaSyncDatabase
}
