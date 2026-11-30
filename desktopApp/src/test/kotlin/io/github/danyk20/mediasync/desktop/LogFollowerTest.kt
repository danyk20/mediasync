/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.kotest.matchers.shouldBe
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Test

class LogFollowerTest {
    @Test
    fun appendedLinesAreNewOnce() {
        LogFollower.newLines("a\nb\n", "a\nb\nc\nd\n") shouldBe listOf("c", "d")
        LogFollower.newLines("a\nb\nc\nd\n", "a\nb\nc\nd\n") shouldBe emptyList()
    }

    @Test
    fun droppedOldLinesDoNotRepeatTheOthers() {
        LogFollower.newLines("a\nb\nc\n", "b\nc\nd\n") shouldBe listOf("d")
    }

    @Test
    fun aTextWithNoOverlapIsAllNew() {
        LogFollower.newLines("a\nb\n", "x\ny\n") shouldBe listOf("x", "y")
        LogFollower.newLines("", "a\n") shouldBe listOf("a")
    }

    @Test
    fun followPrintsNewLinesAndStopsWhenCancelled() = runBlocking<Unit> {
        var text = "a\n"
        val emitted = CopyOnWriteArrayList<String>()
        val start = text
        val job = launch {
            LogFollower.follow(read = { text }, emit = { emitted.add(it) }, startText = start, delayMillis = POLL)
        }
        text += "b\n"
        withTimeout(TIMEOUT_MILLIS) { while (emitted.size < 1) delay(POLL) }
        text += "c\n"
        withTimeout(TIMEOUT_MILLIS) { while (emitted.size < 2) delay(POLL) }
        job.cancelAndJoin()
        emitted shouldBe listOf("b", "c")
    }

    private companion object {
        const val POLL = 5L
        const val TIMEOUT_MILLIS = 10_000L
    }
}
