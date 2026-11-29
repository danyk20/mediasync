/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios

import kotlin.math.roundToLong

private const val KB = 1000.0
private const val UNITS = "kMGT"
private const val TENTHS = 10.0
private const val MILLIS_PER_MINUTE = 60_000L
private const val MILLIS_PER_HOUR = 60 * MILLIS_PER_MINUTE
private const val MILLIS_PER_DAY = 24 * MILLIS_PER_HOUR

/**
 * File sizes the way people read them: "830 MB", "1.2 GB" (decimal units, like phone storage settings). Pure Kotlin,
 * so it needs no locale: the decimal separator is always a dot.
 */
fun formatBytes(bytes: Long): String {
    if (bytes < KB) return "$bytes B"
    var value = bytes / KB
    var unit = 0
    while (value >= KB && unit < UNITS.lastIndex) {
        value /= KB
        unit++
    }
    val text = if (value < TENTHS) oneDecimal(value) else value.roundToLong().toString()
    return "$text ${UNITS[unit]}B"
}

/** A transfer speed: "4.5 MB/s". */
fun formatRate(bytesPerSecond: Long): String = formatBytes(bytesPerSecond) + "/s"

/**
 * How long ago [thenMillis] was, as people say it: "just now", "5 min ago", "3 h ago", "yesterday", "4 days ago". A
 * time in the future reads as "just now" too.
 */
fun formatRelative(nowMillis: Long, thenMillis: Long): String {
    val age = nowMillis - thenMillis
    return when {
        age < MILLIS_PER_MINUTE -> "just now"
        age < MILLIS_PER_HOUR -> "${age / MILLIS_PER_MINUTE} min ago"
        age < MILLIS_PER_DAY -> "${age / MILLIS_PER_HOUR} h ago"
        age < 2 * MILLIS_PER_DAY -> "yesterday"
        else -> "${age / MILLIS_PER_DAY} days ago"
    }
}

/** One decimal with a dot, rounded half up (as the Android app's "%.1f" rounds positive values). */
private fun oneDecimal(value: Double): String {
    val tenths = (value * TENTHS).roundToLong()
    return "${tenths / TENTHS.toLong()}.${tenths % TENTHS.toLong()}"
}
