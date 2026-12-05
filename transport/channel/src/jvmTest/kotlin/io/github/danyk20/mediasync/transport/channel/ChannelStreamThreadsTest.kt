/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.transport.channel

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread
import org.junit.jupiter.api.Test

/** The waits of [ChannelStream] that need another thread: a writer held back, a reader kept waiting. */
class ChannelStreamThreadsTest {

    @Test
    fun aWriterWaitsWhileTooMuchIsQueued() {
        val channel = Loopback()
        channel.other = ChannelStream(Loopback())
        val sender = ChannelStream(channel, highWaterBytes = 1_000)
        channel.queued = 5_000 // The radio hasn't caught up.
        val wrote = CountDownLatch(1)

        thread {
            sender.sink.write(ByteArray(10)).flush()
            wrote.countDown()
        }

        wrote.await(300, TimeUnit.MILLISECONDS) shouldBe false
        channel.queued = 0
        sender.onBufferedAmountChange()
        wrote.await(5, TimeUnit.SECONDS) shouldBe true
    }

    @Test
    fun aReaderWaitingForAReplyKeepsWaitingWhileItsOwnDataIsTaken() {
        // A big file over a slow upload: no reply comes until it's all there, but the queue keeps shrinking.
        val channel = Loopback()
        channel.other = ChannelStream(Loopback())
        val sender = ChannelStream(channel, timeoutMillis = 300)
        val reply = AtomicLong(-1)
        channel.queued = 4_000_000
        val reader = thread { reply.set(sender.source.readByte().toLong()) }

        repeat(10) {
            // 1 s, three times the timeout.
            Thread.sleep(100)
            val before = channel.queued
            channel.queued = before - 100_000
            sender.onBufferedAmountChange(previousAmount = before)
        }
        sender.onMessage(byteArrayOf(42))
        reader.join(5_000)

        reply.get() shouldBe 42
    }

    @Test
    fun aQueueThatOnlyGrowsIsntProgress() {
        val channel = Loopback()
        channel.other = ChannelStream(Loopback())
        val sender = ChannelStream(channel, timeoutMillis = 200)
        channel.queued = 1_000

        val failure = thread {
            repeat(5) {
                Thread.sleep(100)
                val before = channel.queued
                channel.queued = before + 1_000 // Ours, queued: the other device took nothing.
                sender.onBufferedAmountChange(previousAmount = before)
            }
        }
        shouldThrow<IOException> { sender.source.readByte() }
        failure.join()
    }
}
