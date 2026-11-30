/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

/**
 * A size typed on the command line, in bytes: `10` (megabytes, the unit of the window's test file size), `10k`,
 * `5m`, `1g`, `100mb`, `0.5g`. Units are binary (1024). `null` when the text is not a size of at least one byte.
 */
object ByteSizeParser {
    private val PATTERN = Regex("""(\d+(?:\.\d+)?)\s*([kmg])?b?""", RegexOption.IGNORE_CASE)

    fun parse(text: String): Long? {
        val match = PATTERN.matchEntire(text.trim()) ?: return null
        val number = match.groupValues[1].toDoubleOrNull() ?: return null
        val unit = when (match.groupValues[2].lowercase()) {
            "k" -> KIB
            "g" -> GIB
            else -> MIB
        }
        return (number * unit).takeIf { it >= 1.0 && it <= Long.MAX_VALUE.toDouble() }?.toLong()
    }

    private const val KIB = 1024.0
    private const val MIB = KIB * 1024
    private const val GIB = MIB * 1024
}
