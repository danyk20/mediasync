/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.transport.rendezvous

import io.github.danyk20.mediasync.core.model.DeviceRole
import io.github.danyk20.mediasync.sync.engine.ConsumerSession
import io.github.danyk20.mediasync.sync.engine.LocalDevice
import io.github.danyk20.mediasync.sync.engine.PairedPeer
import io.github.danyk20.mediasync.sync.engine.ProducerSession
import io.github.danyk20.mediasync.sync.engine.testing.FakeMedia
import io.github.danyk20.mediasync.sync.engine.testing.FakeMediaSink
import io.github.danyk20.mediasync.sync.engine.testing.FakeMediaSource
import io.github.danyk20.mediasync.sync.engine.testing.FakePairingGate
import io.github.danyk20.mediasync.sync.engine.testing.FakePeerRegistry
import io.github.danyk20.mediasync.sync.engine.testing.FakeReceivedLedger
import io.github.danyk20.mediasync.sync.engine.testing.FakeSentLedger
import io.github.danyk20.mediasync.sync.engine.testing.deviceId
import io.github.danyk20.mediasync.sync.engine.testing.runBothSides
import io.github.danyk20.mediasync.transport.channel.ChannelPeerConnection
import io.github.danyk20.mediasync.transport.channel.ChannelStream
import io.github.danyk20.mediasync.transport.channel.MessageChannel
import io.kotest.matchers.shouldBe
import kotlin.random.Random
import okio.ByteString.Companion.toByteString
import org.junit.jupiter.api.Test

/** The sync engine runs over a message channel's byte streams, both ways (PLAN §8.4). */
class ChannelSyncTest {

    /** Delivers each message to [other] at once. */
    private class Loopback : MessageChannel {
        lateinit var other: ChannelStream
        private var closed = false

        override fun send(message: ByteArray): Boolean {
            if (closed) return false
            other.onMessage(message)
            return true
        }

        override fun bufferedAmount() = 0L

        override fun close() {
            closed = true
            other.onClosed()
        }
    }

    @Test
    fun aWholeSyncRunsOverAChannel() {
        val aToB = Loopback()
        val bToA = Loopback()
        val producerSide = ChannelStream(aToB)
        val consumerSide = ChannelStream(bToA)
        aToB.other = consumerSide
        bToA.other = producerSide
        val producerId = deviceId(1)
        val consumerId = deviceId(2)
        val photos = List(5) { FakeMedia("p$it", Random(it).nextBytes(400_000)) }
        val sink = FakeMediaSink()
        val local = LocalDevice("Test phone", "test")

        val (sent, served) = runBothSides(
            producer = {
                ProducerSession(local, FakeMediaSource(photos), FakeSentLedger())
                    .sync(ChannelPeerConnection(consumerId, producerSide, "webrtc"))
            },
            consumer = {
                ConsumerSession(
                    local,
                    FakePeerRegistry(PairedPeer(producerId, "Producer", DeviceRole.PRODUCER)),
                    FakeReceivedLedger(),
                    sink,
                    FakePairingGate("one-time-token!!".encodeToByteArray().toByteString()),
                ).serve(ChannelPeerConnection(producerId, consumerSide, "webrtc"))
            },
        )

        sent.getOrThrow().sent shouldBe 5
        served.getOrThrow()
        sink.storedContents() shouldBe photos.map { it.bytes.toByteString() }.toSet()
    }
}
