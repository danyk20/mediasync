/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import okio.FileSystem
import okio.IOException
import okio.Path

/** A library held in memory: [contents] gives each local id's original bytes. Counts what the source asked for. */
class FakePhotoGateway(
    var access: PhotoAccess = PhotoAccess.FULL,
    val assets: MutableList<PhotoAsset> = mutableListOf(),
    val contents: MutableMap<String, ByteArray> = mutableMapOf(),
) : PhotoGateway {
    var streams = 0
    var exports = 0

    /** When set, an export writes half of the original and then fails, like a copy cut short. */
    var failExports = false

    /** The chunk size [stream] hands out. */
    var chunkSize = 64 * 1024

    override fun access(): PhotoAccess = access

    /** The albums [albums] lists; their members are set through each asset's [PhotoAsset.albumIds]. */
    var albums: List<PhotoAlbum> = emptyList()

    /** Filters [assets] by [query] the way PhotoKit's fetch does: album membership, screenshots, then the dates. */
    override fun assets(query: PhotoQuery): List<PhotoAsset> = assets.filter { query.matches(it) }

    override fun albums(): List<PhotoAlbum> = albums

    /** The photos in [assets] with these ids, whatever a query would leave out. */
    override fun assetsById(ids: Set<String>): List<PhotoAsset> = assets.filter { it.localId in ids }

    override fun stream(localId: String, sink: (ByteArray, Int) -> Unit) {
        streams++
        val bytes = contents.getValue(localId)
        var offset = 0
        while (offset < bytes.size) {
            val n = minOf(chunkSize, bytes.size - offset)
            sink(bytes.copyOfRange(offset, offset + n), n)
            offset += n
        }
    }

    override fun export(localId: String, path: Path) {
        exports++
        val bytes = contents.getValue(localId)
        val written = if (failExports) bytes.copyOf(bytes.size / 2) else bytes
        FileSystem.SYSTEM.write(path) { write(written) }
        if (failExports) throw IOException("The copy was cut short")
    }

    override fun changes(): Flow<Unit> = emptyFlow()

    /** A photo with no creation date falls outside any date bound, as it does in the PhotoKit predicate. */
    private fun PhotoQuery.matches(asset: PhotoAsset): Boolean {
        val chosen = albumIds
        val taken = asset.createdAtMillis
        val inAlbum = chosen == null || asset.albumIds.any { it in chosen }
        val notScreenshot = !excludeScreenshots || !asset.screenshot
        val afterFrom = fromMillis == null || (taken != null && taken >= fromMillis)
        val beforeUntil = untilMillis == null || (taken != null && taken < untilMillis)
        return inAlbum && notScreenshot && afterFrom && beforeUntil
    }
}

/** An original that is on the phone, with the given bytes and no optional details. */
fun localPhoto(
    id: String,
    bytes: ByteArray,
    modifiedAtMillis: Long? = 1_000L,
    video: Boolean = false,
    availableLocally: Boolean = true,
) = PhotoAsset(
    localId = id,
    fileName = "$id.${if (video) "mov" else "jpg"}",
    mimeType = if (video) "video/quicktime" else "image/jpeg",
    byteCount = bytes.size.toLong(),
    createdAtMillis = 500_000L,
    utcOffsetMinutes = 120,
    modifiedAtMillis = modifiedAtMillis,
    favorite = false,
    album = "Holiday",
    video = video,
    availableLocally = availableLocally,
)
