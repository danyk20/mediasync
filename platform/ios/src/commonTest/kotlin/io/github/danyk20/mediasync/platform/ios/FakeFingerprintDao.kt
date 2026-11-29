/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import io.github.danyk20.mediasync.core.database.MediaFingerprintDao
import io.github.danyk20.mediasync.core.database.MediaFingerprintEntity

/** The fingerprint table in memory: what the source stored, by key. */
class FakeFingerprintDao : MediaFingerprintDao {
    val rows = mutableMapOf<String, MediaFingerprintEntity>()

    override suspend fun get(uri: String): MediaFingerprintEntity? = rows[uri]

    override suspend fun upsert(entry: MediaFingerprintEntity) {
        rows[entry.mediaStoreUri] = entry
    }
}
