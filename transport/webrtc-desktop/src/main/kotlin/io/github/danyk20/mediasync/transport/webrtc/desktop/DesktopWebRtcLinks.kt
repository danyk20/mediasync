/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.transport.webrtc.desktop

import dev.onvoid.webrtc.CreateSessionDescriptionObserver
import dev.onvoid.webrtc.PeerConnectionFactory
import dev.onvoid.webrtc.PeerConnectionObserver
import dev.onvoid.webrtc.RTCAnswerOptions
import dev.onvoid.webrtc.RTCConfiguration
import dev.onvoid.webrtc.RTCContinualGatheringPolicy
import dev.onvoid.webrtc.RTCDataChannel
import dev.onvoid.webrtc.RTCDataChannelBuffer
import dev.onvoid.webrtc.RTCDataChannelInit
import dev.onvoid.webrtc.RTCDataChannelObserver
import dev.onvoid.webrtc.RTCDataChannelState
import dev.onvoid.webrtc.RTCIceCandidate
import dev.onvoid.webrtc.RTCIceConnectionState
import dev.onvoid.webrtc.RTCIceServer
import dev.onvoid.webrtc.RTCOfferOptions
import dev.onvoid.webrtc.RTCPeerConnection
import dev.onvoid.webrtc.RTCSdpType
import dev.onvoid.webrtc.RTCSessionDescription
import dev.onvoid.webrtc.SetSessionDescriptionObserver
import io.github.danyk20.mediasync.core.model.DeviceId
import io.github.danyk20.mediasync.transport.PeerConnection as SyncConnection
import io.github.danyk20.mediasync.transport.RelayCounter
import io.github.danyk20.mediasync.transport.rendezvous.ChannelPeerConnection
import io.github.danyk20.mediasync.transport.rendezvous.ChannelStream
import io.github.danyk20.mediasync.transport.rendezvous.IceServer
import io.github.danyk20.mediasync.transport.rendezvous.MessageChannel
import io.github.danyk20.mediasync.transport.rendezvous.PeerLinks
import io.github.danyk20.mediasync.transport.rendezvous.Signal
import io.github.danyk20.mediasync.transport.rendezvous.SignalPipe
import java.io.IOException
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Internet sync's connection on the desktop (PLAN §8.4): the same WebRTC as the phones' (`transport:webrtc`), over
 * webrtc-java. One ordered, reliable data channel carries an ordinary sync session, so the sync engine runs as on
 * Wi-Fi. The signals that set it up are sealed with the pair's key, which also vouches for the DTLS fingerprints in
 * them: nobody in between can take part.
 *
 * Every native call happens here, behind [WebRtcNative.available]: without the library, connecting fails with an
 * [IOException] and nothing else in the app is affected.
 */
class DesktopWebRtcLinks : PeerLinks {
    private val factory: PeerConnectionFactory by lazy { WebRtcNative.newFactory() }

    /** As the producer: offers, and returns the connection once its data channel is open. Blocks. */
    override fun connect(
        peer: DeviceId,
        iceServers: List<IceServer>,
        pipe: SignalPipe,
        timeoutMillis: Long,
    ): SyncConnection {
        requireNative()
        val session = UUID.randomUUID().toString()
        val attempt = Attempt(peer, session, iceServers, pipe)
        attempt.startAsOfferer()
        return attempt.await(timeoutMillis)
    }

    /** As the consumer: answers [offer] and returns the connection once the producer's data channel is open. Blocks. */
    override fun accept(
        peer: DeviceId,
        offer: Signal.Offer,
        iceServers: List<IceServer>,
        pipe: SignalPipe,
        timeoutMillis: Long,
    ): SyncConnection {
        requireNative()
        val attempt = Attempt(peer, offer.session, iceServers, pipe)
        attempt.startAsAnswerer(offer)
        return attempt.await(timeoutMillis)
    }

    private fun requireNative() {
        if (!WebRtcNative.available) {
            throw IOException("WebRTC isn't available on this computer: ${WebRtcNative.failure}", WebRtcNative.failure)
        }
    }

    /** One attempt to connect, until its data channel opens or it gives up. */
    private inner class Attempt(
        private val peer: DeviceId,
        private val session: String,
        iceServers: List<IceServer>,
        private val pipe: SignalPipe,
    ) {
        private val opened = CountDownLatch(1)

        @Volatile
        private var channel: RTCDataChannel? = null

        @Volatile
        private var failure: String? = null
        private var stream: ChannelStream? = null
        private val closed = AtomicBoolean()
        private val connection: RTCPeerConnection = checkNotNull(
            factory.createPeerConnection(
                RTCConfiguration().apply {
                    this.iceServers = iceServers.map { it.toWebRtc() }
                    continualGatheringPolicy = RTCContinualGatheringPolicy.GATHER_ONCE
                },
                Events(),
            ),
        ) { "WebRTC couldn't create a connection" }

        fun startAsOfferer() {
            adopt(connection.createDataChannel(CHANNEL, RTCDataChannelInit().apply { ordered = true }))
            connection.createOffer(
                RTCOfferOptions(),
                created { offer ->
                    connection.setLocalDescription(offer, done())
                    pipe.send(Signal.Offer(session, offer.sdp))
                },
            )
            relaySignals()
        }

        fun startAsAnswerer(offer: Signal.Offer) {
            connection.setRemoteDescription(
                RTCSessionDescription(RTCSdpType.OFFER, offer.sdp),
                done {
                    connection.createAnswer(
                        RTCAnswerOptions(),
                        created { answer ->
                            connection.setLocalDescription(answer, done())
                            pipe.send(Signal.Answer(session, answer.sdp))
                        },
                    )
                },
            )
            relaySignals()
        }

        /** Applies the other phone's answer and candidates as they come, until connected or given up. */
        private fun relaySignals() = Thread({
            while (opened.count > 0 && failure == null) {
                // Signals from an earlier attempt are ignored.
                pipe.incoming.poll(POLL_MILLIS, TimeUnit.MILLISECONDS)?.takeIf { it.session == session }?.let(::apply)
            }
        }, "mediasync-webrtc-signals").apply { isDaemon = true }.start()

        private fun apply(signal: Signal) = when (signal) {
            is Signal.Answer ->
                connection.setRemoteDescription(RTCSessionDescription(RTCSdpType.ANSWER, signal.sdp), done())

            is Signal.Candidate ->
                connection.addIceCandidate(RTCIceCandidate(signal.sdpMid, signal.sdpMLineIndex, signal.candidate))

            is Signal.Bye -> fail("The other phone gave up")

            is Signal.Offer -> Unit // Only one offer per attempt.
        }

        fun await(timeoutMillis: Long): SyncConnection {
            val ready = opened.await(timeoutMillis, TimeUnit.MILLISECONDS)
            val open = stream
            if (!ready || open == null || failure != null) {
                pipe.send(Signal.Bye(session))
                close()
                throw IOException(failure ?: "No WebRTC connection within $timeoutMillis ms")
            }
            return Link(ChannelPeerConnection(peer, open, REMOTE_ADDRESS))
        }

        /** The open connection; it counts what goes through the relay (PLAN §8.5) from WebRTC's statistics. */
        private inner class Link(private val channel: ChannelPeerConnection) :
            SyncConnection by channel,
            RelayCounter {
            @Volatile
            private var lastRelayed = 0L

            override fun relayedBytes(): Long {
                stats()?.let { lastRelayed = relayedBytes(it) }
                return lastRelayed
            }

            override fun throughRelay(): Boolean = stats()?.let { relayedPair(it) != null } ?: false
        }

        /** WebRTC's statistics, by id; `null` once closed or if they don't come in time. */
        private fun stats(): Map<String, StatEntry>? {
            if (closed.get()) return null
            val report = AtomicReference<Map<String, StatEntry>?>()
            val done = CountDownLatch(1)
            val asked = runCatching {
                connection.getStats { report.set(it.toEntries()).also { done.countDown() } }
            }
            if (asked.isFailure || !done.await(STATS_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)) return null
            return report.get()
        }

        private fun adopt(dataChannel: RTCDataChannel) {
            channel = dataChannel
            val stream = ChannelStream(Channel(dataChannel)).also { stream = it }
            dataChannel.registerObserver(
                object : RTCDataChannelObserver {
                    // The native side reports how much left the queue: a decrease, so the writer may go on.
                    override fun onBufferedAmountChange(sentDataSize: Long) = stream.onBufferedAmountChange(null)

                    override fun onStateChange() {
                        when (dataChannel.state) {
                            RTCDataChannelState.OPEN -> opened.countDown()
                            RTCDataChannelState.CLOSED -> stream.onClosed()
                            else -> Unit
                        }
                    }

                    override fun onMessage(buffer: RTCDataChannelBuffer) {
                        // The buffer's memory is freed once this returns: the bytes are copied out here.
                        val bytes = ByteArray(buffer.data.remaining())
                        buffer.data.get(bytes)
                        stream.onMessage(bytes)
                    }
                },
            )
        }

        private fun fail(reason: String) {
            failure = reason
            stream?.onClosed(IOException(reason))
            opened.countDown()
        }

        /** Closes and frees the native connection, once. */
        private fun close() {
            if (!closed.compareAndSet(false, true)) return
            channel?.let { dataChannel ->
                dataChannel.unregisterObserver()
                dataChannel.close()
                dataChannel.dispose()
            }
            connection.close() // Closes it; the native connection is freed once this returns.
        }

        private inner class Channel(private val dataChannel: RTCDataChannel) : MessageChannel {
            override fun send(message: ByteArray): Boolean = runCatching {
                dataChannel.send(RTCDataChannelBuffer(ByteBuffer.wrap(message), true))
            }.isSuccess

            override fun bufferedAmount(): Long = dataChannel.bufferedAmount

            override fun close() = this@Attempt.close()
        }

        private inner class Events : PeerConnectionObserver {
            override fun onIceCandidate(candidate: RTCIceCandidate) =
                pipe.send(Signal.Candidate(session, candidate.sdpMid, candidate.sdpMLineIndex, candidate.sdp))

            override fun onDataChannel(dataChannel: RTCDataChannel) = adopt(dataChannel)

            override fun onIceConnectionChange(state: RTCIceConnectionState) {
                if (state == RTCIceConnectionState.FAILED) fail("WebRTC found no way between the phones")
                if (state == RTCIceConnectionState.CLOSED) stream?.onClosed()
            }
        }

        private fun created(then: (RTCSessionDescription) -> Unit) = object : CreateSessionDescriptionObserver {
            override fun onSuccess(description: RTCSessionDescription) = then(description)

            override fun onFailure(error: String) = fail("WebRTC couldn't describe the session: $error")
        }

        private fun done(then: () -> Unit = {}) = object : SetSessionDescriptionObserver {
            override fun onSuccess() = then()

            override fun onFailure(error: String) = fail("WebRTC couldn't apply a session description: $error")
        }
    }

    private companion object {
        const val CHANNEL = "mediasync"
        const val REMOTE_ADDRESS = "webrtc"
        const val POLL_MILLIS = 200L
        const val STATS_TIMEOUT_MILLIS = 5_000L
    }
}

private fun IceServer.toWebRtc(): RTCIceServer {
    val server = RTCIceServer()
    server.urls = urls
    server.username = username
    server.password = credential
    return server
}
