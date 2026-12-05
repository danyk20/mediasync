/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import kotlinx.coroutines.flow.Flow
import okio.Path

/**
 * The photo library as [PhotoKitMediaSource] needs it. The real one is backed by PhotoKit (iosMain); tests use a fake.
 * Every call except [changes] blocks the calling thread.
 */
interface PhotoGateway {
    fun access(): PhotoAccess

    /**
     * Asks the user for access once (the first time) and returns what they give; it returns at once when they chose
     * before. Suspends while the system asks. The default only reads the access, for a library that cannot ask.
     */
    suspend fun requestAccess(): PhotoAccess = access()

    /** The photos and videos [query] selects, originals only (an edit is not an original). */
    fun assets(query: PhotoQuery = PhotoQuery.Everything): List<PhotoAsset>

    /**
     * The photos and videos with these local ids, whatever a [PhotoQuery] would leave out; originals only. An id that
     * is no longer in the library is absent from the result. Same access check as [assets].
     */
    fun assetsById(ids: Set<String>): List<PhotoAsset>

    /** The user's albums (not the smart albums), by title. Same access check as [assets]. */
    fun albums(): List<PhotoAlbum>

    /** One sequential pass over the original, no copy on disk. [sink] gets each chunk and its valid byte count. */
    fun stream(localId: String, sink: (ByteArray, Int) -> Unit)

    /** Copies the original to [path]. No network: an original that is only in iCloud fails. */
    fun export(localId: String, path: Path)

    /** Emits when the library changes; the consumer debounces. */
    fun changes(): Flow<Unit>
}
