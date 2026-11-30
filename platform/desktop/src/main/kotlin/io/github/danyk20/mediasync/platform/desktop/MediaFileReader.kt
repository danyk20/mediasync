/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.desktop

import io.github.danyk20.mediasync.core.metadata.ByteReader
import io.github.danyk20.mediasync.core.metadata.CaptureDateGuess
import io.github.danyk20.mediasync.core.metadata.EmbeddedDates
import io.github.danyk20.mediasync.core.metadata.capturedAt
import io.github.danyk20.mediasync.core.metadata.resolve
import io.github.danyk20.mediasync.sync.engine.Fingerprints
import io.github.danyk20.mediasync.sync.engine.MediaDescriptor
import io.github.danyk20.mediasync.sync.engine.MediaMeta
import io.github.danyk20.mediasync.sync.engine.RangeReader
import io.github.danyk20.mediasync.sync.engine.SourceItem
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardOpenOption
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import okio.ByteString
import okio.Source
import okio.source

/**
 * Reads what a photo or video file says about itself: its type, its date and its fingerprint. [FolderMediaSource] and
 * [DroppedMediaSource] share it.
 *
 * What was read about a file is kept until its size or modification time changes, so a listing of an unchanged library
 * reads no file contents. The fingerprints, which take the longest, are also kept in [cache], across restarts.
 */
internal class MediaFileReader(private val cache: FingerprintCache = FingerprintCache.None) {

    /** What was read about one file: [fingerprint] only once it was asked for. */
    class Known(
        val size: Long,
        val modifiedAtMillis: Long,
        val mimeType: String?,
        val meta: MediaMeta,
        /** The date a date range is applied to. */
        val dateMillis: Long,
        var fingerprint: ByteString? = null,
    )

    private val known = ConcurrentHashMap<Path, Known>()

    /** What was read about [file], or `null` when it is not a photo or video MediaSync can send. */
    fun info(file: FoundFile, zone: ZoneId): Known? {
        val info = known[file.path]?.takeIf { it.size == file.size && it.modifiedAtMillis == file.modifiedAtMillis }
            ?: read(file, zone).also { known[file.path] = it }
        return info.takeIf { it.mimeType != null }
    }

    /** The item for [file], fingerprinted (from [cache] when it is there). [info] is what [info] returned for it. */
    fun item(file: FoundFile, info: Known): SourceItem {
        val mimeType = checkNotNull(info.mimeType) { "${file.path} is not a photo or video" }
        val fingerprint = info.fingerprint
            ?: cache.get(file.path.toString(), file.size, file.modifiedAtMillis)
            ?: channelOf(file.path).use { channel ->
                Fingerprints.of(file.size) { offset, count -> channel.readFully(offset, count) }
            }.also { cache.put(file.path.toString(), file.size, file.modifiedAtMillis, it) }
        info.fingerprint = fingerprint
        val descriptor = MediaDescriptor(
            fingerprint = fingerprint,
            size = file.size,
            mimeType = mimeType,
            displayName = file.path.fileName.toString(),
            meta = info.meta,
        )
        return SourceItem(file.path.toString(), descriptor)
    }

    /** Forgets every file that is not among [paths]: gone since it was last read. */
    fun retainOnly(paths: Set<Path>) {
        known.keys.retainAll(paths)
    }

    /** Looks at the file's first bytes and its header for a date. */
    private fun read(file: FoundFile, zone: ZoneId): Known {
        val name = file.path.fileName.toString()
        channelOf(file.path).use { channel ->
            val head = channel.readFully(0, minOf(file.size, MediaFiles.HEAD_BYTES.toLong()).toInt())
            val mimeType = MediaFiles.mimeTypeOf(name, head)
                ?: return Known(file.size, file.modifiedAtMillis, null, MediaMeta(), file.modifiedAtMillis)
            val inside = EmbeddedDates.capturedAt(file.size, ByteReader(channel::readFully), zone)
            val meta = MediaMeta(
                capturedAtMillis = inside?.epochMillis,
                utcOffsetMinutes = inside?.utcOffsetMinutes?.takeIf { inside.offsetKnown },
                album = file.path.parent?.fileName?.toString(),
                modifiedAtMillis = file.modifiedAtMillis,
            )
            val date = CaptureDateGuess.resolve(inside?.epochMillis, name, file.modifiedAtMillis, zone)
            return Known(file.size, file.modifiedAtMillis, mimeType, meta, date?.epochMillis ?: file.modifiedAtMillis)
        }
    }
}

/**
 * The original bytes of a file listed as [item]. A file edited since it was listed would fail its checksum on the other
 * side, so this stops here instead.
 */
internal fun openListed(item: SourceItem): Source {
    val path = Paths.get(item.key)
    if (Files.size(path) != item.descriptor.size) throw IOException("The file changed since it was listed")
    return path.source()
}

/** Reads parts of the file listed as [item], for finding its metadata before it is sent. */
internal fun openListedRanges(item: SourceItem): RangeReader {
    val channel = channelOf(Paths.get(item.key))
    return object : RangeReader {
        override fun read(offset: Long, byteCount: Int): ByteArray = channel.readFully(offset, byteCount)

        override fun close() = channel.close()
    }
}

private fun channelOf(path: Path): FileChannel = FileChannel.open(path, StandardOpenOption.READ)

/** Exactly [byteCount] bytes from [offset]. */
internal fun FileChannel.readFully(offset: Long, byteCount: Int): ByteArray {
    val buffer = ByteBuffer.allocate(byteCount)
    while (buffer.hasRemaining()) {
        if (read(buffer, offset + buffer.position()) < 0) throw IOException("File shorter than expected")
    }
    return buffer.array()
}
