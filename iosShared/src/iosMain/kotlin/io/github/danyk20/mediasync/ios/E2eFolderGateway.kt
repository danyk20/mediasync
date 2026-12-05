/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios

import io.github.danyk20.mediasync.platform.ios.PhotoAccess
import io.github.danyk20.mediasync.platform.ios.PhotoAlbum
import io.github.danyk20.mediasync.platform.ios.PhotoAsset
import io.github.danyk20.mediasync.platform.ios.PhotoGateway
import io.github.danyk20.mediasync.platform.ios.PhotoQuery
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import okio.FileSystem
import okio.Path

/**
 * The photos of the end-to-end test (scripts/ios-e2e.sh): the JPEG files of [folder], as a photo library that is always
 * readable. The simulator's `simctl privacy grant photos` only gives add-only access since iOS 26, and nothing can tap
 * the permission prompt in a script, so the test reads its fixtures from the app's own folder instead of PhotoKit.
 * Used only by debug builds, only when the test asks for it ([E2eHook]).
 */
internal class E2eFolderGateway(private val folder: Path, private val fileSystem: FileSystem = FileSystem.SYSTEM) :
    PhotoGateway {
    override fun access(): PhotoAccess = PhotoAccess.FULL

    // The fixtures are always sent whole: the end-to-end test never sets a filter, so the query is not applied.
    override fun assets(query: PhotoQuery): List<PhotoAsset> = fileSystem.list(folder)
        .filter { it.name.endsWith(".jpg") }
        .sortedBy { it.name }
        .mapIndexed { index, path ->
            PhotoAsset(
                localId = path.name,
                fileName = path.name,
                mimeType = "image/jpeg",
                byteCount = fileSystem.metadata(path).size,
                createdAtMillis = BASE_MILLIS + index * DAY_MILLIS,
                utcOffsetMinutes = 0,
                modifiedAtMillis = BASE_MILLIS + index * DAY_MILLIS,
                favorite = false,
                album = null,
                video = false,
                availableLocally = true,
            )
        }

    override fun albums(): List<PhotoAlbum> = emptyList()

    override fun assetsById(ids: Set<String>): List<PhotoAsset> =
        assets(PhotoQuery.Everything).filter { it.localId in ids }

    override fun stream(localId: String, sink: (ByteArray, Int) -> Unit) {
        fileSystem.read(folder / localId) {
            val buffer = ByteArray(CHUNK)
            while (true) {
                val count = read(buffer)
                if (count < 0) break
                sink(buffer, count)
            }
        }
    }

    override fun export(localId: String, path: Path) = fileSystem.copy(folder / localId, path)

    override fun changes(): Flow<Unit> = emptyFlow()

    private companion object {
        const val BASE_MILLIS = 1_700_000_000_000L
        const val DAY_MILLIS = 86_400_000L
        const val CHUNK = 64 * 1024
    }
}
