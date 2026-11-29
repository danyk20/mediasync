/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class IosServiceDiscoveryTest {
    @Test
    fun aMatchingServiceResolvesToItsAddress() = runTest {
        val browser = FakeBonjourBrowser(listOf(entry(ID, "192.168.1.20:47420")))

        IosServiceDiscovery(browser).find(ID, FIVE_SECONDS) shouldBe "192.168.1.20:47420"
    }

    @Test
    fun servicesWithAnotherIdAreIgnored() = runTest {
        val browser = FakeBonjourBrowser(listOf(entry("someone-else", "10.0.0.9:47420")))

        IosServiceDiscovery(browser).find(ID, FIVE_SECONDS) shouldBe null
        browser.resolves shouldBe 0
    }

    @Test
    fun aServiceThatDoesNotResolveDoesNotStopTheSearch() = runTest {
        val browser = FakeBonjourBrowser(listOf(entry(ID, address = null), entry(ID, "10.0.0.5:47420")))

        IosServiceDiscovery(browser).find(ID, FIVE_SECONDS) shouldBe "10.0.0.5:47420"
    }

    @Test
    fun noServiceWithinTheTimeoutGivesNullAtTheBound() = runTest {
        val browser = FakeBonjourBrowser()

        IosServiceDiscovery(browser).find(ID, FIVE_SECONDS) shouldBe null
        testScheduler.currentTime shouldBe FIVE_SECONDS
    }

    @Test
    fun theBrowseIsOpenedForTheMediaSyncTypeAndClosedAfterASuccessfulFind() = runTest {
        val browser = FakeBonjourBrowser(listOf(entry(ID, "10.0.0.5:47420")))

        IosServiceDiscovery(browser).find(ID, FIVE_SECONDS)

        browser.types shouldBe listOf(SERVICE_TYPE)
        browser.opened shouldBe 1
        browser.closed shouldBe 1
    }

    @Test
    fun theBrowseIsClosedAfterATimeout() = runTest {
        val browser = FakeBonjourBrowser()

        IosServiceDiscovery(browser).find(ID, FIVE_SECONDS)

        browser.closed shouldBe 1
    }

    @Test
    fun theBrowseIsClosedWhenTheCallerIsCancelled() = runTest {
        val browser = FakeBonjourBrowser()
        val job = launch { IosServiceDiscovery(browser).find(ID, FIVE_MINUTES) }
        runCurrent()

        job.cancelAndJoin()

        browser.opened shouldBe 1
        browser.closed shouldBe 1
    }

    @Test
    fun advertisingIsANoOpThatCanBeClosedTwice() {
        val handle = IosServiceDiscovery(FakeBonjourBrowser()).advertise(PORT, ID)

        handle.close()
        handle.close()
    }

    private fun entry(id: String, address: String?) =
        FakeBonjourBrowser.Entry(BonjourService(name = "mac", txt = mapOf("id" to id)), address)

    private companion object {
        const val ID = "receiver-id"
        const val PORT = 47_420
        const val SERVICE_TYPE = "_mediasync._tcp"
        const val FIVE_SECONDS = 5_000L
        const val FIVE_MINUTES = 300_000L
    }
}
