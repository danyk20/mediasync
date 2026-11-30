/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import io.github.danyk20.mediasync.core.model.DeviceId
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okio.Buffer
import okio.ByteString.Companion.toByteString
import okio.IOException

/** The iPhone's internet sync as a sending phone, with the Swift side faked. */
@OptIn(ExperimentalCoroutinesApi::class)
class IosInternetLinksTest {
    private val consumer = DeviceId("ab".repeat(32))
    private val secret = ByteArray(32) { it.toByte() }.toByteString()
    private val worker = "https://rendezvous.example.com"
    private val signer = FakeRequestSigner()

    private companion object {
        /** A fixed clock for the background-deadline tests, in epoch milliseconds. */
        const val NOW = 1_000_000L
    }
    private val wifi = FakeNetworkMonitor(
        NetworkState(satisfied = true, onWifi = true, onCellular = false, expensive = false, constrained = false),
    )

    @Test
    fun aConnectionCarriesFramesBothWaysThroughTheChannel() = runTest {
        val (local, remote) = fakeChannelPair()
        val fromThePhone = Buffer()
        remote.setHandler(object : IosChannelHandler {
            override fun onMessage(message: ByteArray) {
                fromThePhone.write(message)
            }

            override fun onBufferedAmountChange() = Unit

            override fun onClosed(error: String?) = Unit
        })
        val bridge = FakeInternetBridge(local)
        val links = IosInternetLinks(wifi, bridge, signer, backgroundScope)

        val connection = links.connect(consumer, worker, secret)
        connection.sink.writeUtf8("to the phone").flush()
        remote.send("from the phone".encodeToByteArray())

        fromThePhone.readUtf8() shouldBe "to the phone"
        connection.source.readUtf8("from the phone".length.toLong()) shouldBe "from the phone"
        assertEquals(worker, bridge.lastWorker)
        assertEquals(consumer.hex, bridge.lastConsumerId?.toByteString()?.hex())
        assertEquals(secret, bridge.lastPairSecret?.toByteString())
        assertEquals(signer, bridge.lastSigner)
        assertEquals(45_000L, bridge.lastTimeoutMillis)
    }

    @Test
    fun noWayToTheReceiverFailsTheConnect() = runTest {
        val links = IosInternetLinks(wifi, FakeInternetBridge(channel = null), signer, backgroundScope)

        val failure = assertFailsWith<IOException> { links.connect(consumer, worker, secret) }

        failure.message shouldBe "No way to the receiving device"
    }

    @Test
    fun aSyncIsAllowedOnlyOnAnUnconstrainedWifiOrWiredNetwork() = runTest {
        val bridge = FakeInternetBridge()
        fun allowed(state: NetworkState) =
            IosInternetLinks(FakeNetworkMonitor(state), bridge, signer, backgroundScope).allowed()
        val wiredUnconstrained =
            NetworkState(true, onWifi = true, onCellular = false, expensive = false, constrained = false)

        assertTrue(allowed(wiredUnconstrained))
        assertFalse(allowed(wiredUnconstrained.copy(onWifi = false, onCellular = true, expensive = true)))
        assertFalse(allowed(wiredUnconstrained.copy(constrained = true)))
        assertFalse(allowed(FakeNetworkMonitor.OFFLINE))
    }

    @Test
    fun aBackgroundRunPassesOnlyTheTimeLeftLessAMargin() = runTest {
        val (local, _) = fakeChannelPair()
        val bridge = FakeInternetBridge(local)
        val links = IosInternetLinks(wifi, bridge, signer, backgroundScope, nowMillis = { NOW })
        BackgroundDeadline.begin(endsAtMillis = NOW + 20_000)
        try {
            links.connect(consumer, worker, secret)
        } finally {
            BackgroundDeadline.end()
        }

        assertEquals(20_000L - BackgroundDeadline.MARGIN_MILLIS, bridge.lastTimeoutMillis)
    }

    @Test
    fun aBackgroundRunThatIsOverStillAsksOnceForAShortWait() = runTest {
        val (local, _) = fakeChannelPair()
        val bridge = FakeInternetBridge(local)
        val links = IosInternetLinks(wifi, bridge, signer, backgroundScope, nowMillis = { NOW })
        BackgroundDeadline.begin(endsAtMillis = NOW - 1_000)
        try {
            links.connect(consumer, worker, secret)
        } finally {
            BackgroundDeadline.end()
        }

        assertEquals(BackgroundDeadline.MIN_TIMEOUT_MILLIS, bridge.lastTimeoutMillis)
    }

    @Test
    fun mobileDataIsUsedOnlyWhenTheSettingAllowsIt() = runTest {
        val cellular = NetworkState(true, onWifi = false, onCellular = true, expensive = true, constrained = false)
        fun allowed(mobileData: Boolean, state: NetworkState = cellular): Boolean = IosInternetLinks(
            network = FakeNetworkMonitor(state),
            bridge = FakeInternetBridge(),
            signer = signer,
            scope = backgroundScope,
            mobileDataAllowed = { mobileData },
        ).allowed()

        assertFalse(allowed(mobileData = false))
        assertTrue(allowed(mobileData = true))
        assertFalse(allowed(mobileData = true, state = cellular.copy(constrained = true)))
        assertFalse(allowed(mobileData = true, state = FakeNetworkMonitor.OFFLINE))
    }

    @Test
    fun listenAcceptsNothingAndClosesWithoutTouchingTheBridge() = runTest {
        val bridge = FakeInternetBridge()
        val links = IosInternetLinks(wifi, bridge, signer, backgroundScope)

        links.listen(worker, mapOf(consumer to secret)) { error("A sending phone serves no connection") }.close()

        bridge.connects shouldBe 0
    }

    @Test
    fun relayUsageIsAskedOnlyByAReceivingPhone() = runTest {
        val links = IosInternetLinks(wifi, FakeInternetBridge(), signer, backgroundScope)

        assertFailsWith<IOException> { links.relayUsage(worker, consumer) }
    }

    @Test
    fun theRelayedBytesAreReportedEachMinuteAndOnceMoreAtTheEnd() = runTest {
        val (local, _) = fakeChannelPair()
        local.relayed = 500
        val bridge = FakeInternetBridge(local)
        val links = IosInternetLinks(wifi, bridge, signer, backgroundScope, relayReportMillis = 60_000)
        val connection = links.connect(consumer, worker, secret)

        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(listOf(500L), bridge.reports)

        local.relayed = 800
        connection.close()

        assertEquals(listOf(500L, 800L), bridge.reports)
        assertEquals(setOf<IosRequestSigner>(signer), bridge.reportSigners.toSet())
        assertTrue(local.closed)
    }
}
