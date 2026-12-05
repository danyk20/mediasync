/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import io.github.danyk20.mediasync.core.model.SendRange
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class SourceFilterTest {
    private val store = MapKeyValueStore()
    private val filters = SourceFilterStore(store)

    @Test
    fun aNewPhoneSendsEverythingWithNoScreenshotRule() {
        filters.read() shouldBe SourceFilter()
        filters.read().isDefault shouldBe true
    }

    @Test
    fun chosenAlbumsAndTheScreenshotRuleSurviveAReread() {
        val chosen = SourceFilter(albumIds = setOf("A/L0/001", "B/L0/001"), excludeScreenshots = true)

        filters.write(chosen)

        SourceFilterStore(store).read() shouldBe chosen
    }

    @Test
    fun noAlbumChosenIsNotTheSameAsNoAlbumsAtAll() {
        filters.write(SourceFilter(albumIds = emptySet()))

        filters.read().albumIds shouldBe emptySet()
        filters.write(SourceFilter(albumIds = null))
        filters.read().albumIds shouldBe null
    }

    @Test
    fun theDefaultAgainAfterAChoice() {
        filters.write(SourceFilter(albumIds = setOf("A/L0/001"), excludeScreenshots = true))

        filters.write(SourceFilter())

        filters.read() shouldBe SourceFilter()
    }

    @Test
    fun aQueryKeepsTheRangeInclusiveOfItsLastDay() {
        val zone = TimeZone.of("Europe/Prague")
        val range = SendRange(from = LocalDate(2025, 3, 1), until = LocalDate(2025, 3, 31))

        val query = SourceFilter(albumIds = setOf("A/L0/001"), excludeScreenshots = true).toQuery(range, zone)

        query shouldBe PhotoQuery(
            albumIds = setOf("A/L0/001"),
            excludeScreenshots = true,
            // Prague is UTC+1 in March: midnight of 1 March, and midnight of 1 April (the day after 31 March).
            fromMillis = Instant.parse("2025-02-28T23:00:00Z").toEpochMilliseconds(),
            untilMillis = Instant.parse("2025-03-31T22:00:00Z").toEpochMilliseconds(),
        )
    }

    @Test
    fun anEverythingRangeLeavesTheDatesOpen() {
        val query = SourceFilter().toQuery(SendRange.Everything, TimeZone.UTC)

        query shouldBe PhotoQuery.Everything
    }

    private class MapKeyValueStore : KeyValueStore {
        private val values = mutableMapOf<String, Any>()

        override fun getLong(key: String): Long? = values[key] as? Long

        override fun putLong(key: String, value: Long) {
            values[key] = value
        }

        override fun getString(key: String): String? = values[key] as? String

        override fun putString(key: String, value: String) {
            values[key] = value
        }

        override fun remove(key: String) {
            values.remove(key)
        }
    }
}
