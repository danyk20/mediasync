/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import io.github.danyk20.mediasync.sync.engine.MediaAccessDenied

/**
 * One photo or video in the library, as PhotoKit describes its original: the bytes the file holds, not an edit.
 *
 * @property byteCount the original's size when PhotoKit tells it, else null: the source then counts the bytes itself.
 * @property availableLocally false for an original that is only in iCloud (M10 decision D2).
 * @property albumIds the local ids of the user albums that hold the photo (none for a photo in no album).
 * @property screenshot true for a screenshot, which [PhotoQuery.excludeScreenshots] leaves out.
 */
data class PhotoAsset(
    val localId: String,
    val fileName: String,
    val mimeType: String,
    val byteCount: Long?,
    val createdAtMillis: Long?,
    val utcOffsetMinutes: Int?,
    val modifiedAtMillis: Long?,
    val favorite: Boolean,
    val album: String?,
    val video: Boolean,
    val availableLocally: Boolean,
    val albumIds: Set<String> = emptySet(),
    val screenshot: Boolean = false,
)

/** What the user allowed the app to read of the photo library. [LIMITED] is read as the chosen subset. */
enum class PhotoAccess { NOT_DETERMINED, DENIED, LIMITED, FULL }

/** The photo library may not be read: nothing can be listed until the user allows it. */
class PhotoAccessDenied : MediaAccessDenied("The photo library is not accessible")
