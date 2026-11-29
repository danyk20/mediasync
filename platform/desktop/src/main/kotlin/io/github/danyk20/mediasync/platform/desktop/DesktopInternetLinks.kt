/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.desktop

import io.github.danyk20.mediasync.core.diagnostics.Area
import io.github.danyk20.mediasync.core.diagnostics.Diagnostics
import io.github.danyk20.mediasync.core.model.DeviceId
import io.github.danyk20.mediasync.sync.android.InternetLinks
import io.github.danyk20.mediasync.sync.android.RelayUsage
import io.github.danyk20.mediasync.transport.PeerConnection
import io.github.danyk20.mediasync.transport.lan.IdentityProvider
import io.github.danyk20.mediasync.transport.rendezvous.InternetPath
import io.github.danyk20.mediasync.transport.rendezvous.PeerLinks
import io.github.danyk20.mediasync.transport.rendezvous.RendezvousSigner
import io.github.danyk20.mediasync.transport.webrtc.desktop.DesktopWebRtcLinks
import io.github.danyk20.mediasync.transport.webrtc.desktop.WebRtcNative
import java.io.Closeable
import java.io.IOException
import java.net.URI
import java.security.Signature
import java.time.Instant
import kotlin.time.toKotlinInstant
import okio.ByteString

/**
 * Internet sync on the computer (M11 F1, docs/PLAN.md §8.4): the same protocol as the phones', over WebRTC. Requests to
 * the Worker are signed with this computer's identity, the one paired phones pin. A computer has no mobile data and
 * no push: it is reached only while the app runs and keeps its mailbox open.
 *
 * Without the WebRTC library on this computer ([WebRtcNative]), internet sync is off and nothing else is affected.
 */
class DesktopInternetLinks internal constructor(
    signerOf: () -> RendezvousSigner,
    private val links: PeerLinks,
    private val nativeAvailable: () -> Boolean,
) : InternetLinks {
    constructor(identity: IdentityProvider) : this(
        signerOf = { signerFor(identity) },
        links = DesktopWebRtcLinks(),
        nativeAvailable = { WebRtcNative.available },
    )

    private val signer by lazy(signerOf)
    private val sending by lazy { path(Area.SEND) }
    private val receiving by lazy { path(Area.RECEIVE) }

    /** This computer has no metered network: internet sync is on wherever the WebRTC library loads. */
    override fun allowed(): Boolean = nativeAvailable()

    override fun connect(consumer: DeviceId, worker: String, pairSecret: ByteString): PeerConnection =
        sending.connect(consumer, URI(worker), pairSecret.toByteArray())

    override fun listen(worker: String, pairs: Map<DeviceId, ByteString>, serve: (PeerConnection) -> Unit): Closeable =
        receiving.listen(URI(worker), pairs.mapValues { it.value.toByteArray() }, null, serve)

    override fun relayUsage(worker: String, producer: DeviceId): RelayUsage =
        receiving.relayMeter(URI(worker), producer).let { meter ->
            RelayUsage(
                usedBytes = meter.usedBytes,
                limitBytes = meter.limitBytes,
                freeBytes = meter.freeAllowanceBytes,
                available = meter.relayAvailable,
                resetsAt = runCatching { Instant.parse(meter.period.end).toKotlinInstant() }.getOrNull(),
            )
        }

    /** No push on a computer: a sleeping computer cannot be woken, so there is no wake-up to check. */
    override fun wakeCheck(worker: String, producer: DeviceId): Unit = throw IOException("No wake-ups on a computer")

    private fun path(area: Area) = InternetPath(signer, links, log = { message, error ->
        val entry = "Internet: $message"
        if (error == null) Diagnostics.log(area, entry) else Diagnostics.log(area, entry, error)
    })

    private companion object {
        /** What the identity's key allows, and the Worker checks: ECDSA P-256 over SHA-256, DER. */
        const val SIGNATURE = "SHA256withECDSA"

        fun signerFor(identity: IdentityProvider): RendezvousSigner {
            val device = identity.identity()
            return RendezvousSigner(device.certificate.encoded, { data ->
                Signature.getInstance(SIGNATURE).run {
                    initSign(device.privateKey)
                    update(data)
                    sign()
                }
            })
        }
    }
}
