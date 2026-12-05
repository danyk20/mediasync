/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.sync.android

import io.kotest.matchers.shouldBe
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test

class ConsumerReceiverLimitsJvmTest {

    @Test
    fun aLanSessionCapAdmitsItsLimitAndAgainOnceASessionLeaves() {
        val cap = LanSessionCap(2)

        cap.tryEnter() shouldBe true
        cap.tryEnter() shouldBe true
        cap.tryEnter() shouldBe false

        cap.leave()
        cap.tryEnter() shouldBe true
    }

    @Test
    fun aConnectionSilentPastTheTimeoutIsClosed() {
        val closed = AtomicBoolean(false)

        runBlocking {
            watchForFirstMessage(millis = 20, arrived = { false }) { closed.set(true) }.join()
        }

        closed.get() shouldBe true
    }

    @Test
    fun aConnectionThatSpokeInTimeIsLeftOpen() {
        val closed = AtomicBoolean(false)

        runBlocking {
            watchForFirstMessage(millis = 20, arrived = { true }) { closed.set(true) }.join()
        }

        closed.get() shouldBe false
    }

    @Test
    fun aWatchEndedWhenTheSessionEndsNeverCloses() {
        val closed = AtomicBoolean(false)

        runBlocking {
            val watchdog = watchForFirstMessage(millis = 60_000, arrived = { false }) { closed.set(true) }
            watchdog.cancel()
            watchdog.join()
        }

        closed.get() shouldBe false
    }
}
