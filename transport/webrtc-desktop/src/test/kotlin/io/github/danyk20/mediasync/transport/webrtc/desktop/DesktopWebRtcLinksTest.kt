/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.transport.webrtc.desktop

import io.github.danyk20.mediasync.core.model.DeviceId
import io.github.danyk20.mediasync.transport.PeerConnection
import io.github.danyk20.mediasync.transport.RelayCounter
import io.github.danyk20.mediasync.transport.rendezvous.FakeWorker
import io.github.danyk20.mediasync.transport.rendezvous.InternetPath
import io.github.danyk20.mediasync.transport.rendezvous.RendezvousSigner
import io.github.danyk20.mediasync.transport.rendezvous.Signal
import io.github.danyk20.mediasync.transport.rendezvous.SignalPipe
import io.github.danyk20.mediasync.transport.rendezvous.pairId
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import java.io.Closeable
import java.io.IOException
import java.net.URI
import java.security.MessageDigest
import java.util.concurrent.BlockingQueue
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.random.Random
import mockwebserver3.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test

/**
 * Two JVM phones, in one process, connected over real WebRTC on the loopback of this computer: the signals go through
 * [FakeWorker] as they do through a Worker, sealed. Needs the native library, which the build loads for this OS.
 */
class DesktopWebRtcLinksTest {

    private val consumer = RendezvousSigner(byteArrayOf(1, 1), { it.copyOf(SIGNATURE_BYTES) })
    private val producer = RendezvousSigner(byteArrayOf(2, 2), { it.copyOf(SIGNATURE_BYTES) })
    private val secret = ByteArray(32) { 7 }

    // No ICE servers: only the host addresses of this computer, which is all two phones on one Wi-Fi use.
    private val worker = FakeWorker(iceServers = "[]")
    private val server = MockWebServer().apply {
        dispatcher = worker
        start()
    }
    private val url = URI(server.url("/").toString())
    private val links = DesktopWebRtcLinks()
    private val timeouts = InternetPath.Timeouts(
        ready = WAIT,
        wake = WAIT,
        connect = CONNECT,
        retry = 50,
    )
    private val served = LinkedBlockingQueue<PeerConnection>()
    private val listening = mutableListOf<Closeable>()

    private fun listen() = InternetPath(consumer, links, timeouts = timeouts)
        .listen(url, mapOf(producer.deviceId to secret), null) { served.put(it) }
        .also { listening += it }

    private fun connect() = InternetPath(producer, links, timeouts = timeouts).connect(consumer.deviceId, url, secret)

    @AfterEach
    fun tearDown() {
        listening.forEach(Closeable::close)
        server.close()
    }

    @Test
    fun aSyncRunsBothWaysOverAWebRtcDataChannelBetweenTwoJvms() {
        listen()
        worker.awaitOnline(pairId(consumer.deviceId, producer.deviceId))

        connect().use { toConsumer ->
            val atConsumer = served.poll(CONNECT, TimeUnit.MILLISECONDS)!!
            val upstream = Random(1).nextBytes(MIB)
            val downstream = Random(2).nextBytes(MIB)
            toConsumer.sink.write(upstream).flush()
            atConsumer.sink.write(downstream).flush()

            sha256(atConsumer.source.readByteArray(MIB.toLong())) shouldBe sha256(upstream)
            sha256(toConsumer.source.readByteArray(MIB.toLong())) shouldBe sha256(downstream)
            toConsumer.peerId shouldBe consumer.deviceId
            atConsumer.peerId shouldBe producer.deviceId
            // Directly between the two: nothing went through a relay, and the statistics say so.
            (toConsumer as RelayCounter).throughRelay() shouldBe false
            toConsumer.relayedBytes() shouldBe 0
        }
    }

    @Test
    fun aBigFileArrivesWhole() {
        listen()
        worker.awaitOnline(pairId(consumer.deviceId, producer.deviceId))

        connect().use { toConsumer ->
            val atConsumer = served.poll(CONNECT, TimeUnit.MILLISECONDS)!!
            // Far more than the channel queues: the writer waits while the reader catches up.
            val payload = Random(3).nextBytes(BIG_FILE)
            val writer = thread { toConsumer.sink.write(payload).flush() }

            sha256(atConsumer.source.readByteArray(BIG_FILE.toLong())) shouldBe sha256(payload)
            writer.join(CONNECT)
        }
    }

    @Test
    fun aByeFromTheOtherPhoneFailsTheConnect() {
        // The offer and the other phone's signals go through plain queues here, so the test can send the Bye itself.
        val toConsumer = LinkedBlockingQueue<Signal>()
        val toProducer = LinkedBlockingQueue<Signal>()
        val producerSide = queuePipe(incoming = toProducer, sendTo = toConsumer)
        val pool = Executors.newSingleThreadExecutor()
        try {
            val attempt = pool.submit(
                Callable { links.connect(consumer.deviceId, emptyList(), producerSide, CONNECT) },
            )
            val offer = generateSequence { toConsumer.poll(WAIT, TimeUnit.MILLISECONDS) }
                .first { it is Signal.Offer } as Signal.Offer
            toProducer.put(Signal.Bye(offer.session))

            val failure = shouldThrow<ExecutionException> { attempt.get(CONNECT, TimeUnit.MILLISECONDS) }
            failure.cause.shouldBeInstanceOf<IOException>().message shouldBe "The other phone gave up"
        } finally {
            pool.shutdownNow()
        }
    }

    private fun queuePipe(incoming: BlockingQueue<Signal>, sendTo: BlockingQueue<Signal>) = object : SignalPipe {
        override val incoming: BlockingQueue<Signal> = incoming

        override fun send(signal: Signal) {
            sendTo.put(signal)
        }
    }

    private fun sha256(bytes: ByteArray): List<Byte> = MessageDigest.getInstance("SHA-256").digest(bytes).toList()

    private companion object {
        const val WAIT = 5_000L
        const val CONNECT = 30_000L
        const val SIGNATURE_BYTES = 8
        const val MIB = 1 shl 20
        const val BIG_FILE = 40 * MIB
    }
}
