/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import okio.IOException

/**
 * The Swift side of internet sync on the iPhone (M11 F4, ADR 0010). The Worker protocol (signed requests, the sealed
 * mailbox, ICE servers, wake-ups) and Google's WebRTC live in Swift behind this small interface, so Kotlin/Native does
 * not need the JVM's protocol code. The sync engine calls these from its own threads; they block, and are never on the
 * main thread.
 *
 * Shaped for Objective-C: no generics and no suspension, and the byte arrays are plain. A device id is its 32 bytes, a
 * pair secret its 32 bytes. The phone's identity comes from the caller as an [IosRequestSigner]: the Swift side never
 * reads the Keychain itself, so it signs with the same key as the LAN code.
 */
interface IosInternetBridge {
    /**
     * Connects to the device [consumerId] through the Worker at [worker], with the pair's [pairSecret], as the phone
     * that [signer] identifies: opens the mailbox, wakes the consumer when it's offline, and sets up the WebRTC data
     * channel. Blocks up to [timeoutMillis]. `null` when there's no way to it now.
     */
    fun connect(
        worker: String,
        consumerId: ByteArray,
        pairSecret: ByteArray,
        signer: IosRequestSigner,
        timeoutMillis: Long,
    ): IosMessageChannel?

    /**
     * Reports the cumulative [relayedBytes] of [session] (16 random bytes, base64url) with the pair of [consumerId] to
     * the Worker (PLAN §8.5), signed by [signer]. `false` when it couldn't; the next report tries again.
     */
    fun reportRelayUsage(
        worker: String,
        consumerId: ByteArray,
        session: String,
        relayedBytes: Long,
        signer: IosRequestSigner,
    ): Boolean
}

/**
 * This phone's identity for signing requests to the Worker (ADR 0009), the same one the LAN code uses: the Kotlin side
 * holds the key, and Swift only asks for the certificate and for signatures.
 */
interface IosRequestSigner {
    /** The DER certificate of this phone's identity; its SHA-256 is the device id. */
    fun certificateDer(): ByteArray

    /**
     * Signs [data] with the identity's key: ECDSA over its SHA-256, as a DER signature.
     *
     * @throws IOException when the key cannot sign (the Keychain or the key is unusable).
     */
    @Throws(IOException::class)
    fun sign(data: ByteArray): ByteArray
}

/**
 * A WebRTC data channel to the paired device, as the Swift side holds it. Messages are whole and arrive in order.
 */
interface IosMessageChannel {
    /** Queues [message]; `false` once the channel is closing. */
    fun send(message: ByteArray): Boolean

    /** Bytes queued and not yet sent. */
    fun bufferedAmount(): Long

    /** Bytes that went through the Worker's relay, from the link's statistics. */
    fun relayedBytes(): Long

    /** Whether the link goes through the relay at all. */
    fun throughRelay(): Boolean

    fun close()

    /**
     * Where the channel's events go. Messages that arrived before this call are kept and delivered to [handler] now.
     */
    fun setHandler(handler: IosChannelHandler)
}

/**
 * The events of an [IosMessageChannel]. One interface with three methods rather than a `fun interface`: an Objective-C
 * caller implements all of them in one object.
 */
interface IosChannelHandler {
    fun onMessage(message: ByteArray)

    /** The queue changed: the new amount is read with [IosMessageChannel.bufferedAmount]. */
    fun onBufferedAmountChange()

    /** The channel closed; [error] says why when it failed. */
    fun onClosed(error: String?)
}
