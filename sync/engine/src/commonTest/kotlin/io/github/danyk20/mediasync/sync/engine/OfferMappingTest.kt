/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.sync.engine

import io.github.danyk20.mediasync.sync.protocol.OfferItem
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import okio.ByteString

class OfferMappingTest {

    private fun offered(utcOffsetMinutes: Int?) = OfferItem(
        offerId = 1,
        size = 10,
        fingerprint = ByteString.EMPTY,
        mimeType = "image/jpeg",
        displayName = "photo.jpg",
        utcOffsetMinutes = utcOffsetMinutes,
    )

    @Test
    fun `an offset beyond eighteen hours is dropped`() {
        offered(utcOffsetMinutes = 18 * 60 + 1).toDescriptor().meta.utcOffsetMinutes.shouldBeNull()
        offered(utcOffsetMinutes = -18 * 60 - 1).toDescriptor().meta.utcOffsetMinutes.shouldBeNull()
    }

    @Test
    fun `an offset at the eighteen hour limit is kept`() {
        offered(utcOffsetMinutes = 18 * 60).toDescriptor().meta.utcOffsetMinutes shouldBe 18 * 60
        offered(utcOffsetMinutes = -18 * 60).toDescriptor().meta.utcOffsetMinutes shouldBe -18 * 60
    }

    @Test
    fun `a huge offset is dropped`() {
        offered(utcOffsetMinutes = Int.MAX_VALUE).toDescriptor().meta.utcOffsetMinutes.shouldBeNull()
        offered(utcOffsetMinutes = Int.MIN_VALUE).toDescriptor().meta.utcOffsetMinutes.shouldBeNull()
    }
}
