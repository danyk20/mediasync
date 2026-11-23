/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.sync.android

import io.github.danyk20.mediasync.core.model.DeviceId
import io.github.danyk20.mediasync.transport.PeerConnection
import io.github.danyk20.mediasync.transport.lan.apple.AppleIdentityProvider
import io.github.danyk20.mediasync.transport.lan.apple.AppleLanTimeouts
import io.github.danyk20.mediasync.transport.lan.apple.NwLanClient
import okio.IOException

/**
 * [LanLinks] on iOS: TLS 1.3 with mutual authentication over Network.framework (transport:lan-apple). Literal IP
 * addresses only, and no direct links: an iPhone has none (see [LanLinks]).
 */
class NetworkLanLinks(private val identity: AppleIdentityProvider) : LanLinks {
    override fun connect(
        address: HostPort,
        expected: DeviceId,
        connectTimeoutMillis: Int,
        via: LinkRoute?,
    ): PeerConnection {
        require(via == null) { "An iPhone has no direct links: $via" }
        // parseHostPort refuses names, so the framework never looks one up.
        if (parseHostPort(address.toString()) == null) throw IOException("Not a literal address: $address")
        return NwLanClient.connect(
            host = address.host,
            port = address.port,
            identity = identity.identity(),
            expectedPeer = expected,
            timeouts = AppleLanTimeouts(connectMillis = connectTimeoutMillis.toLong()),
        )
    }

    override fun isOnLocalNetwork(host: String): Boolean = isOnLocalWifi(host)
}
