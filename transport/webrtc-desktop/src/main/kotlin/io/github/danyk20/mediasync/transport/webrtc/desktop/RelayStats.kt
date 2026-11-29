/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.transport.webrtc.desktop

import dev.onvoid.webrtc.RTCStatsReport

/**
 * The bytes sent and received over the selected candidate pair, if it goes through a TURN relay on either side
 * (a `relay` candidate); 0 for a direct connection. [stats] is WebRTC's statistics report, by id.
 */
internal fun relayedBytes(stats: Map<String, StatEntry>): Long {
    val pair = relayedPair(stats) ?: return 0
    return listOf("bytesSent", "bytesReceived").sumOf { (pair.members[it] as? Number)?.toLong() ?: 0L }
}

/** The selected candidate pair, if it goes through a TURN relay on either side; `null` if direct or none yet. */
internal fun relayedPair(stats: Map<String, StatEntry>): StatEntry? {
    val selectedId = stats.values.firstOrNull { it.type == "transport" }
        ?.members?.get("selectedCandidatePairId") as? String
    val pair = selectedId?.let { stats[it] } ?: stats.values.firstOrNull {
        it.type == "candidate-pair" && it.members["nominated"] == true && it.members["state"] == "succeeded"
    } ?: return null
    val relayed = listOf("localCandidateId", "remoteCandidateId").any { side ->
        (pair.members[side] as? String)?.let { stats[it] }?.members?.get("candidateType") == "relay"
    }
    return pair.takeIf { relayed }
}

/** The report as [StatEntry]s, by id, with the types in the W3C names. */
internal fun RTCStatsReport.toEntries(): Map<String, StatEntry> = stats.mapValues { (id, stat) ->
    StatEntry(id, stat.type.name.lowercase().replace('_', '-'), stat.attributes)
}
