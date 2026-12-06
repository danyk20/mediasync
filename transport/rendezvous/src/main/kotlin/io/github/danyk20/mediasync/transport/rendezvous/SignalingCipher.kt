/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.transport.rendezvous

import java.io.IOException
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Seals the phones' signaling messages (WebRTC offers, answers and candidates) with their pair key, so the Worker
 * relays them unread (ADR 0009 §4, PLAN §8.4).
 *
 * AES-256-GCM with a random 96-bit nonce; the key is HKDF-SHA256 of the pair's 32-byte secret, which the consumer gave
 * the producer inside their pinned TLS session. The pair id is authenticated with every message, so one can't be
 * replayed into another pair's mailbox.
 *
 * Two layouts are understood. Sealing writes version 2:
 * - version 1: `1 | nonce (12) | ciphertext and tag`, authenticated with the pair id only. Accepted as legacy.
 * - version 2: `2 | timestamp (8, big-endian, unix millis) | nonce (12) | ciphertext and tag`, authenticated with
 *   the associated data of [v2AssociatedData]. Opening refuses a timestamp more than [WINDOW_MILLIS] away from now,
 *   and a nonce already seen within the window (replay).
 */
class SignalingCipher(
    pairSecret: ByteArray,
    pairId: String,
    private val random: SecureRandom = SecureRandom(),
    private val acceptLegacy: Boolean = true,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val key =
        SecretKeySpec(hkdfSha256(pairSecret, SALT.encodeToByteArray(), INFO.encodeToByteArray(), KEY_BYTES), "AES")
    private val pairIdBytes = pairId.encodeToByteArray()
    private val replays = ReplayGuard(WINDOW_MILLIS, REPLAY_CAPACITY)

    init {
        require(pairSecret.size == SECRET_BYTES) { "A pair secret has $SECRET_BYTES bytes, not ${pairSecret.size}" }
    }

    /**
     * Seals [message] as version 2, sent by [senderRole] at the clock's time, with a random nonce. The role must be
     * the role of the phone that sends it: the other phone opens it expecting that role.
     */
    fun seal(message: ByteArray, senderRole: SignalingRole): ByteArray {
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        return sealV2(message, senderRole, clock(), nonce)
    }

    /** Seals [message] as version 1. Only the tests use it: the golden vector pins the version 1 layout. */
    internal fun sealV1(message: ByteArray): ByteArray {
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val sealed = encrypt(message, nonce, pairIdBytes)
        return byteArrayOf(VERSION_1) + nonce + sealed
    }

    /**
     * Opens a message that [expectedSenderRole] sealed for this pair, at [nowMillis].
     *
     * @throws SignalingRejectedException with the [SignalingRejection] that refused it, which is an [IOException].
     */
    fun open(sealed: ByteArray, expectedSenderRole: SignalingRole, nowMillis: Long = clock()): ByteArray {
        if (sealed.isEmpty()) refuse(SignalingRejection.VERSION_UNKNOWN)
        return when (sealed[0]) {
            VERSION_1 -> {
                if (!acceptLegacy) refuse(SignalingRejection.LEGACY_REFUSED)
                openV1(sealed)
            }

            VERSION_2 -> openV2(sealed, expectedSenderRole, nowMillis)

            else -> refuse(SignalingRejection.VERSION_UNKNOWN)
        }
    }

    /**
     * Seals [message] as version 2, as [senderRole], at [timestampMillis], with [nonce]. [seal] uses it with the
     * clock and a random nonce; the golden vectors use it with fixed ones.
     */
    internal fun sealV2(
        message: ByteArray,
        senderRole: SignalingRole,
        timestampMillis: Long,
        nonce: ByteArray,
    ): ByteArray {
        require(nonce.size == NONCE_BYTES) { "A nonce has $NONCE_BYTES bytes, not ${nonce.size}" }
        val timestamp = timestampMillis.toBigEndian()
        val sealed = encrypt(message, nonce, v2AssociatedData(pairIdBytes, senderRole, timestamp))
        return byteArrayOf(VERSION_2) + timestamp + nonce + sealed
    }

    private fun openV1(sealed: ByteArray): ByteArray {
        if (sealed.size < V1_HEADER_BYTES + TAG_BYTES) refuse(SignalingRejection.AUTH_FAILED)
        val nonce = sealed.copyOfRange(1, V1_HEADER_BYTES)
        return decrypt(sealed, V1_HEADER_BYTES, nonce, pairIdBytes)
    }

    private fun openV2(sealed: ByteArray, expectedSenderRole: SignalingRole, nowMillis: Long): ByteArray {
        if (sealed.size < V2_HEADER_BYTES + TAG_BYTES) refuse(SignalingRejection.AUTH_FAILED)
        val timestamp = sealed.copyOfRange(1, 1 + TIMESTAMP_BYTES)
        val sentAt = ByteBuffer.wrap(timestamp).long
        // Written so no subtraction can overflow.
        if (sentAt < nowMillis - WINDOW_MILLIS || sentAt > nowMillis + WINDOW_MILLIS) {
            refuse(SignalingRejection.SKEW)
        }
        val nonce = sealed.copyOfRange(1 + TIMESTAMP_BYTES, V2_HEADER_BYTES)
        val aad = v2AssociatedData(pairIdBytes, expectedSenderRole, timestamp)
        val plaintext = decrypt(sealed, V2_HEADER_BYTES, nonce, aad)
        // Only after the tag checks out, so a forged nonce can't fill the guard.
        if (!replays.accept(nonce, sentAt, nowMillis)) refuse(SignalingRejection.REPLAY)
        return plaintext
    }

    /** Refuses a message: the one place a [SignalingRejectedException] is thrown. */
    private fun refuse(reason: SignalingRejection, cause: Throwable? = null): Nothing =
        throw SignalingRejectedException(reason, cause)

    private fun encrypt(message: ByteArray, nonce: ByteArray, aad: ByteArray): ByteArray =
        cipher(Cipher.ENCRYPT_MODE, nonce, aad).doFinal(message)

    private fun decrypt(sealed: ByteArray, bodyStart: Int, nonce: ByteArray, aad: ByteArray): ByteArray = try {
        cipher(Cipher.DECRYPT_MODE, nonce, aad).doFinal(sealed, bodyStart, sealed.size - bodyStart)
    } catch (e: GeneralSecurityException) {
        refuse(SignalingRejection.AUTH_FAILED, e)
    }

    private fun cipher(mode: Int, nonce: ByteArray, aad: ByteArray): Cipher = Cipher.getInstance(TRANSFORMATION).apply {
        init(mode, key, GCMParameterSpec(TAG_BYTES * Byte.SIZE_BITS, nonce))
        updateAAD(aad)
    }

    private companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val VERSION_1: Byte = 1
        const val VERSION_2: Byte = 2
        const val SECRET_BYTES = 32
        const val KEY_BYTES = 32
        const val NONCE_BYTES = 12
        const val TAG_BYTES = 16
        const val TIMESTAMP_BYTES = 8
        const val V1_HEADER_BYTES = 1 + NONCE_BYTES
        const val V2_HEADER_BYTES = 1 + TIMESTAMP_BYTES + NONCE_BYTES
        const val REPLAY_CAPACITY = 1024
        const val SALT = "mediasync-signaling-salt-v1"
        const val INFO = "mediasync-signaling-v1"
    }
}

/** How far a version 2 message's timestamp may be from the receiver's clock, and how long its nonce is remembered. */
internal const val WINDOW_MILLIS = 15 * 60 * 1000L

/**
 * The phone that sealed a message. Its wire name is part of the version 2 associated data, so a message can't be
 * reflected back to its sender, which expects the other role.
 */
enum class SignalingRole(internal val wire: String) {
    PRODUCER("producer"),
    CONSUMER("consumer"),
}

/** Why a sealed signaling message was refused. */
enum class SignalingRejection {
    /** The first byte isn't a version this code knows, or the message is empty. */
    VERSION_UNKNOWN,

    /** A version 1 message, and this cipher doesn't accept legacy messages. */
    LEGACY_REFUSED,

    /** A version 2 timestamp is more than [WINDOW_MILLIS] away from now. */
    SKEW,

    /** The message is truncated, or wasn't sealed for this pair, role and timestamp, or was changed. */
    AUTH_FAILED,

    /** A version 2 nonce was already seen within the window. */
    REPLAY,
}

/** A signaling message the cipher refused, and why. An [IOException], so callers that catch that still work. */
class SignalingRejectedException(val reason: SignalingRejection, cause: Throwable? = null) :
    IOException("A signaling message was refused: $reason", cause)

/**
 * The associated data of a version 2 message: `pairId | 0x00 | role (UTF-8) | 0x00 | timestamp (8 bytes, big-endian)`.
 * Swift's SignalingCrypto.swift builds the same bytes; the golden vectors check it.
 */
private fun v2AssociatedData(pairId: ByteArray, role: SignalingRole, timestamp: ByteArray): ByteArray =
    pairId + SEPARATOR + role.wire.encodeToByteArray() + SEPARATOR + timestamp

private fun Long.toBigEndian(): ByteArray = ByteBuffer.allocate(Long.SIZE_BYTES).putLong(this).array()

private const val SEPARATOR: Byte = 0

/** HKDF with HMAC-SHA256 (RFC 5869): [length] bytes of key from [ikm]. */
internal fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
    val extract = Mac.getInstance(HMAC).apply {
        init(SecretKeySpec(if (salt.isEmpty()) ByteArray(HASH_BYTES) else salt, HMAC))
    }
    val prk = extract.doFinal(ikm)
    val expand = Mac.getInstance(HMAC).apply { init(SecretKeySpec(prk, HMAC)) }
    val out = ByteArray(length)
    var block = ByteArray(0)
    var written = 0
    var counter = 1
    while (written < length) {
        expand.update(block)
        expand.update(info)
        expand.update(counter.toByte())
        block = expand.doFinal()
        val take = minOf(block.size, length - written)
        System.arraycopy(block, 0, out, written, take)
        written += take
        counter++
    }
    return out
}

private const val HMAC = "HmacSHA256"
private const val HASH_BYTES = 32
