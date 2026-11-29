/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.desktop

import io.github.danyk20.mediasync.core.model.DeviceId
import io.github.danyk20.mediasync.transport.PeerConnection
import io.github.danyk20.mediasync.transport.rendezvous.FakeWorker
import io.github.danyk20.mediasync.transport.rendezvous.IceServer
import io.github.danyk20.mediasync.transport.rendezvous.PeerLinks
import io.github.danyk20.mediasync.transport.rendezvous.RendezvousSigner
import io.github.danyk20.mediasync.transport.rendezvous.Signal
import io.github.danyk20.mediasync.transport.rendezvous.SignalPipe
import io.github.danyk20.mediasync.transport.rendezvous.pairId
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import java.io.Closeable
import java.io.IOException
import java.net.URI
import mockwebserver3.MockWebServer
import okio.ByteString.Companion.toByteString
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test

class DesktopInternetLinksTest {
    private val signer = RendezvousSigner(byteArrayOf(3, 3), { it.copyOf(SIGNATURE_BYTES) })
    private val producer = RendezvousSigner(byteArrayOf(4, 4), { it.copyOf(SIGNATURE_BYTES) }).deviceId
    private val secret = ByteArray(32) { 9 }.toByteString()
    private val worker = FakeWorker()
    private val server = MockWebServer().apply {
        dispatcher = worker
        start()
    }
    private val url = URI(server.url("/").toString())
    private val listening = mutableListOf<Closeable>()

    /** Nothing is offered in these tests: the Worker's mailbox and pairs are what is checked. */
    private val silentLinks = object : PeerLinks {
        override fun connect(
            peer: DeviceId,
            iceServers: List<IceServer>,
            pipe: SignalPipe,
            timeoutMillis: Long,
        ): PeerConnection = throw IOException("No link in this test")

        override fun accept(
            peer: DeviceId,
            offer: Signal.Offer,
            iceServers: List<IceServer>,
            pipe: SignalPipe,
            timeoutMillis: Long,
        ): PeerConnection = throw IOException("No link in this test")
    }

    private fun links(native: Boolean = true) = DesktopInternetLinks(
        signerOf = { signer },
        links = silentLinks,
        nativeAvailable = { native },
    )

    @AfterEach
    fun tearDown() {
        listening.forEach(Closeable::close)
        server.close()
    }

    @Test
    fun internetSyncIsOffWithoutTheWebRtcLibrary() {
        links(native = false).allowed() shouldBe false
    }

    @Test
    fun internetSyncIsOnWhereTheWebRtcLibraryLoads() {
        links(native = true).allowed() shouldBe true
    }

    @Test
    fun aComputerHasNoWakeUpToCheck() {
        shouldThrow<IOException> { links().wakeCheck(url.toString(), producer) }
    }

    @Test
    fun listeningRegistersThePairAtTheWorkerAndOpensItsMailbox() {
        listening += links().listen(url.toString(), mapOf(producer to secret)) { }
        worker.awaitOnline(pairId(signer.deviceId, producer))

        worker.registered shouldBe setOf(pairId(signer.deviceId, producer))
        // No FCM token on a computer: the registration says nothing about a push.
        worker.registrations.single().contains("fcmToken") shouldBe false
    }

    @Test
    fun theRelayUsageIsReadAsThePairWithTheProducer() {
        listening += links().listen(url.toString(), mapOf(producer to secret)) { }
        worker.awaitOnline(pairId(signer.deviceId, producer))

        val usage = links().relayUsage(url.toString(), producer)

        usage.usedBytes shouldBe 312_000_000_000L
        usage.available shouldBe true
    }
}

private const val SIGNATURE_BYTES = 8
