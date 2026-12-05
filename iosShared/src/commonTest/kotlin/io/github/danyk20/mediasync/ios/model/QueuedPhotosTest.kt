/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.model

import kotlin.test.Test
import kotlin.test.assertEquals

class QueuedPhotosTest {
    @Test
    fun everyPickedPhotoIsQueuedWhenAllCanBeRead() {
        assertEquals(QueuedPhotos(queued = 3, unreadable = 0), queuedPhotos(requested = 3, readable = 3))
    }

    @Test
    fun aPhotoTheAppCannotReadIsCountedNotQueued() {
        assertEquals(QueuedPhotos(queued = 1, unreadable = 2), queuedPhotos(requested = 3, readable = 1))
    }

    @Test
    fun nothingReadableQueuesNothing() {
        assertEquals(QueuedPhotos(queued = 0, unreadable = 2), queuedPhotos(requested = 2, readable = 0))
    }

    @Test
    fun nothingPickedMeansNothingToSay() {
        assertEquals(QueuedPhotos(queued = 0, unreadable = 0), queuedPhotos(requested = 0, readable = 0))
    }

    @Test
    fun moreReadableThanPickedIsCappedAtWhatWasPicked() {
        assertEquals(QueuedPhotos(queued = 2, unreadable = 0), queuedPhotos(requested = 2, readable = 5))
    }

    @Test
    fun aNegativeCountIsTreatedAsNothing() {
        assertEquals(QueuedPhotos(queued = 0, unreadable = 0), queuedPhotos(requested = -1, readable = 0))
    }
}
