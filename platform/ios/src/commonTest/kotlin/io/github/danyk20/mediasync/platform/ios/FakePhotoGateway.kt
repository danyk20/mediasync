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

    override fun assets(): List<PhotoAsset> = assets.toList()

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
