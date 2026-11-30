/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import io.github.danyk20.mediasync.core.model.DeviceId
import io.github.danyk20.mediasync.core.util.Lock
import io.github.danyk20.mediasync.sync.android.InternetLinks
import io.github.danyk20.mediasync.sync.android.RelayUsage
import io.github.danyk20.mediasync.transport.PeerConnection
import io.github.danyk20.mediasync.transport.RelayCounter
import io.github.danyk20.mediasync.transport.channel.ChannelPeerConnection
import io.github.danyk20.mediasync.transport.channel.ChannelStream
import io.github.danyk20.mediasync.transport.channel.MessageChannel
import kotlin.random.Random
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okio.ByteString
import okio.ByteString.Companion.decodeHex
import okio.ByteString.Companion.toByteString
import okio.Closeable
import okio.IOException

/**
 * Internet sync for the iPhone as a sending phone (M11 F4, docs/PLAN.md §8.4): it only connects out, through the
 * receiving phone's Worker, and never listens. The connection itself is made by the Swift side ([bridge]); this class
 * wraps its data channel as the sync engine's stream and does the relay accounting that the computers' and Android's
 * producers do (PLAN §8.5): the relayed bytes are reported to the Worker once a minute, and once more when the
 * connection closes.
 *
 * Allowed on a Wi-Fi or wired network that isn't constrained (the same rule as the local network), and on mobile data
 * only when [mobileDataAllowed] says so (the shared "internet sync over mobile data" setting, off at first). A
 * constrained path is refused either way.
 *
 * @param signer this phone's identity, which the bridge signs the Worker requests with.
 * @param scope runs the minute-by-minute reports; a connection's reports stop when it closes.
 * @param mobileDataAllowed whether internet sync may also run over mobile data now.
 */
class IosInternetLinks(
    private val network: NetworkMonitor,
    private val bridge: IosInternetBridge,
    private val signer: IosRequestSigner,
    private val scope: CoroutineScope,
    private val mobileDataAllowed: () -> Boolean = { false },
    private val connectTimeoutMillis: Long = CONNECT_TIMEOUT_MILLIS,
    private val relayReportMillis: Long = RELAY_REPORT_MILLIS,
    private val nowMillis: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : InternetLinks {
    override fun allowed(): Boolean {
        if (network.syncAllowed()) return true
        val state = network.state.value
        return state.satisfied && state.onCellular && !state.constrained && mobileDataAllowed()
    }

    override fun connect(consumer: DeviceId, worker: String, pairSecret: ByteString): PeerConnection {
        val consumerId = consumer.hex.decodeHex().toByteArray()
        val timeout = BackgroundDeadline.connectTimeoutMillis(connectTimeoutMillis, nowMillis())
        val channel = bridge.connect(worker, consumerId, pairSecret.toByteArray(), signer, timeout)
            ?: throw IOException("No way to the receiving device")
        val wrapper = ChannelBridge(channel)
        val stream = ChannelStream(wrapper)
        wrapper.stream = stream
        channel.setHandler(wrapper)
        val connection = ChannelPeerConnection(consumer, stream, REMOTE_ADDRESS)
        return ReportingConnection(connection, channel, worker, consumerId)
    }

    /** A phone that sends accepts no connections, so there is nothing to listen for. */
    override fun listen(worker: String, pairs: Map<DeviceId, ByteString>, serve: (PeerConnection) -> Unit): Closeable =
        object : Closeable {
            override fun close() = Unit
        }

    override fun relayUsage(worker: String, producer: DeviceId): RelayUsage =
        throw IOException("A sending phone asks for no relay usage")

    /**
     * The sender's connection: its channel is closed with it, and meanwhile it reports the bytes that went through the
     * Worker's relay (PLAN §8.5), once a minute and at the end.
     */
    private inner class ReportingConnection(
        private val connection: PeerConnection,
        private val channel: IosMessageChannel,
        private val worker: String,
        private val consumerId: ByteArray,
    ) : PeerConnection by connection,
        RelayCounter {
        /** The Worker tells sessions apart by this: 16 random bytes, base64url. */
        private val session = Random.nextBytes(SESSION_BYTES).toByteString().base64Url()
        private val reportLock = Lock()
        private var reported = 0L
        private val reporting = scope.launch {
            while (true) {
                delay(relayReportMillis)
                report()
            }
        }

        override fun relayedBytes(): Long = channel.relayedBytes()

        override fun throughRelay(): Boolean = channel.throughRelay()

        /** Reports what is new since the last report that the Worker took. */
        private fun report() = reportLock.withLock {
            val relayed = channel.relayedBytes()
            if (relayed > reported && bridge.reportRelayUsage(worker, consumerId, session, relayed, signer)) {
                reported = relayed
            }
        }

        override fun close() {
            reporting.cancel()
            try {
                report()
            } finally {
                connection.close()
            }
        }
    }

    /**
     * Presents an [IosMessageChannel] as the engine's [MessageChannel], and takes its events for the [stream]. It
     * remembers the queue's last amount, so that the stream can tell when the other phone took some of it.
     */
    private class ChannelBridge(private val channel: IosMessageChannel) :
        MessageChannel,
        IosChannelHandler {
        lateinit var stream: ChannelStream

        private val amount = Lock()
        private var lastAmount = 0L

        override fun send(message: ByteArray): Boolean {
            val sent = channel.send(message)
            val now = channel.bufferedAmount()
            amount.withLock { lastAmount = now }
            return sent
        }

        override fun bufferedAmount(): Long = channel.bufferedAmount()

        override fun close() = channel.close()

        override fun onMessage(message: ByteArray) = stream.onMessage(message)

        override fun onBufferedAmountChange() {
            val now = channel.bufferedAmount()
            val before = amount.withLock { lastAmount.also { lastAmount = now } }
            stream.onBufferedAmountChange(before)
        }

        override fun onClosed(error: String?) = stream.onClosed(error?.let { IOException(it) })
    }

    private companion object {
        const val CONNECT_TIMEOUT_MILLIS = 45_000L
        const val RELAY_REPORT_MILLIS = 60_000L
        const val SESSION_BYTES = 16

        /** What the sync engine shows for a connection: the Worker's relay is the way, as in the Wi-Fi connections. */
        const val REMOTE_ADDRESS = "webrtc"
    }
}
