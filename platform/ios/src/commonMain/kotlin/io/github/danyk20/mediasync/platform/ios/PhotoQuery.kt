/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

/**
 * What [PhotoGateway.assets] fetches. The default is the whole library.
 *
 * @property albumIds the local ids of the albums to read; null is the whole library, an empty set is nothing.
 * @property excludeScreenshots leaves out the screenshots.
 * @property fromMillis the first moment taken, inclusive; null is no lower bound.
 * @property untilMillis the first moment no longer taken, exclusive; null is no upper bound.
 */
data class PhotoQuery(
    val albumIds: Set<String>? = null,
    val excludeScreenshots: Boolean = false,
    val fromMillis: Long? = null,
    val untilMillis: Long? = null,
) {
    companion object {
        val Everything = PhotoQuery()
    }
}

/**
 * A user album, for the choice of what to send.
 *
 * @property itemCount the photos and videos in the album now.
 */
data class PhotoAlbum(val id: String, val title: String, val itemCount: Int)
