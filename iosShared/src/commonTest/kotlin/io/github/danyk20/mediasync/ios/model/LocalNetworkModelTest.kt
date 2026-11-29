/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.model

import io.github.danyk20.mediasync.platform.ios.KeyValueStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class LocalNetworkModelTest {
    /** An in-memory store, as NSUserDefaults is on the phone. */
    private class FakeStore : KeyValueStore {
        val longs = mutableMapOf<String, Long>()
        val strings = mutableMapOf<String, String>()

        override fun getLong(key: String): Long? = longs[key]

        override fun putLong(key: String, value: Long) {
            longs[key] = value
        }

        override fun getString(key: String): String? = strings[key]

        override fun putString(key: String, value: String) {
            strings[key] = value
        }

        override fun remove(key: String) {
            longs.remove(key)
            strings.remove(key)
        }
    }

    private class FakeSearch(private val answer: CompletableDeferred<Boolean>) : ReceiverSearch {
        var calls = 0

        override suspend fun search(): Boolean {
            calls++
            return answer.await()
        }
    }

    @Test
    fun theCardIsShownOnTheFirstRun() = runTest {
        val model = LocalNetworkModel(AppPreferences(FakeStore()), backgroundScope, FakeSearch(CompletableDeferred()))
        assertTrue(model.visible.value)
        assertEquals(LocalNetworkPhase.IDLE, model.state.value)
    }

    @Test
    fun theCardIsNotShownOnALaterStartOnceAsked() = runTest {
        val store = FakeStore()
        val first = LocalNetworkModel(AppPreferences(store), backgroundScope, FakeSearch(CompletableDeferred(true)))
        first.find()
        runCurrent()
        val later = LocalNetworkModel(AppPreferences(store), backgroundScope, FakeSearch(CompletableDeferred()))
        assertFalse(later.visible.value)
    }

    @Test
    fun aReceiverThatAnswersIsReportedAsFound() = runTest {
        val model = LocalNetworkModel(
            AppPreferences(FakeStore()),
            backgroundScope,
            FakeSearch(CompletableDeferred(true)),
        )
        model.find()
        assertEquals(LocalNetworkPhase.SEARCHING, model.state.value)
        runCurrent()
        assertEquals(LocalNetworkPhase.FOUND, model.state.value)
    }

    @Test
    fun noAnswerIsReportedAsNotFound() = runTest {
        val model = LocalNetworkModel(
            AppPreferences(FakeStore()),
            backgroundScope,
            FakeSearch(CompletableDeferred(false)),
        )
        model.find()
        runCurrent()
        assertEquals(LocalNetworkPhase.NOT_FOUND, model.state.value)
    }

    @Test
    fun aSearchRunningIsNotStartedAgain() = runTest {
        val answer = CompletableDeferred<Boolean>()
        val search = FakeSearch(answer)
        val model = LocalNetworkModel(AppPreferences(FakeStore()), backgroundScope, search)
        model.find()
        model.find()
        runCurrent()
        assertEquals(1, search.calls)
        answer.complete(true)
        runCurrent()
        assertEquals(LocalNetworkPhase.FOUND, model.state.value)
    }
}
