/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.transport.channel

import io.github.danyk20.mediasync.core.model.DeviceId
import io.github.danyk20.mediasync.core.util.Lock
import io.github.danyk20.mediasync.core.util.monotonicNanos
import io.github.danyk20.mediasync.transport.PeerConnection
import okio.Buffer
import okio.BufferedSink
import okio.BufferedSource
import okio.IOException
import okio.Sink
import okio.Source
import okio.Timeout
import okio.buffer

/** A channel of whole messages, such as a WebRTC data channel (PLAN §8.4). */
interface MessageChannel {
    /** Queues [message]; `false` once the channel is closing. */
    fun send(message: ByteArray): Boolean

    /** Bytes queued and not yet sent: the writer waits while there are too many. */
    fun bufferedAmount(): Long

    fun close()
}

/**
 * The byte streams the sync engine reads and writes, over a [MessageChannel], as over TCP: writes go out in messages of
 * at most [maxMessageBytes], waiting while [highWaterBytes] are queued; received messages are read in order.
 *
 * It gives up after [timeoutMillis] in which nothing moved either way: nothing arrived, and nothing queued left. A
 * reader that waits for a reply while its own side sends a big file over a slow link keeps waiting, as on TCP.
 *
 * The channel's callbacks feed it: [onMessage], [onBufferedAmountChange] and [onClosed]. Its waits block the calling
 * thread, so the callbacks must come from another thread, as WebRTC's do.
 */
class ChannelStream(
    private val channel: MessageChannel,
    private val maxMessageBytes: Int = MAX_MESSAGE_BYTES,
    private val highWaterBytes: Long = HIGH_WATER_BYTES,
    private val timeoutMillis: Long = TIMEOUT_MILLIS,
    /**
     * Most bytes received and not yet read. WebRTC gives no way to hold back the sender, so a reader that falls this
     * far behind fails the stream rather than letting memory grow until it runs out.
     */
    private val maxBufferedBytes: Long = MAX_BUFFERED_BYTES,
) {
    private val lock = Lock()
    private val incoming = Buffer()
    private var closed = false
    private var failure: IOException? = null

    /** When something last moved either way: a message arrived, or some of what was queued left. */
    private var lastMoved = monotonicNanos()

    fun onMessage(message: ByteArray) {
        val overflowed = lock.withLock {
            if (closed) return@withLock false
            if (incoming.size + message.size > maxBufferedBytes) {
                closed = true
                failure = IOException(
                    "The other device sent more than ${describeLimit()} faster than it was read",
                )
                incoming.clear()
                lock.signalAll()
                return@withLock true
            }
            incoming.write(message)
            lastMoved = monotonicNanos()
            lock.signalAll()
            false
        }
        // Outside the lock: closing the channel may call back into this stream.
        if (overflowed) channel.close()
    }

    private fun describeLimit(): String =
        if (maxBufferedBytes >= BYTES_PER_MIB) "${maxBufferedBytes / BYTES_PER_MIB} MiB" else "$maxBufferedBytes bytes"

    /**
     * The channel's queue changed from [previousAmount] (`null`: not known): when it shrank, the other device took some
     * of it, and a waiting writer may go on.
     */
    fun onBufferedAmountChange(previousAmount: Long? = null) = lock.withLock {
        if (previousAmount == null || channel.bufferedAmount() < previousAmount) lastMoved = monotonicNanos()
        lock.signalAll()
    }

    /** Nanoseconds left before giving up: [timeoutMillis] after something last moved. */
    private fun timeLeft(): Long = lastMoved + timeoutMillis * NANOS_PER_MILLI - monotonicNanos()

    /** Waits up to [nanos] for a callback. [Lock.await] takes whole milliseconds, rounded up so it never spins. */
    private fun waitFor(nanos: Long) {
        lock.await(maxOf(1L, (nanos + NANOS_PER_MILLI - 1) / NANOS_PER_MILLI))
    }

    /** The channel closed; with [error] when it failed. Reads end after what arrived before. */
    fun onClosed(error: IOException? = null) = lock.withLock {
        closed = true
        if (failure == null) failure = error
        lock.signalAll()
    }

    val source: BufferedSource = Incoming().buffer()

    val sink: BufferedSink = Outgoing().buffer()

    fun close() {
        onClosed()
        channel.close()
    }

    private inner class Incoming : Source {
        override fun read(sink: Buffer, byteCount: Long): Long = lock.withLock {
            while (incoming.size == 0L) {
                if (closed) {
                    failure?.let { throw it }
                    return@withLock -1L
                }
                val left = timeLeft()
                if (left <= 0) throw IOException("Nothing from the other device for $timeoutMillis ms")
                waitFor(left)
            }
            incoming.read(sink, minOf(byteCount, incoming.size))
        }

        override fun timeout(): Timeout = Timeout.NONE

        override fun close() = this@ChannelStream.close()
    }

    private inner class Outgoing : Sink {
        private val pending = Buffer()

        override fun write(source: Buffer, byteCount: Long) {
            pending.write(source, byteCount)
            while (pending.size >= maxMessageBytes) send(maxMessageBytes.toLong())
        }

        override fun flush() {
            if (pending.size > 0) send(pending.size)
        }

        private fun send(byteCount: Long) {
            awaitRoom()
            if (!channel.send(pending.readByteArray(byteCount))) throw IOException("The connection closed")
        }

        /** Waits while too much is queued; checks again now and then, in case a callback never comes. */
        private fun awaitRoom() = lock.withLock {
            while (!closed && channel.bufferedAmount() > highWaterBytes) {
                val left = timeLeft()
                if (left <= 0) throw IOException("The other device took nothing for $timeoutMillis ms")
                waitFor(minOf(left, RECHECK_MILLIS * NANOS_PER_MILLI))
            }
            if (closed) throw failure ?: IOException("The connection closed")
        }

        override fun timeout(): Timeout = Timeout.NONE

        override fun close() = this@ChannelStream.close()
    }

    private companion object {
        /** Well under the 256 KiB WebRTC data channels deliver in one message everywhere. */
        const val MAX_MESSAGE_BYTES = 64 * 1024
        const val HIGH_WATER_BYTES = 4L * 1024 * 1024

        /** Normal traffic stays near one message plus the sender's high-water mark, far below this. */
        const val MAX_BUFFERED_BYTES = 64L * 1024 * 1024
        const val BYTES_PER_MIB = 1024L * 1024
        const val TIMEOUT_MILLIS = 60_000L
        const val RECHECK_MILLIS = 50L
        const val NANOS_PER_MILLI = 1_000_000L
    }
}

/** A connection to the paired phone over a [ChannelStream]; the pair's mailbox vouches for [peerId] (ADR 0009). */
class ChannelPeerConnection(
    override val peerId: DeviceId,
    private val stream: ChannelStream,
    override val remoteAddress: String,
) : PeerConnection {
    override val source: BufferedSource get() = stream.source
    override val sink: BufferedSink get() = stream.sink

    override fun close() = stream.close()
}
