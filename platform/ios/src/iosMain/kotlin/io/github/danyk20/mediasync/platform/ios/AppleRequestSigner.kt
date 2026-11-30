/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import io.github.danyk20.mediasync.transport.lan.apple.AppleIdentity
import io.github.danyk20.mediasync.transport.lan.apple.AppleLanException
import okio.IOException

/**
 * This phone's identity as the Swift side signs with it ([IosRequestSigner]): the same [AppleIdentity] the LAN code
 * uses, so the device id that paired phones know is the one the Worker sees. No key is made or read here.
 */
class AppleRequestSigner(private val identity: AppleIdentity) : IosRequestSigner {
    override fun certificateDer(): ByteArray = identity.certificateDer

    // The original error's text is kept in the message; the error itself is not chained (common IOException).
    @Suppress("SwallowedException")
    override fun sign(data: ByteArray): ByteArray = try {
        identity.sign(data)
    } catch (error: AppleLanException) {
        throw IOException("This phone's identity could not sign: ${error.message}")
    }
}
