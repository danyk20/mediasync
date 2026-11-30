// Copyright 2026 The MediaSync Authors
// SPDX-License-Identifier: Apache-2.0

import CryptoKit
import Foundation

/// Seals the phones' signaling messages (WebRTC offers, answers, candidates) with their pair key, so the Worker relays
/// them unread. The same as transport/rendezvous SignalingCipher.kt (ADR 0009 section 4, PLAN §8.4): HKDF-SHA256 of the
/// 32-byte pair secret gives an AES-256-GCM key, the pair id is the associated data, and a sealed message is
/// `version (1) | nonce (12) | ciphertext | tag (16)`. The two sides must agree byte for byte: the golden vectors in
/// transport/rendezvous/src/test/resources/golden check it.
enum SignalingCrypto {
    enum Failure: Error, Equatable {
        /// The pair secret is not 32 bytes.
        case badPairSecret
        /// Too short, or not the version this code knows.
        case notSealed
        /// Not sealed with this pair's key and pair id, or changed on the way.
        case checkFailed
    }

    static let version: UInt8 = 1
    static let pairSecretBytes = 32
    static let nonceBytes = 12
    static let tagBytes = 16
    static let salt = Data("mediasync-signaling-salt-v1".utf8)
    static let info = Data("mediasync-signaling-v1".utf8)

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

    /// Seals [message] for the pair. [nonce] is for the tests only: a sealed message always gets a random nonce.
    static func seal(_ message: Data, pairSecret: Data, pairId: String, nonce: Data? = nil) throws -> Data {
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

    /// Opens a message sealed for this pair; throws if it was sealed for another pair or changed.
    static func open(_ sealed: Data, pairSecret: Data, pairId: String) throws -> Data {
        let bytes = [UInt8](sealed)
        guard bytes.count >= 1 + nonceBytes + tagBytes, bytes[0] == version else { throw Failure.notSealed }
        let key = try key(pairSecret: pairSecret)
        let nonce = try AES.GCM.Nonce(data: Data(bytes[1..<(1 + nonceBytes)]))
        let body = bytes[(1 + nonceBytes)...]
        let box = try AES.GCM.SealedBox(
            nonce: nonce,
            ciphertext: Data(body.dropLast(tagBytes)),
            tag: Data(body.suffix(tagBytes))
        )
        do {
            return try AES.GCM.open(box, using: key, authenticating: Data(pairId.utf8))
        } catch {
            throw Failure.checkFailed
        }
    }
}
