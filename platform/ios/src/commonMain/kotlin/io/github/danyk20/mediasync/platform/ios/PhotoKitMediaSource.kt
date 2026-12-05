/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import io.github.danyk20.mediasync.core.database.MediaFingerprintDao
import io.github.danyk20.mediasync.core.database.MediaFingerprintEntity
import io.github.danyk20.mediasync.core.util.Lock
import io.github.danyk20.mediasync.sync.engine.Fingerprints
import io.github.danyk20.mediasync.sync.engine.MediaDescriptor
import io.github.danyk20.mediasync.sync.engine.MediaMeta
import io.github.danyk20.mediasync.sync.engine.MediaSource
import io.github.danyk20.mediasync.sync.engine.RangeReader
import io.github.danyk20.mediasync.sync.engine.SourceItem
import okio.ByteString
import okio.ByteString.Companion.decodeHex
import okio.ByteString.Companion.encodeUtf8
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Source

/**
 * The iPhone's photos and videos, read through a [PhotoGateway] (PhotoKit on the device). The iOS counterpart of
 * [io.github.danyk20.mediasync.platform.desktop.FolderMediaSource] and the Android `MediaStoreSource`:
 *
 * - **What counts:** the originals that are on the phone. An original that is only in iCloud is left out and counted
 *   in [skippedInCloud] (decision D2). A Live Photo is its still image only (D3).
 * - **Identity:** the [Fingerprints] of the content, read once by streaming and kept in [fingerprints] until the
 *   file's size or modification time changes (the same rule as the Android source).
 * - **Sending:** PhotoKit cannot hand over a file path, so the original is copied to [exportDir] first and the copy is
 *   served for [open] and [openRanges]. The copy is deleted when the consumer confirms or withdraws the item. A copy
 *   is written under a `.part` name and renamed when complete, so a half-copied file is never served.
 */
class PhotoKitMediaSource(
    private val gateway: PhotoGateway,
    private val fingerprints: MediaFingerprintDao,
    private val exportDir: Path,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
    /** Which photos to list, read at each [items] call so a change in settings applies to the next sync. */
    private val query: () -> PhotoQuery = { PhotoQuery.Everything },
    /** The photos the user chose to send now. They are listed first, ahead of the filtered library. */
    private val shared: SharedAssets,
) : MediaSource {

    /** How many iCloud-only originals the last [items] call left out, for the UI to show. */
    var skippedInCloud: Int = 0
        private set

    /** Guards [idLocks]. */
    private val registry = Lock()

    /** One lock per exported photo: an export and a delete of the same photo never overlap. Guarded by [registry]. */
    private val idLocks = mutableMapOf<String, Lock>()

    /** At most one video is copied out at a time (decision D7): videos can be several gigabytes. */
    private val videoExports = Lock()

    override fun items(): List<SourceItem> {
        val access = gateway.access()
        if (access == PhotoAccess.DENIED || access == PhotoAccess.NOT_DETERMINED) throw PhotoAccessDenied()
        val queued = shared.all()
        val queuedSet = queued.toSet()
        val queuedById = gateway.assetsById(queuedSet).associateBy { it.localId }
        // A queued photo that is no longer in the library cannot be sent: it leaves the queue rather than wait a week.
        shared.remove(queued.filter { it !in queuedById })
        val queuedAssets = queued.mapNotNull { queuedById[it] }
        val libraryAssets = gateway.assets(query()).filter { it.localId !in queuedSet }
        val assets = queuedAssets + libraryAssets
        val local = assets.filter { it.availableLocally }
        skippedInCloud = assets.size - local.size
        return local.map { asset -> itemOf(asset).copy(shared = asset.localId in queuedSet) }
    }

    override fun open(item: SourceItem): Source = fileSystem.source(ensureExported(item))

    override fun openRanges(item: SourceItem): RangeReader {
        val handle = fileSystem.openReadOnly(ensureExported(item))
        return object : RangeReader {
            override fun read(offset: Long, byteCount: Int): ByteArray {
                val bytes = ByteArray(byteCount)
                var done = 0
                while (done < byteCount) {
                    val n = handle.read(offset + done, bytes, done, byteCount - done)
                    if (n == -1) throw IOException("The exported photo is shorter than it was")
                    done += n
                }
                return bytes
            }

            override fun close() = handle.close()
        }
    }

    override fun confirmed(item: SourceItem) = finished(item)

    override fun withdrawn(item: SourceItem) = finished(item)

    /** The item is done for this queue: its copy goes, and a queued photo leaves the queue so it is not sent again. */
    private fun finished(item: SourceItem) {
        discard(item)
        if (item.shared) shared.remove(listOf(item.key))
    }

    /**
     * Removes the exports of earlier runs, except those of [keepIds]. Called once at start, before anything is sent,
     * because an export left by a run that was killed would otherwise sit in the caches folder for good.
     */
    fun staleExports(keepIds: Set<String>) {
        if (fileSystem.metadataOrNull(exportDir) == null) return
        val keep = keepIds.flatMap { id -> exportName(id).let { listOf(it, "$it.part") } }.toSet()
        fileSystem.list(exportDir)
            .filter { it.name !in keep }
            .forEach { fileSystem.delete(it, mustExist = false) }
    }

    private fun itemOf(asset: PhotoAsset): SourceItem {
        val key = PhotoKey.of(asset.localId)
        val cached = blocking { fingerprints.get(key) }?.takeIf { it.isFor(asset) }
        val (fingerprint, size) = if (cached != null) {
            cached.fingerprint.decodeHex() to cached.byteCount
        } else {
            fingerprintOf(asset)
        }
        val descriptor = MediaDescriptor(
            fingerprint = fingerprint,
            size = size,
            mimeType = asset.mimeType,
            displayName = asset.fileName,
            meta = MediaMeta(
                capturedAtMillis = asset.createdAtMillis,
                utcOffsetMinutes = asset.utcOffsetMinutes,
                album = asset.album,
                favorite = asset.favorite,
                modifiedAtMillis = asset.modifiedAtMillis,
            ),
        )
        return SourceItem(asset.localId, descriptor)
    }

    /** The cache entry was written for this file, as it is now. */
    private fun MediaFingerprintEntity.isFor(asset: PhotoAsset): Boolean =
        original && mediaStoreSize == (asset.byteCount ?: UNKNOWN) &&
            modifiedAtMillis == (asset.modifiedAtMillis ?: UNKNOWN)

    /** Reads the whole original once, keeping only the samples, and remembers the result. */
    private fun fingerprintOf(asset: PhotoAsset): Pair<ByteString, Long> {
        val sampler = HeadTailSampler()
        gateway.stream(asset.localId, sampler::accept)
        val size = sampler.total
        val fingerprint = Fingerprints.of(size, sampler.reader())
        blocking {
            fingerprints.upsert(
                MediaFingerprintEntity(
                    mediaStoreUri = PhotoKey.of(asset.localId),
                    mediaStoreSize = asset.byteCount ?: UNKNOWN,
                    modifiedAtMillis = asset.modifiedAtMillis ?: UNKNOWN,
                    byteCount = size,
                    original = true,
                    fingerprint = fingerprint.hex(),
                ),
            )
        }
        return fingerprint to size
    }

    /** The exported copy of [item], made now unless one of the right size is already there. */
    private fun ensureExported(item: SourceItem): Path {
        val path = exportPath(item.key)
        return lockFor(item.key).withLock {
            if (sizeOf(path) != item.descriptor.size) export(item, path)
            path
        }
    }

    private fun export(item: SourceItem, path: Path) {
        val part = exportDir / "${path.name}.part"
        fileSystem.createDirectories(exportDir)
        fileSystem.delete(part, mustExist = false)
        var moved = false
        try {
            if (item.descriptor.mimeType.startsWith("video/")) {
                videoExports.withLock { gateway.export(item.key, part) }
            } else {
                gateway.export(item.key, part)
            }
            // An original edited since it was listed would fail its checksum on the other side: stop here instead.
            if (sizeOf(part) != item.descriptor.size) throw IOException("The photo changed since it was listed")
            fileSystem.atomicMove(part, path)
            moved = true
        } finally {
            if (!moved) fileSystem.delete(part, mustExist = false)
        }
    }

    /** Lets go of the copy of [item]: a later [open] copies it again. */
    private fun discard(item: SourceItem) {
        lockFor(item.key).withLock {
            fileSystem.delete(exportPath(item.key), mustExist = false)
        }
    }

    private fun lockFor(id: String): Lock = registry.withLock { idLocks.getOrPut(id) { Lock() } }

    private fun sizeOf(path: Path): Long? = fileSystem.metadataOrNull(path)?.takeIf { it.isRegularFile }?.size

    private fun exportPath(id: String): Path = exportDir / exportName(id)

    private companion object {
        /** Stands in for a size or date PhotoKit does not give, in the cache. */
        const val UNKNOWN = -1L

        /** A PhotoKit local identifier holds slashes, so the file name is its hex encoding. */
        fun exportName(id: String): String = id.encodeUtf8().hex()
    }
}

/** The key of a photo in [MediaFingerprintDao]: prefixed, so it never meets a MediaStore URI. */
internal object PhotoKey {
    fun of(id: String) = "ph://$id"
}
