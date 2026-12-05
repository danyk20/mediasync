/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.model

import io.github.danyk20.mediasync.core.model.SendRange
import io.github.danyk20.mediasync.platform.ios.PhotoAccessDenied
import io.github.danyk20.mediasync.platform.ios.PhotoAlbum
import io.github.danyk20.mediasync.platform.ios.SourceFilter
import io.github.danyk20.mediasync.platform.ios.SourceFilterStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/**
 * What the iPhone sends from its library, as the settings screen shows and changes it: everything or the chosen albums,
 * whether screenshots are left out (kept on the phone by [filter]), and the first and last day (shared with the sync
 * through [sending]). Each change is written, then [sourceChanged] runs so the counts on the home screen follow it.
 */
class SourceSettings(
    private val sending: SendingPreferences,
    private val filter: SourceFilterStore,
    private val scope: CoroutineScope,
    /** The albums to choose from. Throws [PhotoAccessDenied] while the library may not be read. */
    private val loadAlbums: suspend () -> List<PhotoAlbum>,
    private val sourceChanged: () -> Unit = {},
) {
    private val sourceState = MutableStateFlow(filter.read())

    /** What is sent from the library: everything, or the chosen albums, and whether screenshots are left out. */
    val sourceFilter: StateFlow<SourceFilter> = sourceState.asStateFlow()

    private val albumList = MutableStateFlow<List<PhotoAlbum>>(emptyList())

    /** The albums to choose from; empty until [refreshAlbums] has read them, and without photo access. */
    val albums: StateFlow<List<PhotoAlbum>> = albumList.asStateFlow()

    private val rangeState = MutableStateFlow(SendRange.Everything)

    /** From which days sending starts and ends; both days are included. */
    val range: StateFlow<SendRange> = rangeState.asStateFlow()

    private val rangeRejected = MutableStateFlow(false)

    /** Whether the last date choice was refused because the first day came after the last. */
    val rangeInvalid: StateFlow<Boolean> = rangeRejected.asStateFlow()

    init {
        scope.launch { sending.sendRange.collect { rangeState.value = it } }
    }

    /** Sends everything in the library, as it was before the user chose albums. */
    fun chooseAllPhotos() = changeSource(sourceState.value.copy(albumIds = null))

    /** Sends only the chosen albums. Nothing is chosen at first, so nothing is sent until the user ticks one. */
    fun chooseAlbums() = changeSource(sourceState.value.copy(albumIds = sourceState.value.albumIds ?: emptySet()))

    /** Ticks or unticks the album [id]. Ticking an album while everything is sent switches to the chosen albums. */
    fun toggleAlbum(id: String) {
        val chosen = sourceState.value.albumIds ?: emptySet()
        changeSource(sourceState.value.copy(albumIds = if (id in chosen) chosen - id else chosen + id))
    }

    /** Leaves screenshots out of the sending, or sends them too. */
    fun setExcludeScreenshots(on: Boolean) = changeSource(sourceState.value.copy(excludeScreenshots = on))

    /** Reads the albums again, for the list the settings show. */
    fun refreshAlbums() {
        scope.launch {
            albumList.value = try {
                loadAlbums()
            } catch (_: PhotoAccessDenied) {
                emptyList()
            }
        }
    }

    /** Sends from [day] on; null sends from the first day there is. A first day after the last one is refused. */
    fun setRangeFrom(day: LocalDate?) = changeRange(rangeState.value.copy(from = day))

    /** Sends up to [day]; null sends up to the last day there is. A last day before the first one is refused. */
    fun setRangeUntil(day: LocalDate?) = changeRange(rangeState.value.copy(until = day))

    private fun changeSource(changed: SourceFilter) {
        filter.write(changed)
        sourceState.value = changed
        sourceChanged()
    }

    private fun changeRange(changed: SendRange) {
        val from = changed.from
        val until = changed.until
        if (from != null && until != null && from > until) {
            rangeRejected.value = true
            return
        }
        rangeRejected.value = false
        rangeState.value = changed
        scope.launch { sending.setSendRange(changed) }
        sourceChanged()
    }
}
