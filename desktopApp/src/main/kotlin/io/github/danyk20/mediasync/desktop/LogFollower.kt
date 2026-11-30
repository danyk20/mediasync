/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import kotlinx.coroutines.delay

/**
 * `mediasync log --follow`: polls the whole log text and emits what is new. The log drops its oldest lines when it
 * grows past its size, so the text is not always an append of the last one: [newLines] finds where the earlier text
 * now ends, and never repeats a line.
 */
object LogFollower {
    /** Polls [read] every [delayMillis] from [startText] on, and emits each new line; ends only when cancelled. */
    suspend fun follow(read: () -> String, emit: (String) -> Unit, startText: String, delayMillis: Long = POLL_MILLIS) {
        var previous = startText
        while (true) {
            delay(delayMillis)
            val current = read()
            newLines(previous, current).forEach(emit)
            previous = current
        }
    }

    /** The lines of [current] that [previous] did not have. */
    fun newLines(previous: String, current: String): List<String> {
        if (current.startsWith(previous)) return lines(current.substring(previous.length))
        // Lines were dropped from the start: the new text goes on from the last line seen, if that line is still here.
        val lastSeen = lines(previous).lastOrNull() ?: return lines(current)
        val index = current.lastIndexOf(lastSeen)
        return if (index >= 0) lines(current.substring(index + lastSeen.length)) else lines(current)
    }

    private fun lines(text: String): List<String> = text.lines().filter { it.isNotEmpty() }

    const val POLL_MILLIS = 500L
}
