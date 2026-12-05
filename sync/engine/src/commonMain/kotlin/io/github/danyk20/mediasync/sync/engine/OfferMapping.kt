/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.sync.engine

import io.github.danyk20.mediasync.sync.protocol.OfferItem

internal fun MediaDescriptor.toOfferItem(offerId: Int) = OfferItem(
    offerId = offerId,
    size = size,
    fingerprint = fingerprint,
    mimeType = mimeType,
    displayName = displayName,
    capturedAtMillis = meta.capturedAtMillis,
    utcOffsetMinutes = meta.utcOffsetMinutes,
    album = meta.album,
    favorite = meta.favorite,
    modifiedAtMillis = meta.modifiedAtMillis,
)

internal fun OfferItem.toDescriptor() = MediaDescriptor(
    fingerprint = fingerprint,
    size = size,
    mimeType = mimeType,
    displayName = displayName,
    // A sender's offset is only believed within the range of real time zones (±18 h); anything else is dropped.
    meta = MediaMeta(
        capturedAtMillis,
        utcOffsetMinutes?.takeIf { it in -MAX_OFFSET_MINUTES..MAX_OFFSET_MINUTES },
        album,
        favorite,
        modifiedAtMillis,
    ),
)

private const val MAX_OFFSET_MINUTES = 1080
