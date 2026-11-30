/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

/**
 * The Swift side's stand-in: [connect] gives [channel] (or nothing), and every relay report is recorded.
 */
class FakeInternetBridge(private val channel: IosMessageChannel? = null) : IosInternetBridge {
    var connects = 0
    var lastWorker: String? = null
    var lastConsumerId: ByteArray? = null
    var lastPairSecret: ByteArray? = null
    var lastSigner: IosRequestSigner? = null
    var lastTimeoutMillis: Long? = null
    val reports = mutableListOf<Long>()
    val reportSigners = mutableListOf<IosRequestSigner>()

    override fun connect(
        worker: String,
        consumerId: ByteArray,
        pairSecret: ByteArray,
        signer: IosRequestSigner,
        timeoutMillis: Long,
    ): IosMessageChannel? {
        connects++
        lastWorker = worker
        lastConsumerId = consumerId
        lastPairSecret = pairSecret
        lastSigner = signer
        lastTimeoutMillis = timeoutMillis
        return channel
    }

    override fun reportRelayUsage(
        worker: String,
        consumerId: ByteArray,
        session: String,
        relayedBytes: Long,
        signer: IosRequestSigner,
    ): Boolean {
        reports += relayedBytes
        reportSigners += signer
        return true
    }
}

/** The stand-in identity: a fixed certificate, and a signature that is the message's length as one byte. */
class FakeRequestSigner : IosRequestSigner {
    override fun certificateDer(): ByteArray = byteArrayOf(0x30, 0x03, 0x02, 0x01, 0x01)

    override fun sign(data: ByteArray): ByteArray = byteArrayOf(data.size.toByte())
}

/**
 * One end of a data channel: what it sends arrives at its [peer] at once. Messages that arrive before a handler is set
 * wait for it, as the Swift side's do. [relayed] is what the link's statistics say.
 */
class FakeChannel : IosMessageChannel {
    lateinit var peer: FakeChannel
    var relayed = 0L
    var closed = false
    private var handler: IosChannelHandler? = null
    private val early = mutableListOf<ByteArray>()

    override fun send(message: ByteArray): Boolean {
        if (closed) return false
        peer.receive(message)
        return true
    }

    private fun receive(message: ByteArray) {
        val current = handler
        if (current == null) early += message else current.onMessage(message)
    }

    override fun bufferedAmount(): Long = 0

    override fun relayedBytes(): Long = relayed

    override fun throughRelay(): Boolean = relayed > 0

    override fun close() {
        if (closed) return
        closed = true
        handler?.onClosed(null)
    }

    override fun setHandler(handler: IosChannelHandler) {
        this.handler = handler
        early.forEach(handler::onMessage)
        early.clear()
    }
}

/** Two data channel ends, each the other's peer. */
fun fakeChannelPair(): Pair<FakeChannel, FakeChannel> {
    val a = FakeChannel()
    val b = FakeChannel()
    a.peer = b
    b.peer = a
    return a to b
}
