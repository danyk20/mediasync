/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.transport.channel

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import kotlin.random.Random
import kotlin.test.Test
import okio.ByteString.Companion.toByteString
import okio.IOException

/**
 * The byte streams over a message channel such as WebRTC's (PLAN §8.4), on one thread: the loopbacks deliver at once.
 * The tests that wait for another thread (a writer held back, a reader kept waiting) are in jvmTest.
 */
class ChannelStreamTest {

    @Test
    fun bytesArriveInOrderInMessagesOfAtMost64KiB() {
        val channel = Loopback()
        val receiver = ChannelStream(Loopback())
        channel.other = receiver
        val sender = ChannelStream(channel)
        val bytes = Random(1).nextBytes(3 * 1024 * 1024 + 123)

        sender.sink.write(bytes).flush()

        receiver.source.readByteArray(bytes.size.toLong()).toByteString() shouldBe bytes.toByteString()
        channel.sizes.max() shouldBeLessThanOrEqual 64 * 1024
        channel.sizes.sum() shouldBe bytes.size
    }

    @Test
    fun readsEndAfterWhatArrivedWhenTheOtherSideCloses() {
        val (a, b) = loopbackPair()

        a.sink.writeUtf8("last words").flush()
        a.close()

        b.source.readUtf8() shouldBe "last words"
        b.source.exhausted() shouldBe true
        shouldThrow<IOException> { a.sink.writeUtf8("more").flush() }
    }

    @Test
    fun aFailedChannelFailsReadsAndASilentOneTimesOut() {
        val (a, b) = loopbackPair(timeoutMillis = 100)

        shouldThrow<IOException> { b.source.readByte() }.message shouldBe
            "Nothing from the other phone for 100 ms"
        a.onClosed(IOException("ICE failed"))
        shouldThrow<IOException> { a.source.readByte() }.message shouldBe "ICE failed"
    }
}
