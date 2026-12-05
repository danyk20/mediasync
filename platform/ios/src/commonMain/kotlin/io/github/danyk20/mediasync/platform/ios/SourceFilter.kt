/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import io.github.danyk20.mediasync.core.model.SendRange
import kotlinx.datetime.TimeZone

/**
 * What the iPhone sends, as the user chose it: the albums (null is all of them) and whether screenshots are left out.
 * The dates come from the shared [SendRange] setting, not from here.
 */
data class SourceFilter(val albumIds: Set<String>? = null, val excludeScreenshots: Boolean = false) {
    val isDefault: Boolean get() = albumIds == null && !excludeScreenshots

    /** The fetch for this filter and [range], with the day boundaries taken in [zone]. */
    fun toQuery(range: SendRange, zone: TimeZone): PhotoQuery = PhotoQuery(
        albumIds = albumIds,
        excludeScreenshots = excludeScreenshots,
        fromMillis = range.startMillis(zone),
        untilMillis = range.endMillis(zone),
    )
}

/**
 * Keeps the [SourceFilter] on the phone, in [store] (NSUserDefaults on the iPhone). Nothing stored reads as the
 * default: every photo, no screenshot rule. The album ids are joined with a newline, which a PhotoKit local id
 * never holds.
 */
class SourceFilterStore(private val store: KeyValueStore) {
    fun read(): SourceFilter {
        val albums = if (store.getLong(ALBUMS_CHOSEN) == ON) {
            store.getString(ALBUMS).orEmpty().split(SEPARATOR).filter { it.isNotEmpty() }.toSet()
        } else {
            null
        }
        return SourceFilter(albums, excludeScreenshots = store.getLong(EXCLUDE_SCREENSHOTS) == ON)
    }

    fun write(filter: SourceFilter) {
        val albums = filter.albumIds
        if (albums == null) {
            store.putLong(ALBUMS_CHOSEN, OFF)
            store.remove(ALBUMS)
        } else {
            store.putLong(ALBUMS_CHOSEN, ON)
            store.putString(ALBUMS, albums.joinToString(SEPARATOR))
        }
        store.putLong(EXCLUDE_SCREENSHOTS, if (filter.excludeScreenshots) ON else OFF)
    }

    private companion object {
        const val ALBUMS = "sourceAlbums"
        const val ALBUMS_CHOSEN = "sourceAlbumsChosen"
        const val EXCLUDE_SCREENSHOTS = "excludeScreenshots"
        const val SEPARATOR = "\n"
        const val ON = 1L
        const val OFF = 0L
    }
}
