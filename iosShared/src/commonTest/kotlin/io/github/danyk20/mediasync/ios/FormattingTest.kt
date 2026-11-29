/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios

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
        assertEquals("just now", formatRelative(nowMillis = 1_000_000, thenMillis = 1_000_000))
        assertEquals("just now", formatRelative(nowMillis = 1_000_000, thenMillis = 1_030_000))
    }

    @Test
    fun olderTimesReadInMinutesHoursAndDays() {
        val now = 10 * DAY
        assertEquals("2 min ago", formatRelative(now, now - 2 * MINUTE))
        assertEquals("3 h ago", formatRelative(now, now - 3 * HOUR))
        assertEquals("yesterday", formatRelative(now, now - DAY - HOUR))
        assertEquals("4 days ago", formatRelative(now, now - 4 * DAY))
    }

    private companion object {
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
        const val DAY = 24 * HOUR
    }
}
