/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.transport.channel

/** Delivers each message to [other] at once, on the calling thread; records their sizes. */
internal class Loopback : MessageChannel {
    lateinit var other: ChannelStream
    val sizes = mutableListOf<Int>()

    /** Set by the test: what the radio still has queued. Read by the writer's thread, so it's volatile on the JVM. */
    @kotlin.concurrent.Volatile
    var queued: Long = 0

    @kotlin.concurrent.Volatile
    var closed = false

    override fun send(message: ByteArray): Boolean {
        if (closed) return false
        sizes += message.size
        other.onMessage(message)
        return true
    }

    override fun bufferedAmount() = queued

    override fun close() {
        closed = true
        other.onClosed()
    }
}

/** Two streams wired to each other by loopbacks, so what one writes the other reads. */
internal fun loopbackPair(timeoutMillis: Long = 10_000): Pair<ChannelStream, ChannelStream> {
    val aToB = Loopback()
    val bToA = Loopback()
    val a = ChannelStream(aToB, timeoutMillis = timeoutMillis)
    val b = ChannelStream(bToA, timeoutMillis = timeoutMillis)
    aToB.other = b
    bToA.other = a
    return a to b
}
