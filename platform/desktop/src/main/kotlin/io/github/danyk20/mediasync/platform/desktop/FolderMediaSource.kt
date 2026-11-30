/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.desktop

import io.github.danyk20.mediasync.core.model.SendRange
import io.github.danyk20.mediasync.core.model.endMillis
import io.github.danyk20.mediasync.core.model.startMillis
import io.github.danyk20.mediasync.sync.engine.MediaSource
import io.github.danyk20.mediasync.sync.engine.RangeReader
import io.github.danyk20.mediasync.sync.engine.SourceItem
import java.io.IOException
import java.nio.file.Path
import java.time.ZoneId
import okio.Source

/**
 * The photos and videos in the folders the user chose on this computer (docs/PLAN.md §2.2), each folder with
 * everything below it, taken within the days the user chose, if any. [folders] and [range] are read again before
 * every listing, so a new choice applies right away.
 *
 * - **What counts:** files with a photo or video extension whose first bytes agree ([MediaFiles.mimeTypeOf]). Hidden
 *   files and folders, photo library packages and symbolic links are left out. A file is listed once, however many
 *   chosen folders hold it.
 * - **Identity:** the [Fingerprints] of the content, as on a phone, so a file that is renamed or moved is not sent
 *   again, and the same photo from a phone and from this computer is one photo. [SourceItem.key] is the file's
 *   absolute path, used only to open it.
 * - **Dates:** the date inside the file is sent as the capture date; a file without one travels with its modification
 *   time and the receiving phone dates it from its name, else from that (docs/PLAN.md §6.2, point 3). The range
 *   applies the same way: the date inside, else the date in the name, else the modification time.
 * - **Files still being written** (changed within [settleMillis]) are left for the next listing. A modification time
 *   in the future (a wrong camera clock) doesn't count as recent.
 *
 * What was read about a file is kept until its size or modification time changes, so a listing of an unchanged library
 * reads no file contents. The fingerprints, which take the longest, are also kept in [cache], across restarts.
 */
class FolderMediaSource(
    private val folders: () -> Set<Path>,
    private val range: () -> SendRange = { SendRange.Everything },
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val clock: () -> Long = System::currentTimeMillis,
    private val settleMillis: Long = SETTLE_MILLIS,
    cache: FingerprintCache = FingerprintCache.None,
) : MediaSource {

    private val reader = MediaFileReader(cache)

    override fun items(): List<SourceItem> {
        val days = range()
        val where = zone()
        val start = days.startMillis(where)
        val end = days.endMillis(where)
        val now = clock()
        val seen = LinkedHashMap<Path, FoundFile>()
        for (folder in folders().sortedBy { it.toString() }) {
            MediaFiles.find(folder.toAbsolutePath().normalize()).forEach { seen.putIfAbsent(it.path, it) }
        }
        val items = seen.values.mapNotNull { file ->
            if (file.size == 0L || (now - file.modifiedAtMillis) in 0 until settleMillis) return@mapNotNull null
            try {
                itemOf(file, where, start, end)
            } catch (_: IOException) {
                null // Gone or unreadable since it was found: not listed, not remembered.
            }
        }
        reader.retainOnly(seen.keys) // Forget files that are gone.
        return items
    }

    /** The item for [file] if it is a photo or video in range; its fingerprint is read only then. */
    private fun itemOf(file: FoundFile, zone: ZoneId, start: Long?, end: Long?): SourceItem? {
        val info = reader.info(file, zone) ?: return null
        if (info.dateMillis !in (start ?: Long.MIN_VALUE) until (end ?: Long.MAX_VALUE)) return null
        return reader.item(file, info)
    }

    override fun open(item: SourceItem): Source = openListed(item)

    override fun openRanges(item: SourceItem): RangeReader = openListedRanges(item)

    private companion object {
        /** Long enough for a camera or a copy to finish writing a photo, short enough not to hold a sync back. */
        const val SETTLE_MILLIS = 5_000L
    }
}
