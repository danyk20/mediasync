/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.sync.android

import io.github.danyk20.mediasync.core.model.DeviceId
import io.github.danyk20.mediasync.core.model.DeviceRole
import io.github.danyk20.mediasync.core.util.ioDispatcher
import io.github.danyk20.mediasync.sync.engine.ConsumerSession
import io.github.danyk20.mediasync.sync.engine.LocalDevice
import io.github.danyk20.mediasync.sync.engine.MediaAccessDenied
import io.github.danyk20.mediasync.sync.engine.MediaSource
import io.github.danyk20.mediasync.sync.engine.PairedPeer
import io.github.danyk20.mediasync.sync.engine.SourceItem
import io.github.danyk20.mediasync.sync.engine.testing.ConnectionPair
import io.github.danyk20.mediasync.sync.engine.testing.FakeMedia
import io.github.danyk20.mediasync.sync.engine.testing.FakeMediaSink
import io.github.danyk20.mediasync.sync.engine.testing.FakeMediaSource
import io.github.danyk20.mediasync.sync.engine.testing.FakePairingGate
import io.github.danyk20.mediasync.sync.engine.testing.FakePeerRegistry
import io.github.danyk20.mediasync.sync.engine.testing.FakeReceivedLedger
import io.github.danyk20.mediasync.sync.engine.testing.deviceId
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import okio.ByteString
import okio.IOException
import okio.Source

class ProducerSyncTest {

    private val consumerId: DeviceId = deviceId(1)
    private val producerId = deviceId(2)

    private fun scope() = CoroutineScope(SupervisorJob() + ioDispatcher)

    private fun consumer(): Peer = Peer(
        id = consumerId,
        name = "Receiver",
        role = DeviceRole.CONSUMER,
        pairedAtMillis = 0,
        lastAddress = null,
        lastSeenMillis = null,
    )

    @Test
    fun syncingWithoutAPairedReceiverFails() {
        val scope = scope()
        runTest {
            val sync = producerSync(FakePeers(), FakeLanLinks(ArrayDeque()), scope)

            sync.syncAndWait() shouldBe ProducerState.Failed(SyncFailure.NOT_PAIRED)
        }
        scope.cancel()
    }

    @Test
    fun aReceiverThatCannotBeReachedIsUnreachable() {
        val scope = scope()
        runTest {
            // Paired, but no address is known and nothing is found on the network: no connection at all.
            val sync = producerSync(FakePeers(consumer()), FakeLanLinks(ArrayDeque()), scope)

            sync.syncAndWait() shouldBe ProducerState.Failed(SyncFailure.UNREACHABLE)
        }
        scope.cancel()
    }

    @Test
    fun aPhoneWithoutPhotoAccessSaysSoInsteadOfConnectionLost() {
        failureOf(MediaAccessDenied("The photo library is not accessible")) shouldBe SyncFailure.NO_MEDIA_ACCESS
        failureOf(IOException("The connection was reset")) shouldBe SyncFailure.CONNECTION_LOST
    }

    @Test
    fun aWaiterLeavingWhileAnotherWaitsDoesNotStopTheSync() {
        val scope = scope()
        runTest {
            val opening = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val sync = receivingSync(scope, heldSource(opening, release))
            val first = async { sync.syncAndWait() }
            opening.await()
            val second = async { sync.syncAndWait() }
            yield() // The second waiter joins the sync running now.
            first.cancel()
            yield()
            release.complete(Unit)

            val end = second.await() as ProducerState.Idle
            end.lastResult!!.cancelled shouldBe false
            end.lastResult.sent shouldBe 2
        }
        scope.cancel()
    }

    @Test
    fun theLastBackgroundWaiterLeavingStopsTheSync() {
        val scope = scope()
        runTest {
            val opening = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val sync = receivingSync(scope, heldSource(opening, release))
            val waiter = async { sync.syncAndWait() }
            opening.await()
            waiter.cancel()
            yield()
            val observer = async { sync.syncAndWait() }
            yield()
            release.complete(Unit)

            val end = observer.await() as ProducerState.Idle
            end.lastResult!!.cancelled shouldBe true
        }
        scope.cancel()
    }

    @Test
    fun aBackgroundWaiterLeavingAfterSyncNowDoesNotStopTheSync() {
        val scope = scope()
        runTest {
            val opening = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val sync = receivingSync(scope, heldSource(opening, release))
            val waiter = async { sync.syncAndWait() }
            opening.await()
            sync.syncNow() // The user asked for the sync running now: it's theirs.
            waiter.cancel()
            yield()
            val observer = async { sync.syncAndWait() }
            yield()
            release.complete(Unit)

            val end = observer.await() as ProducerState.Idle
            end.lastResult!!.cancelled shouldBe false
            end.lastResult.sent shouldBe 2
        }
        scope.cancel()
    }

    /** A paired receiver that takes whatever it's offered, over one connection the sync is handed. */
    private fun receivingSync(scope: CoroutineScope, source: MediaSource): ProducerSync {
        val connection = ConnectionPair(producerId, consumerId)
        scope.launch(ioDispatcher) {
            ConsumerSession(
                LocalDevice("Receiver", "0.0.0"),
                FakePeerRegistry(PairedPeer(producerId, "Test phone", DeviceRole.PRODUCER)),
                FakeReceivedLedger(),
                FakeMediaSink(),
                FakePairingGate(ByteString.EMPTY),
            ).serve(connection.consumerEnd)
        }
        val receiver = consumer().copy(lastAddress = "192.168.1.20:47420")
        val lan = FakeLanLinks(ArrayDeque(listOf(connection.producerEnd)))
        return producerSync(FakePeers(receiver), lan, scope, source)
    }

    /** Two photos; opening the first waits until [release] completes, so a test acts while the sync is running. */
    private fun heldSource(opening: CompletableDeferred<Unit>, release: CompletableDeferred<Unit>): MediaSource {
        val source = FakeMediaSource(
            listOf(FakeMedia("a", ByteArray(1000) { 1 }), FakeMedia("b", ByteArray(1000) { 2 })),
        )
        return object : MediaSource by source {
            override fun open(item: SourceItem): Source {
                opening.complete(Unit)
                runBlocking { release.await() }
                return source.open(item)
            }
        }
    }
}
