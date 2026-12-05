/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios

import io.github.danyk20.mediasync.ios.generated.resources.Res
import io.github.danyk20.mediasync.ios.generated.resources.ios_ago_days
import io.github.danyk20.mediasync.ios.generated.resources.ios_ago_hours
import io.github.danyk20.mediasync.ios.generated.resources.ios_ago_just_now
import io.github.danyk20.mediasync.ios.generated.resources.ios_ago_minutes
import io.github.danyk20.mediasync.ios.generated.resources.ios_ago_yesterday
import io.github.danyk20.mediasync.ios.model.UiText
import kotlin.test.Test
import kotlin.test.assertEquals

class FormattingTest {
    @Test
    fun smallSizesAreInBytes() {
        assertEquals("0 B", formatBytes(0))
        assertEquals("999 B", formatBytes(999))
    }

    @Test
    fun sizesUseDecimalUnits() {
        assertEquals("1.0 kB", formatBytes(1_000))
        assertEquals("1.5 MB", formatBytes(1_500_000))
        assertEquals("5.0 GB", formatBytes(5_000_000_000))
        assertEquals("3.4 TB", formatBytes(3_400_000_000_000))
    }

    @Test
    fun largeSizesDropTheDecimal() {
        assertEquals("145 MB", formatBytes(145_000_000))
        assertEquals("999 MB", formatBytes(999_000_000))
    }

    @Test
    fun ratesAreSizesPerSecond() {
        assertEquals("4.5 MB/s", formatRate(4_500_000))
    }

    @Test
    fun recentTimesReadAsJustNow() {
        assertEquals(UiText.Single(Res.string.ios_ago_just_now), formatRelative(1_000_000, 1_000_000))
        assertEquals(UiText.Single(Res.string.ios_ago_just_now), formatRelative(1_000_000, 1_030_000))
    }

    @Test
    fun olderTimesReadInMinutesHoursAndDays() {
        val now = 10 * DAY
        assertEquals(UiText.Plural(Res.plurals.ios_ago_minutes, 2, listOf(2)), formatRelative(now, now - 2 * MINUTE))
        assertEquals(UiText.Single(Res.string.ios_ago_hours, listOf(3)), formatRelative(now, now - 3 * HOUR))
        assertEquals(UiText.Single(Res.string.ios_ago_yesterday), formatRelative(now, now - DAY - HOUR))
        assertEquals(UiText.Plural(Res.plurals.ios_ago_days, 4, listOf(4)), formatRelative(now, now - 4 * DAY))
    }

    private companion object {
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
        const val DAY = 24 * HOUR
    }
}
