/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class NavigatorTest {
    private class FakeLinks : LinkSource {
        private val waiting = MutableStateFlow<String?>(null)

        override val opened: StateFlow<String?> = waiting.asStateFlow()

        override fun take() {
            waiting.value = null
        }

        fun offer(text: String) {
            waiting.value = text
        }
    }

    @Test
    fun aPairedPhoneStartsOnHome() = runTest {
        val navigator = Navigator(MutableStateFlow(true), FakeLinks(), backgroundScope)
        runCurrent()
        assertEquals(Screen.HOME, navigator.screen.value)
    }

    @Test
    fun aPhoneNotPairedStartsOnPairing() = runTest {
        val navigator = Navigator(MutableStateFlow(false), FakeLinks(), backgroundScope)
        runCurrent()
        assertEquals(Screen.PAIRING, navigator.screen.value)
    }

    @Test
    fun forgettingTheReceiverGoesToPairing() = runTest {
        val paired = MutableStateFlow(true)
        val navigator = Navigator(paired, FakeLinks(), backgroundScope)
        runCurrent()
        paired.value = false
        runCurrent()
        assertEquals(Screen.PAIRING, navigator.screen.value)
    }

    @Test
    fun aLinkOpenedWhileOnHomeGoesToPairing() = runTest {
        val links = FakeLinks()
        val navigator = Navigator(MutableStateFlow(true), links, backgroundScope)
        runCurrent()
        links.offer("mediasync://pair?x")
        runCurrent()
        assertEquals(Screen.PAIRING, navigator.screen.value)
    }

    @Test
    fun openShowsTheChosenScreen() = runTest {
        val navigator = Navigator(MutableStateFlow(true), FakeLinks(), backgroundScope)
        runCurrent()
        navigator.open(Screen.SETTINGS)
        assertEquals(Screen.SETTINGS, navigator.screen.value)
    }
}
