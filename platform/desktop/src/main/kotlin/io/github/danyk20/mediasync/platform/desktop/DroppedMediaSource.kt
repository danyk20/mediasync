/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.desktop

import io.github.danyk20.mediasync.sync.engine.MediaSource
import io.github.danyk20.mediasync.sync.engine.RangeReader
import io.github.danyk20.mediasync.sync.engine.SourceItem
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.attribute.BasicFileAttributes
import java.time.ZoneId
import okio.ByteString
import okio.Source

/**
 * What a drop holds: the photos and videos in it ([media], absolute paths, each once), and how many files were
 * [skipped].
 */
class DroppedFiles(val media: List<Path>, val skipped: Int)

/**
 * The photos and videos among what the user dropped on the window, and the files it skipped (see [MediaFiles.expand]).
 */
fun expandDropped(dropped: Collection<Path>): DroppedFiles {
    val expansion = MediaFiles.expand(dropped)
    return DroppedFiles(expansion.found.map { it.path }, expansion.skipped)
}

/**
 * The photos and videos the user dropped on the window and that are not sent yet ([DropQueue]), then the chosen
 * folders.
 * A dropped file is sent once, whatever the send range and the chosen folders say, so it is listed with no range check
 * and as shared: the engine sends shared items first ([SourceItem.shared]).
 *
 * - A queued file that is gone, or is no longer a photo or video, leaves the queue. One that cannot be read for now
 *   stays queued and is left out of this listing.
 * - A dropped file that is also in a chosen folder is listed once, as dropped.
 * - [confirmed] and [withdrawn] take the file off the queue, and then let [folders] know as they always do.
 *
 * Nothing is watched: the queue only ever holds what was dropped.
 */
class DroppedMediaSource(
    private val queue: DropQueue,
    private val folders: FolderMediaSource,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    cache: FingerprintCache = FingerprintCache.None,
    /** Where a queue that cannot be written is reported: the queue is then kept as it is in memory. */
    private val log: (String) -> Unit = {},
) : MediaSource {

    private val reader = MediaFileReader(cache)

    override fun items(): List<SourceItem> {
        val dropped = queued()
        val keys = dropped.mapTo(HashSet()) { it.key }
        return dropped + folders.items().filterNot { it.key in keys }
    }

    /**
     * Takes off the queue the dropped files whose content is among [sent] (their fingerprints): the consumer has them
     * already, from before they were dropped. Returns how many were taken off.
     */
    fun forgetSent(sent: Set<ByteString>): Int {
        val done = queued().filter { it.descriptor.fingerprint in sent }
        removeQuietly(done.map { Paths.get(it.key) })
        return done.size
    }

    /** The queued files that can be sent now, as shared items; the gone ones leave the queue. */
    fun queued(): List<SourceItem> {
        val paths = queue.all()
        val listings = paths.associateWith { listing(it) }
        removeQuietly(listings.filterValues { it == Listing.Gone }.keys)
        reader.retainOnly(paths.toSet())
        return listings.values.filterIsInstance<Listing.Item>().map { it.item }
    }

    /** What a queued file is now: listed, gone from the queue, or unreadable for now (it stays queued). */
    private sealed interface Listing {
        class Item(val item: SourceItem) : Listing

        data object Gone : Listing

        data object Unreadable : Listing
    }

    private fun listing(path: Path): Listing = try {
        val attributes = Files.readAttributes(path, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        if (attributes.isRegularFile && attributes.size() > 0) itemOf(path, attributes) else Listing.Gone
    } catch (_: NoSuchFileException) {
        Listing.Gone
    } catch (_: IOException) {
        Listing.Unreadable
    }

    private fun itemOf(path: Path, attributes: BasicFileAttributes): Listing {
        val file = FoundFile(path, attributes.size(), attributes.lastModifiedTime().toMillis())
        return try {
            reader.info(file, zone())?.let { Listing.Item(reader.item(file, it).copy(shared = true)) } ?: Listing.Gone
        } catch (_: IOException) {
            Listing.Unreadable
        }
    }

    override fun open(item: SourceItem): Source = openListed(item)

    override fun openRanges(item: SourceItem): RangeReader = openListedRanges(item)

    override fun confirmed(item: SourceItem) {
        forget(item)
        folders.confirmed(item)
    }

    override fun withdrawn(item: SourceItem) {
        forget(item)
        folders.withdrawn(item)
    }

    private fun forget(item: SourceItem) = removeQuietly(listOf(Paths.get(item.key)))

    /** Takes [paths] off the queue; a queue that cannot be written is logged, and the listing goes on. */
    private fun removeQuietly(paths: Collection<Path>) {
        if (paths.isEmpty()) return
        try {
            queue.remove(paths)
        } catch (e: IOException) {
            log("Dropped files: the queue could not be saved: ${e.message}")
        }
    }
}
