/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.sync.engine

import io.github.danyk20.mediasync.core.model.DeviceRole
import io.github.danyk20.mediasync.sync.engine.testing.ConnectionPair
import io.github.danyk20.mediasync.sync.engine.testing.FakeMediaSink
import io.github.danyk20.mediasync.sync.engine.testing.FakePairingGate
import io.github.danyk20.mediasync.sync.engine.testing.FakePeerRegistry
import io.github.danyk20.mediasync.sync.engine.testing.FakeReceivedLedger
import io.github.danyk20.mediasync.sync.engine.testing.deviceId
import io.github.danyk20.mediasync.sync.engine.testing.runBothSides
import io.github.danyk20.mediasync.sync.protocol.Bye
import io.github.danyk20.mediasync.sync.protocol.Hello
import io.github.danyk20.mediasync.sync.protocol.PROTOCOL_VERSION
import io.github.danyk20.mediasync.sync.protocol.WireRole
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import okio.ByteString.Companion.encodeUtf8

class ConsumerSessionTest {

    private val producerId = deviceId(1)
    private val consumerId = deviceId(2)
    private val token = "0123456789abcdef".encodeUtf8()
    private val local = LocalDevice("Test phone", "0.0.0-test")
    private val sink = FakeMediaSink(availableBytes = 4_321L)

    /** The free space a producer is told in Hello, when the consumer has [paired] it or not. */
    private fun freeSpaceTold(paired: Boolean): Long {
        val connection = ConnectionPair(producerId, consumerId)
        val registry = if (paired) {
            FakePeerRegistry(PairedPeer(producerId, "Anna's Pixel", DeviceRole.PRODUCER))
        } else {
            FakePeerRegistry()
        }
        val (told, _) = runBothSides(
            producer = {
                val channel = FrameChannel(connection.producerEnd)
                channel.send(Hello(PROTOCOL_VERSION, "Anna's Pixel", WireRole.PRODUCER, "1.0"))
                val hello = channel.expect<Hello>()
                channel.send(Bye())
                hello.freeSpaceBytes
            },
            consumer = {
                ConsumerSession(local, registry, FakeReceivedLedger(), sink, FakePairingGate(token))
                    .serve(connection.consumerEnd)
            },
        )
        return told.getOrThrow()
    }

    @Test
    fun unpairedProducerIsNotToldFreeSpace() {
        freeSpaceTold(paired = false) shouldBe 0L
    }

    @Test
    fun pairedProducerIsToldFreeSpace() {
        freeSpaceTold(paired = true) shouldBe 4_321L
    }

    @Test
    fun onFirstMessageRunsBeforePairingDecision() {
        val events = mutableListOf<String>()
        val gate = PairingGate {
            events += "decide"
            PairingDecision.ACCEPTED
        }
        val connection = ConnectionPair(producerId, consumerId)

        runBothSides(
            producer = { PairingClient(LocalDevice("Anna's Pixel", "1.0")).pair(connection.producerEnd, token) },
            consumer = {
                ConsumerSession(
                    local,
                    FakePeerRegistry(),
                    FakeReceivedLedger(),
                    sink,
                    gate,
                    onFirstMessage = { events += "first" },
                ).serve(connection.consumerEnd)
            },
        )

        events shouldBe listOf("first", "decide")
    }
}
