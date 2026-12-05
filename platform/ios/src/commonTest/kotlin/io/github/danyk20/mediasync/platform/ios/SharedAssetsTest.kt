/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import io.kotest.matchers.shouldBe
import kotlin.test.Test

class SharedAssetsTest {
    private val store = MemoryKeyValueStore()
    private var now = 0L
    private val queue = SharedAssets(store) { now }

    @Test
    fun aNewQueueIsEmpty() {
        queue.all() shouldBe emptyList()
    }

    @Test
    fun thePhotosComeOutOldestFirst() {
        now = 1_000L
        queue.add(listOf("a", "b"))
        now = 2_000L
        queue.add(listOf("c"))

        queue.all() shouldBe listOf("a", "b", "c")
    }

    @Test
    fun aPhotoQueuedAgainGoesToTheBackWithANewTime() {
        now = 1_000L
        queue.add(listOf("a", "b"))
        now = 2_000L
        queue.add(listOf("a"))

        queue.all() shouldBe listOf("b", "a")
    }

    @Test
    fun removeTakesOnlyTheGivenPhotosOff() {
        queue.add(listOf("a", "b", "c"))

        queue.remove(listOf("a", "c", "never-queued"))

        queue.all() shouldBe listOf("b")
    }

    @Test
    fun aPhotoWaitingMoreThanAWeekLeavesTheQueue() {
        now = 0L
        queue.add(listOf("old"))
        now = WEEK_MILLIS
        queue.add(listOf("new"))

        now = WEEK_MILLIS + 1L

        queue.all() shouldBe listOf("new")
    }

    @Test
    fun aPhotoOfExactlyAWeekIsStillQueued() {
        now = 0L
        queue.add(listOf("a"))

        now = WEEK_MILLIS

        queue.all() shouldBe listOf("a")
    }

    @Test
    fun theQueueSurvivesAReopenOfTheStore() {
        queue.add(listOf("a", "b"))

        SharedAssets(store) { now }.all() shouldBe listOf("a", "b")
    }

    @Test
    fun aMalformedLineIsSkippedAndTheRestKept() {
        store.putString(KEY, "good|5\nno-separator\n|7\nbad|not-a-number\n")

        queue.all() shouldBe listOf("good")
    }

    @Test
    fun removingTheLastPhotoClearsTheStore() {
        queue.add(listOf("a"))

        queue.remove(listOf("a"))

        store.getString(KEY) shouldBe null
    }

    private companion object {
        /** The key the queue stores under; the test reads it to plant a malformed line. */
        const val KEY = "sharedAssets"
        const val WEEK_MILLIS = 7L * 86_400_000L
    }
}
