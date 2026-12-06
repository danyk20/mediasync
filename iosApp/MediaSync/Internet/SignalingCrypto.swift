// Copyright 2026 The MediaSync Authors
// SPDX-License-Identifier: Apache-2.0

import CryptoKit
import Foundation

/// Seals the phones' signaling messages (WebRTC offers, answers, candidates) with their pair key, so the Worker
/// relays them unread. The same as transport/rendezvous SignalingCipher.kt (ADR 0009 section 4, PLAN §8.4): HKDF-SHA256
/// of the 32-byte pair secret gives an AES-256-GCM key.
///
/// Sealing writes version 2: `2 | timestamp (8, big-endian unix millis) | nonce (12) | ciphertext | tag (16)`,
/// authenticated with the associated data of `associatedData(pairId:role:timestamp:)`. Opening also takes version 1:
/// `1 | nonce (12) | ciphertext | tag (16)`, authenticated with the pair id, accepted as legacy. A version 2 message is
/// refused when its timestamp is more than `windowMillis` from now, and when its nonce was seen within the window
/// (replay). The two sides must agree byte for byte: the golden vectors in
/// transport/rendezvous/src/test/resources/golden check it.
enum SignalingCrypto {
    enum Failure: Error, Equatable {
        /// The pair secret is not 32 bytes.
        case badPairSecret
        /// Empty, too short, or not a version this code knows.
        case notSealed
        /// Not sealed with this pair's key, role and pair id, or changed on the way.
        case checkFailed
        /// A version 1 message, and this receiver doesn't accept legacy messages.
        case legacyRefused
        /// A version 2 timestamp is more than `windowMillis` away from now.
        case skew
        /// A version 2 nonce was already seen within the window.
        case replay
    }

    /// The phone that sealed a message. Its name is part of the version 2 associated data.
    enum Role: String {
        case producer
        case consumer
    }

    static let version: UInt8 = 1
    static let versionTwo: UInt8 = 2
    /// How far a version 2 timestamp may be from the receiver's clock, and how long its nonce is remembered.
    static let windowMillis: Int64 = 15 * 60 * 1000
    static let pairSecretBytes = 32
    static let nonceBytes = 12
    static let tagBytes = 16
    static let timestampBytes = 8
    static let salt = Data("mediasync-signaling-salt-v1".utf8)
    static let info = Data("mediasync-signaling-v1".utf8)

    /// The clock of the default receiver: unix time in milliseconds.
    static func currentMillis() -> Int64 {
        Int64(Date().timeIntervalSince1970 * 1000)
    }

    /// The AES-256 key of a pair.
    static func key(pairSecret: Data) throws -> SymmetricKey {
        guard pairSecret.count == pairSecretBytes else { throw Failure.badPairSecret }
        return HKDF<SHA256>.deriveKey(
            inputKeyMaterial: SymmetricKey(data: pairSecret),
            salt: salt,
            info: info,
            outputByteCount: 32
        )
    }

    /// Seals [message] for the pair as version 2, sent by the producer (iOS always sends as the producer) at the
    /// current time, with a random nonce.
    static func seal(_ message: Data, pairSecret: Data, pairId: String) throws -> Data {
        let nonce = AES.GCM.Nonce().withUnsafeBytes { Data($0) }
        return try sealV2(
            message,
            pairSecret: pairSecret,
            pairId: pairId,
            senderRole: .producer,
            timestampMillis: currentMillis(),
            nonce: nonce
        )
    }

    /// Seals [message] for the pair as version 1. Only the tests use it: the golden vector pins the version 1 layout.
    /// [nonce] is for the tests only: a sealed message always gets a random nonce.
    static func sealV1(_ message: Data, pairSecret: Data, pairId: String, nonce: Data? = nil) throws -> Data {
        let key = try key(pairSecret: pairSecret)
        let aesNonce: AES.GCM.Nonce
        if let nonce {
            aesNonce = try AES.GCM.Nonce(data: nonce)
        } else {
            aesNonce = AES.GCM.Nonce()
        }
        let box = try AES.GCM.seal(message, using: key, nonce: aesNonce, authenticating: Data(pairId.utf8))
        let nonceBytes = aesNonce.withUnsafeBytes { Data($0) }
        return Data([version]) + nonceBytes + box.ciphertext + box.tag
    }

    /// Seals [message] for the pair as version 2, sent by [senderRole] at [timestampMillis], with [nonce]. [seal] uses
    /// it with the clock and a random nonce; the golden vectors use it with fixed ones.
    static func sealV2(
        _ message: Data,
        pairSecret: Data,
        pairId: String,
        senderRole: Role,
        timestampMillis: Int64,
        nonce: Data
    ) throws -> Data {
        let key = try key(pairSecret: pairSecret)
        let aesNonce = try AES.GCM.Nonce(data: nonce)
        let timestamp = bigEndian(timestampMillis)
        let aad = associatedData(pairId: pairId, role: senderRole, timestamp: timestamp)
        let box = try AES.GCM.seal(message, using: key, nonce: aesNonce, authenticating: aad)
        return Data([versionTwo]) + timestamp + nonce + box.ciphertext + box.tag
    }

    /// The associated data of a version 2 message:
    /// `pair id | 0x00 | role (UTF-8) | 0x00 | timestamp (8 bytes, big-endian)`, the same bytes as SignalingCipher.kt.
    static func associatedData(pairId: String, role: Role, timestamp: Data) -> Data {
        Data(pairId.utf8) + Data([0]) + Data(role.rawValue.utf8) + Data([0]) + timestamp
    }

    /// Opens a message that [expectedSenderRole] sealed for this pair, at the time [clock] gives.
    /// Throws a `Failure` saying why it was refused.
    static func open(
        _ sealed: Data,
        pairSecret: Data,
        pairId: String,
        expectedSenderRole: Role,
        replays: SignalingReplayGuard,
        acceptLegacy: Bool = true,
        clock: () -> Int64 = { SignalingCrypto.currentMillis() }
    ) throws -> Data {
        let bytes = [UInt8](sealed)
        guard let first = bytes.first else { throw Failure.notSealed }
        switch first {
        case version:
            guard acceptLegacy else { throw Failure.legacyRefused }
            guard bytes.count >= 1 + nonceBytes + tagBytes else { throw Failure.notSealed }
            return try decrypt(
                bytes,
                bodyStart: 1 + nonceBytes,
                nonce: Data(bytes[1..<(1 + nonceBytes)]),
                pairSecret: pairSecret,
                aad: Data(pairId.utf8)
            )
        case versionTwo:
            return try openV2(
                bytes,
                pairSecret: pairSecret,
                pairId: pairId,
                expectedSenderRole: expectedSenderRole,
                replays: replays,
                now: clock()
            )
        default:
            throw Failure.notSealed
        }
    }

    private static func openV2(
        _ bytes: [UInt8],
        pairSecret: Data,
        pairId: String,
        expectedSenderRole: Role,
        replays: SignalingReplayGuard,
        now: Int64
    ) throws -> Data {
        let headerBytes = 1 + timestampBytes + nonceBytes
        guard bytes.count >= headerBytes + tagBytes else { throw Failure.checkFailed }
        let timestamp = Data(bytes[1..<(1 + timestampBytes)])
        let sentAt = Int64(bitPattern: timestamp.reduce(UInt64(0)) { $0 << 8 | UInt64($1) })
        if sentAt < now - windowMillis || sentAt > now + windowMillis { throw Failure.skew }
        let nonce = Data(bytes[(1 + timestampBytes)..<headerBytes])
        let plaintext = try decrypt(
            bytes,
            bodyStart: headerBytes,
            nonce: nonce,
            pairSecret: pairSecret,
            aad: associatedData(pairId: pairId, role: expectedSenderRole, timestamp: timestamp)
        )
        // Only after the tag checks out, so a forged nonce can't fill the guard.
        guard replays.accept(nonce: nonce, sentAt: sentAt, nowMillis: now) else { throw Failure.replay }
        return plaintext
    }

    private static func decrypt(
        _ bytes: [UInt8],
        bodyStart: Int,
        nonce: Data,
        pairSecret: Data,
        aad: Data
    ) throws -> Data {
        let key = try key(pairSecret: pairSecret)
        let aesNonce = try AES.GCM.Nonce(data: nonce)
        let body = bytes[bodyStart...]
        let box = try AES.GCM.SealedBox(
            nonce: aesNonce,
            ciphertext: Data(body.dropLast(tagBytes)),
            tag: Data(body.suffix(tagBytes))
        )
        do {
            return try AES.GCM.open(box, using: key, authenticating: aad)
        } catch {
            throw Failure.checkFailed
        }
    }

    private static func bigEndian(_ value: Int64) -> Data {
        withUnsafeBytes(of: value.bigEndian) { Data($0) }
    }
}

/// The nonces of the version 2 messages a receiver accepted, so one can't be replayed. Mirrors ReplayGuard.kt: an entry
/// is kept with its message's timestamp, dropped once that is more than `SignalingCrypto.windowMillis` old, and at most
/// `capacity` are kept, the oldest going first. A lock, since the mailbox calls it from its socket's thread.
final class SignalingReplayGuard {
    static let capacity = 1024

    private let lock = NSLock()
    private var entries: [(nonce: Data, sentAt: Int64)] = []

    /// Records [nonce] of a message sent at [sentAt], as of [nowMillis]. False if it was already recorded.
    func accept(nonce: Data, sentAt: Int64, nowMillis: Int64) -> Bool {
        lock.lock()
        defer { lock.unlock() }
        let oldest = nowMillis - SignalingCrypto.windowMillis
        entries.removeAll { $0.sentAt < oldest }
        if entries.contains(where: { $0.nonce == nonce }) { return false }
        if entries.count >= Self.capacity {
            entries.removeFirst(entries.count - Self.capacity + 1)
        }
        entries.append((nonce: nonce, sentAt: sentAt))
        return true
    }

    /// How many nonces are remembered now.
    var count: Int {
        lock.lock()
        defer { lock.unlock() }
        return entries.count
    }
}
