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
fun formatRelative(nowMillis: Long, thenMillis: Long): UiText {
    val age = nowMillis - thenMillis
    return when {
        age < MILLIS_PER_MINUTE -> UiText.Single(Res.string.ios_ago_just_now)
        age < MILLIS_PER_HOUR -> minutesAgo((age / MILLIS_PER_MINUTE).toInt())
        age < MILLIS_PER_DAY -> UiText.Single(Res.string.ios_ago_hours, listOf((age / MILLIS_PER_HOUR).toInt()))
        age < 2 * MILLIS_PER_DAY -> UiText.Single(Res.string.ios_ago_yesterday)
        else -> daysAgo((age / MILLIS_PER_DAY).toInt())
    }
}

private fun minutesAgo(minutes: Int): UiText = UiText.Plural(Res.plurals.ios_ago_minutes, minutes, listOf(minutes))

private fun daysAgo(days: Int): UiText = UiText.Plural(Res.plurals.ios_ago_days, days, listOf(days))

/** One decimal with a dot, rounded half up (as the Android app's "%.1f" rounds positive values). */
private fun oneDecimal(value: Double): String {
    val tenths = (value * TENTHS).roundToLong()
    return "${tenths / TENTHS.toLong()}.${tenths % TENTHS.toLong()}"
}
