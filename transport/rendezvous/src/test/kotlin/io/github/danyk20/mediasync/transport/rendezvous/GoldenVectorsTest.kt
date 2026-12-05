/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.transport.rendezvous

import io.github.danyk20.mediasync.core.model.DeviceId
import io.kotest.matchers.shouldBe
import java.net.URI
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import okio.ByteString.Companion.decodeHex
import okio.ByteString.Companion.toByteString
import org.junit.jupiter.api.Test

/**
 * The cross-language contract (ADR 0009): fixed vectors under `src/test/resources/golden`, which the iPhone's Swift
 * code must reproduce: the HKDF key of a pair secret, a sealed signal with a fixed nonce, and a signed request with
 * its canonical string, certificate and one valid signature. The vectors were made by an independent implementation
 * (Python's hmac and cryptography, and OpenSSL), so these tests check this code against them.
 */
class GoldenVectorsTest {
    private val seal = golden("signaling-seal.json")
    private val request = golden("request-signature.json")

    @Test
    fun theHkdfKeyOfThePairSecretMatchesTheVector() {
        val key = hkdfSha256(
            seal.text("pairSecretHex").decodeHex().toByteArray(),
            seal.text("hkdfSalt").encodeToByteArray(),
            seal.text("hkdfInfo").encodeToByteArray(),
            KEY_BYTES,
        )

        key.toByteString().hex() shouldBe seal.text("keyHex")
    }

    @Test
    fun aSealedSignalWithTheFixedNonceMatchesTheVector() {
        val cipher = SignalingCipher(secret(seal), seal.text("pairId"), random = fixedNonce(seal))

        cipher.sealV1(plaintext(seal)).toByteString().hex() shouldBe seal.text("sealedHex")
    }

    @Test
    fun theVectorOpensToItsPlaintextForItsPair() {
        val cipher = SignalingCipher(secret(seal), seal.text("pairId"))

        cipher.open(seal.text("sealedHex").decodeHex().toByteArray(), SignalingRole.PRODUCER) shouldBe plaintext(seal)
    }

    @Test
    fun aVersionTwoSealWithTheFixedNonceMatchesTheVector() {
        val cipher = SignalingCipher(secret(seal), seal.text("pairId"))

        cipher.sealV2(v2Plaintext(), SignalingRole.PRODUCER, v2Ts(), v2Nonce())
            .toByteString().hex() shouldBe seal.text("v2SealedHex")
    }

    @Test
    fun theVersionTwoVectorOpensForItsRoleAndClock() {
        val cipher = SignalingCipher(secret(seal), seal.text("pairId"), clock = { v2Ts() })

        cipher.open(seal.text("v2SealedHex").decodeHex().toByteArray(), SignalingRole.PRODUCER) shouldBe v2Plaintext()
    }

    @Test
    fun theVersionTwoVectorDoesNotOpenAsTheOtherRole() {
        val cipher = SignalingCipher(secret(seal), seal.text("pairId"), clock = { v2Ts() })

        runCatching { cipher.open(seal.text("v2SealedHex").decodeHex().toByteArray(), SignalingRole.CONSUMER) }
            .isFailure shouldBe true
    }

    @Test
    fun theVectorDoesNotOpenForAnotherPair() {
        val other = SignalingCipher(secret(seal), "00".repeat(32))

        val sealed = seal.text("sealedHex").decodeHex().toByteArray()

        runCatching { other.open(sealed, SignalingRole.PRODUCER) }.isFailure shouldBe true
    }

    @Test
    fun thePairIdOfTheTwoDevicesMatchesTheVector() {
        pairId(DeviceId(request.text("deviceId")), DeviceId(request.text("producerId"))) shouldBe
            request.text("pairId")
    }

    @Test
    fun theCanonicalStringOfTheSignedRequestMatchesTheVector() {
        val canonical = canonicalString(
            request.text("method"),
            URI(request.text("url")),
            request.text("timestamp"),
            request.text("nonce"),
            request.text("body").encodeToByteArray(),
        )

        canonical shouldBe request.text("canonicalString")
    }

    @Test
    fun theVectorsSignatureVerifiesWithTheCertificatesKey() {
        val certificate = CertificateFactory.getInstance("X.509").generateCertificate(
            Base64.getUrlDecoder().decode(request.text("certificate")).inputStream(),
        )
        val valid = Signature.getInstance("SHA256withECDSA").run {
            initVerify(certificate.publicKey)
            update(request.text("canonicalString").encodeToByteArray())
            verify(Base64.getUrlDecoder().decode(request.text("signature")))
        }

        valid shouldBe true
    }

    @Test
    fun theCertificatesDeviceIdIsTheVectorsDeviceId() {
        deviceIdOf(Base64.getUrlDecoder().decode(request.text("certificate"))).hex shouldBe request.text("deviceId")
    }

    private fun secret(vector: JsonObject) = vector.text("pairSecretHex").decodeHex().toByteArray()

    private fun plaintext(vector: JsonObject) = vector.text("plaintextUtf8").encodeToByteArray()

    private fun v2Plaintext() = seal.text("v2PlaintextUtf8").encodeToByteArray()

    private fun v2Ts() = seal.getValue("v2Ts").jsonPrimitive.long

    private fun v2Nonce() = seal.text("v2NonceHex").decodeHex().toByteArray()

    /** A random source that gives the vector's nonce, and nothing else. */
    private fun fixedNonce(vector: JsonObject): SecureRandom {
        val nonce = vector.text("nonceHex").decodeHex().toByteArray()
        return object : SecureRandom() {
            override fun nextBytes(bytes: ByteArray) {
                nonce.copyInto(bytes)
            }
        }
    }

    private fun JsonObject.text(key: String): String = getValue(key).jsonPrimitive.content

    private fun golden(name: String): JsonObject {
        val text = checkNotNull(javaClass.getResource("/golden/$name")) { "No golden vector $name" }.readText()
        return Json.parseToJsonElement(text).jsonObject
    }

    private companion object {
        const val KEY_BYTES = 32
    }
}
