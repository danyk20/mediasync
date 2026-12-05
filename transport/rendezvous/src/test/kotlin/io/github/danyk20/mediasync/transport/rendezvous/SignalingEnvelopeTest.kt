/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.transport.rendezvous

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

/** Version 2 signaling envelopes: the role, the clock window, replay, and the legacy switch. */
class SignalingEnvelopeTest {

    private val secret = ByteArray(32) { it.toByte() }
    private val now = 1_765_000_000_000L
    private val message = "v=0 offer".encodeToByteArray()

    @Test
    fun aVersionTwoMessageOpensForItsSenderRoleAndTheClock() {
        val cipher = SignalingCipher(secret, "pair-a", clock = { now })
        val sealed = cipher.sealV2(message, SignalingRole.PRODUCER, now, nonce(1))

        cipher.open(sealed, SignalingRole.PRODUCER).decodeToString() shouldBe "v=0 offer"
        SignalingCipher(secret, "pair-a").open(sealed, SignalingRole.PRODUCER, nowMillis = now + 1_000) shouldBe message
    }

    @Test
    fun sealingWritesVersionTwo() {
        SignalingCipher(secret, "pair-a", clock = { now }).seal(message, SignalingRole.PRODUCER).first() shouldBe 2
    }

    @Test
    fun aProducerSealedMessageOpensAtTheConsumerExpectingAProducer() {
        val sealed = SignalingCipher(secret, "pair-a", clock = { now }).seal(message, SignalingRole.PRODUCER)

        SignalingCipher(secret, "pair-a", clock = { now }).open(sealed, SignalingRole.PRODUCER) shouldBe message
    }

    @Test
    fun aConsumerSealedMessageOpensAtTheProducerExpectingAConsumer() {
        val sealed = SignalingCipher(secret, "pair-a", clock = { now }).seal(message, SignalingRole.CONSUMER)

        SignalingCipher(secret, "pair-a", clock = { now }).open(sealed, SignalingRole.CONSUMER) shouldBe message
    }

    @Test
    fun aProducerSealedMessageDoesNotOpenAsConsumerSealed() {
        val sealed = SignalingCipher(secret, "pair-a", clock = { now }).seal(message, SignalingRole.PRODUCER)

        rejectionOf {
            SignalingCipher(secret, "pair-a", clock = { now }).open(sealed, SignalingRole.CONSUMER)
        } shouldBe SignalingRejection.AUTH_FAILED
    }

    @Test
    fun theSameSealedBytesOpenedTwiceAreAReplay() {
        val cipher = SignalingCipher(secret, "pair-a", clock = { now })
        val sealed = cipher.sealV2(message, SignalingRole.PRODUCER, now, nonce(2))

        cipher.open(sealed, SignalingRole.PRODUCER)

        rejectionOf { cipher.open(sealed, SignalingRole.PRODUCER) } shouldBe SignalingRejection.REPLAY
    }

    @Test
    fun aTimestampMoreThanTheWindowAwayIsSkew() {
        val cipher = SignalingCipher(secret, "pair-a")
        val sealed = cipher.sealV2(message, SignalingRole.PRODUCER, now, nonce(3))

        rejectionOf { cipher.open(sealed, SignalingRole.PRODUCER, now - WINDOW_MILLIS - 1) } shouldBe
            SignalingRejection.SKEW
        rejectionOf { cipher.open(sealed, SignalingRole.PRODUCER, now + WINDOW_MILLIS + 1) } shouldBe
            SignalingRejection.SKEW
    }

    @Test
    fun aTimestampExactlyTheWindowAwayIsAccepted() {
        val cipher = SignalingCipher(secret, "pair-a")
        val early = cipher.sealV2(message, SignalingRole.PRODUCER, now, nonce(4))
        val late = cipher.sealV2(message, SignalingRole.PRODUCER, now, nonce(5))

        cipher.open(early, SignalingRole.PRODUCER, now + WINDOW_MILLIS) shouldBe message
        cipher.open(late, SignalingRole.PRODUCER, now - WINDOW_MILLIS) shouldBe message
    }

    @Test
    fun aMessageReflectedToItsSenderIsAuthFailed() {
        val cipher = SignalingCipher(secret, "pair-a")
        val sealed = cipher.sealV2(message, SignalingRole.PRODUCER, now, nonce(6))

        rejectionOf { cipher.open(sealed, SignalingRole.CONSUMER, now) } shouldBe SignalingRejection.AUTH_FAILED
    }

    @Test
    fun aVersionTwoMessageForAnotherPairIsAuthFailed() {
        val sealed = SignalingCipher(secret, "pair-a").sealV2(message, SignalingRole.PRODUCER, now, nonce(7))

        rejectionOf { SignalingCipher(secret, "pair-b").open(sealed, SignalingRole.PRODUCER, now) } shouldBe
            SignalingRejection.AUTH_FAILED
    }

    @Test
    fun aChangedTimestampByteIsAuthFailed() {
        val cipher = SignalingCipher(secret, "pair-a")
        val sealed = cipher.sealV2(message, SignalingRole.PRODUCER, now, nonce(8))
        val tampered = sealed.copyOf().also { it[8] = (it[8] + 1).toByte() } // The last byte of the timestamp.

        rejectionOf { cipher.open(tampered, SignalingRole.PRODUCER, now) } shouldBe SignalingRejection.AUTH_FAILED
    }

    @Test
    fun aVersionOneMessageOpensWhileLegacyIsAcceptedAndIsRefusedWithoutIt() {
        val sealed = SignalingCipher(secret, "pair-a").sealV1(message)

        SignalingCipher(secret, "pair-a").open(sealed, SignalingRole.PRODUCER) shouldBe message
        val refusing = SignalingCipher(secret, "pair-a", acceptLegacy = false)

        rejectionOf { refusing.open(sealed, SignalingRole.PRODUCER) } shouldBe
            SignalingRejection.LEGACY_REFUSED
    }

    @Test
    fun anUnknownOrEmptyVersionIsRefused() {
        val cipher = SignalingCipher(secret, "pair-a")
        val sealed = cipher.sealV2(message, SignalingRole.PRODUCER, now, nonce(9))

        rejectionOf { cipher.open(sealed.copyOf().also { it[0] = 3 }, SignalingRole.PRODUCER, now) } shouldBe
            SignalingRejection.VERSION_UNKNOWN
        rejectionOf { cipher.open(ByteArray(0), SignalingRole.PRODUCER, now) } shouldBe
            SignalingRejection.VERSION_UNKNOWN
    }

    @Test
    fun theReplayGuardForgetsNoncesOutsideTheWindow() {
        val guard = ReplayGuard(WINDOW_MILLIS, capacity = 16)

        guard.accept(nonce(1), sentAtMillis = now, nowMillis = now) shouldBe true
        val later = now + WINDOW_MILLIS + 1
        guard.accept(nonce(2), sentAtMillis = later, nowMillis = later) shouldBe true

        guard.size() shouldBe 1
        guard.accept(nonce(1), sentAtMillis = now, nowMillis = now + WINDOW_MILLIS + 1) shouldBe true
    }

    @Test
    fun theReplayGuardEvictsTheOldestNonceBeyondItsCapacity() {
        val guard = ReplayGuard(WINDOW_MILLIS, capacity = 1024)

        List(1025) { guard.accept(nonce(it), sentAtMillis = now, nowMillis = now) } shouldBe List(1025) { true }

        guard.size() shouldBe 1024
        guard.accept(nonce(1024), sentAtMillis = now, nowMillis = now) shouldBe false
        guard.accept(nonce(0), sentAtMillis = now, nowMillis = now) shouldBe true
    }

    private fun rejectionOf(block: () -> Unit): SignalingRejection =
        shouldThrow<SignalingRejectedException> { block() }.reason

    /** A distinct 12-byte nonce for [n]. */
    private fun nonce(n: Int) = ByteArray(12) { i -> if (i < 4) 0 else (n ushr (8 * (11 - i))).toByte() }
}
