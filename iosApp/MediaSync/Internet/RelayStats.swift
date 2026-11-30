// Copyright 2026 The MediaSync Authors
// SPDX-License-Identifier: Apache-2.0

import Foundation

/// One entry of WebRTC's statistics report: its id, its type and its values.
struct LinkStat {
    let id: String
    let type: String
    let values: [String: Any]
}

/// What the connection's statistics say about the relay (PLAN §8.5), as transport/webrtc WebRtcLink.kt reads them: the
/// selected candidate pair is the one in use; it goes through the relay when either of its candidates is a TURN relay.
enum RelayStats {
    /// The selected candidate pair, when it goes through the relay; `nil` when it is direct, or none is selected yet.
    static func relayedPair(_ stats: [LinkStat]) -> LinkStat? {
        let selectedId = stats.first { $0.type == "transport" }?.values["selectedCandidatePairId"] as? String
        let pair = stats.first { $0.id == selectedId } ?? stats.first {
            $0.type == "candidate-pair"
                && ($0.values["nominated"] as? NSNumber)?.boolValue == true
                && $0.values["state"] as? String == "succeeded"
        }
        guard let pair else { return nil }
        let relayed = ["localCandidateId", "remoteCandidateId"].contains { side in
            guard let candidateId = pair.values[side] as? String else { return false }
            return stats.first { $0.id == candidateId }?.values["candidateType"] as? String == "relay"
        }
        return relayed ? pair : nil
    }

    /// The bytes sent and received over the relayed pair; 0 for a direct connection.
    static func relayedBytes(_ stats: [LinkStat]) -> Int64 {
        guard let pair = relayedPair(stats) else { return 0 }
        return ["bytesSent", "bytesReceived"].reduce(Int64(0)) { total, key in
            total + ((pair.values[key] as? NSNumber)?.int64Value ?? 0)
        }
    }
}
