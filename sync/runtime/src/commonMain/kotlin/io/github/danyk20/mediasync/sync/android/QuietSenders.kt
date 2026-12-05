/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.sync.android

import io.github.danyk20.mediasync.core.model.DeviceId
import io.github.danyk20.mediasync.core.model.DeviceRole

private const val DAY_MILLIS = 86_400_000L

/** A sending phone that hasn't synced for [days] days: [lastSyncMillis] is when the quiet spell is counted from. */
data class QuietSender(val id: DeviceId, val name: String, val lastSyncMillis: Long)

/** What the quiet-sender check remembers on this device; SharedPreferences-backed on Android. */
interface QuietAlertMemory {
    /** When the check first ran on this device; `null` before it has. */
    fun since(): Long?

    fun setSince(atMillis: Long)

    /** The reference time each sender was last alerted about, by sender. */
    fun read(): Map<DeviceId, Long>

    fun write(id: DeviceId, lastSyncMillis: Long)
}

/**
 * The sending phones in [peers] that have been quiet for [days] days at [nowMillis]. The quiet spell counts from the
 * last sync, or, for a phone that never reported one, from its pairing or the first check ([sinceMillis]), whichever
 * is later: a phone paired before the check existed doesn't alert right away. A sender already in [alerted] at the
 * same reference time isn't listed again; a new sync moves the reference, which re-arms the alert.
 */
fun quietSenders(
    peers: List<Peer>,
    nowMillis: Long,
    days: Int,
    alerted: Map<DeviceId, Long>,
    sinceMillis: Long,
): List<QuietSender> = peers.filter { it.role == DeviceRole.PRODUCER }.mapNotNull { peer ->
    val reference = peer.lastSeenMillis ?: maxOf(peer.pairedAtMillis, sinceMillis)
    val quiet = nowMillis - reference >= days * DAY_MILLIS
    if (quiet && alerted[peer.id] != reference) QuietSender(peer.id, peer.name, reference) else null
}
