/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
@file:OptIn(ExperimentalForeignApi::class)

package io.github.danyk20.mediasync.platform.ios

import io.github.danyk20.mediasync.transport.lan.apple.AppleIdentityProvider
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import platform.CoreFoundation.CFDataCreate
import platform.CoreFoundation.CFDataRef
import platform.CoreFoundation.CFRelease
import platform.Security.SecCertificateCopyKey
import platform.Security.SecCertificateCreateWithData
import platform.Security.SecKeyVerifySignature
import platform.Security.kSecKeyAlgorithmECDSASignatureMessageX962SHA256

/** The phone's signer: its signatures verify with the public key of its own certificate, as the Worker checks them. */
class AppleRequestSignerTest {
    @Test
    fun theSignatureVerifiesWithThePublicKeyOfTheSignersCertificate() {
        val signer = AppleRequestSigner(AppleIdentityProvider.forThisApp().identity())
        val message = "GET\n/v1/pairs/ice".encodeToByteArray()

        val signature = signer.sign(message)

        assertTrue(verifies(signer.certificateDer(), message, signature))
        assertFalse(verifies(signer.certificateDer(), message + 0x41, signature), "A changed message must not verify")
    }

    @Test
    fun theSameIdentityGivesTheSameCertificateEveryTime() {
        val provider = AppleIdentityProvider.forThisApp()
        val first = AppleRequestSigner(provider.identity())
        val second = AppleRequestSigner(provider.identity())

        assertContentEquals(first.certificateDer(), second.certificateDer())
    }

    /** Whether [signature] is a valid ECDSA-SHA256 signature of [message] by the key of [certificateDer]. */
    private fun verifies(certificateDer: ByteArray, message: ByteArray, signature: ByteArray): Boolean {
        val certificateData = cfData(certificateDer)
        val certificate = SecCertificateCreateWithData(null, certificateData)
            ?: error("SecCertificateCreateWithData rejected the certificate")
        try {
            val publicKey = SecCertificateCopyKey(certificate) ?: error("SecCertificateCopyKey returned NULL")
            try {
                val signedData = cfData(message)
                val signatureData = cfData(signature)
                try {
                    return SecKeyVerifySignature(
                        publicKey,
                        kSecKeyAlgorithmECDSASignatureMessageX962SHA256,
                        signedData,
                        signatureData,
                        null,
                    )
                } finally {
                    CFRelease(signatureData)
                    CFRelease(signedData)
                }
            } finally {
                CFRelease(publicKey)
            }
        } finally {
            CFRelease(certificate)
            CFRelease(certificateData)
        }
    }

    private fun cfData(bytes: ByteArray): CFDataRef = bytes.usePinned { pinned ->
        CFDataCreate(null, pinned.addressOf(0).reinterpret<UByteVar>(), bytes.size.toLong())
    } ?: error("CFDataCreate failed")
}
