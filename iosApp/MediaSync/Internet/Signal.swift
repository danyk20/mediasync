// Copyright 2026 The MediaSync Authors
// SPDX-License-Identifier: Apache-2.0

import Foundation

/// What the two phones tell each other through the mailbox to set up a WebRTC connection, as transport/rendezvous
/// Signal.kt writes it: JSON with a `type` (offer, answer, candidate or bye), sealed with the pair key before it is sent.
/// [session] tells attempts apart, so a late signal from an earlier attempt is ignored.
enum Signal: Equatable {
    /// From the producer, which starts: its session description.
    case offer(session: String, sdp: String)
    case answer(session: String, sdp: String)
    /// A way to reach the sender, found after its description (trickle ICE).
    case candidate(session: String, sdpMid: String?, sdpMLineIndex: Int32, candidate: String)
    /// The sender gave up on, or ended, this attempt.
    case bye(session: String)

    var session: String {
        switch self {
        case let .offer(session, _), let .answer(session, _), let .candidate(session, _, _, _), let .bye(session):
            return session
        }
    }

    enum Failure: Error, Equatable {
        /// Not JSON, or missing a field of its type.
        case malformed
        /// A type this version does not know.
        case unknownType(String)
    }

    /// The JSON bytes, as Signal.kt writes them (null for an absent sdpMid).
    func encoded() throws -> Data {
        let object: [String: Any]
        switch self {
        case let .offer(session, sdp):
            object = ["type": "offer", "session": session, "sdp": sdp]
        case let .answer(session, sdp):
            object = ["type": "answer", "session": session, "sdp": sdp]
        case let .candidate(session, sdpMid, index, candidate):
            object = [
                "type": "candidate",
                "session": session,
                "sdpMid": sdpMid.map { $0 as Any } ?? NSNull(),
                "sdpMLineIndex": Int(index),
                "candidate": candidate,
            ]
        case let .bye(session):
            object = ["type": "bye", "session": session]
        }
        return try JSONSerialization.data(withJSONObject: object, options: [.sortedKeys])
    }

    /// The signal in [data]; unknown fields are ignored, as on the Kotlin side.
    static func decode(_ data: Data) throws -> Signal {
        guard let object = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            throw Failure.malformed
        }
        guard let type = object["type"] as? String, let session = object["session"] as? String else {
            throw Failure.malformed
        }
        switch type {
        case "offer", "answer":
            guard let sdp = object["sdp"] as? String else { throw Failure.malformed }
            return type == "offer" ? .offer(session: session, sdp: sdp) : .answer(session: session, sdp: sdp)
        case "candidate":
            guard let candidate = object["candidate"] as? String,
                  let index = (object["sdpMLineIndex"] as? NSNumber)?.int32Value else {
                throw Failure.malformed
            }
            return .candidate(session: session, sdpMid: object["sdpMid"] as? String, sdpMLineIndex: index, candidate: candidate)
        case "bye":
            return .bye(session: session)
        default:
            throw Failure.unknownType(type)
        }
    }
}
