// Copyright 2026 The MediaSync Authors
// SPDX-License-Identifier: Apache-2.0

import CryptoKit
import XCTest

/// The sealed signals must be the bytes the Kotlin SignalingCipher makes (ADR 0009 section 4): the golden vector fixes
/// the HKDF key, a sealed message with a fixed nonce, and that it opens only for its pair. Version 2 adds the
/// timestamp, the sender role and replay protection; its vector is checked the same way.
final class SignalingCryptoTests: XCTestCase {
    private let now: Int64 = 1_765_000_000_000

    private func vector() throws -> [String: Any] {
        try GoldenVectors.load("signaling-seal")
    }

    private func secret(_ vector: [String: Any]) throws -> Data {
        try GoldenVectors.hex(GoldenVectors.string(vector, "pairSecretHex"))
    }

    private func v2Clock(_ vector: [String: Any]) throws -> Int64 {
        try XCTUnwrap(vector["v2Ts"] as? NSNumber).int64Value
    }

    func testTheHkdfKeyOfThePairSecretMatchesTheVector() throws {
        let vector = try vector()
        let key = try SignalingCrypto.key(
            pairSecret: GoldenVectors.hex(GoldenVectors.string(vector, "pairSecretHex"))
        )

        let bytes = key.withUnsafeBytes { Data($0) }
        XCTAssertEqual(hexString(bytes), try GoldenVectors.string(vector, "keyHex"))
    }

    func testTheSaltAndInfoAreTheVectorsStrings() throws {
        let vector = try vector()
        let salt = String(decoding: SignalingCrypto.salt, as: UTF8.self)
        let info = String(decoding: SignalingCrypto.info, as: UTF8.self)
        XCTAssertEqual(salt, try GoldenVectors.string(vector, "hkdfSalt"))
        XCTAssertEqual(info, try GoldenVectors.string(vector, "hkdfInfo"))
    }

    func testASealedSignalWithTheFixedNonceMatchesTheVector() throws {
        let vector = try vector()
        let sealed = try SignalingCrypto.sealV1(
            Data(GoldenVectors.string(vector, "plaintextUtf8").utf8),
            pairSecret: GoldenVectors.hex(GoldenVectors.string(vector, "pairSecretHex")),
            pairId: GoldenVectors.string(vector, "pairId"),
            nonce: GoldenVectors.hex(GoldenVectors.string(vector, "nonceHex"))
        )

        XCTAssertEqual(hexString(sealed), try GoldenVectors.string(vector, "sealedHex"))
    }

    func testTheVectorOpensToItsPlaintextForItsPair() throws {
        let vector = try vector()
        let opened = try SignalingCrypto.open(
            GoldenVectors.hex(GoldenVectors.string(vector, "sealedHex")),
            pairSecret: GoldenVectors.hex(GoldenVectors.string(vector, "pairSecretHex")),
            pairId: GoldenVectors.string(vector, "pairId"),
            expectedSenderRole: .producer,
            replays: SignalingReplayGuard()
        )

        XCTAssertEqual(String(decoding: opened, as: UTF8.self), try GoldenVectors.string(vector, "plaintextUtf8"))
    }

    func testTheVectorDoesNotOpenForAnotherPair() throws {
        let vector = try vector()
        XCTAssertThrowsError(try SignalingCrypto.open(
            GoldenVectors.hex(GoldenVectors.string(vector, "sealedHex")),
            pairSecret: GoldenVectors.hex(GoldenVectors.string(vector, "pairSecretHex")),
            pairId: String(repeating: "00", count: 32),
            expectedSenderRole: .producer,
            replays: SignalingReplayGuard()
        )) { error in
            XCTAssertEqual(error as? SignalingCrypto.Failure, .checkFailed)
        }
    }

    func testAChangedByteDoesNotOpen() throws {
        let vector = try vector()
        var sealed = try GoldenVectors.hex(GoldenVectors.string(vector, "sealedHex"))
        sealed[sealed.count - 1] ^= 0x01
        XCTAssertThrowsError(try SignalingCrypto.open(
            sealed,
            pairSecret: GoldenVectors.hex(GoldenVectors.string(vector, "pairSecretHex")),
            pairId: GoldenVectors.string(vector, "pairId"),
            expectedSenderRole: .producer,
            replays: SignalingReplayGuard()
        ))
    }

    func testAnUnknownVersionIsNotSealed() throws {
        let vector = try vector()
        var sealed = try GoldenVectors.hex(GoldenVectors.string(vector, "sealedHex"))
        sealed[0] = 3
        XCTAssertThrowsError(try SignalingCrypto.open(
            sealed,
            pairSecret: GoldenVectors.hex(GoldenVectors.string(vector, "pairSecretHex")),
            pairId: GoldenVectors.string(vector, "pairId"),
            expectedSenderRole: .producer,
            replays: SignalingReplayGuard()
        )) { error in
            XCTAssertEqual(error as? SignalingCrypto.Failure, .notSealed)
        }
    }

    func testAVersionOneMessageIsRefusedWhenLegacyIsNotAccepted() throws {
        let vector = try vector()
        XCTAssertThrowsError(try SignalingCrypto.open(
            GoldenVectors.hex(GoldenVectors.string(vector, "sealedHex")),
            pairSecret: GoldenVectors.hex(GoldenVectors.string(vector, "pairSecretHex")),
            pairId: GoldenVectors.string(vector, "pairId"),
            expectedSenderRole: .producer,
            replays: SignalingReplayGuard(),
            acceptLegacy: false
        )) { error in
            XCTAssertEqual(error as? SignalingCrypto.Failure, .legacyRefused)
        }
    }

    func testAVersionTwoSealWithTheFixedNonceMatchesTheVector() throws {
        let vector = try vector()
        let sealed = try SignalingCrypto.sealV2(
            Data(GoldenVectors.string(vector, "v2PlaintextUtf8").utf8),
            pairSecret: secret(vector),
            pairId: GoldenVectors.string(vector, "pairId"),
            senderRole: .producer,
            timestampMillis: try v2Clock(vector),
            nonce: GoldenVectors.hex(GoldenVectors.string(vector, "v2NonceHex"))
        )

        XCTAssertEqual(hexString(sealed), try GoldenVectors.string(vector, "v2SealedHex"))
    }

    func testTheVersionTwoVectorOpensForItsRoleAndClock() throws {
        let vector = try vector()
        let opened = try SignalingCrypto.open(
            GoldenVectors.hex(GoldenVectors.string(vector, "v2SealedHex")),
            pairSecret: secret(vector),
            pairId: GoldenVectors.string(vector, "pairId"),
            expectedSenderRole: .producer,
            replays: SignalingReplayGuard(),
            clock: { try! self.v2Clock(vector) }
        )

        XCTAssertEqual(String(decoding: opened, as: UTF8.self), try GoldenVectors.string(vector, "v2PlaintextUtf8"))
    }

    func testAVersionTwoMessageIsReflectedAsAuthFailure() throws {
        let vector = try vector()
        XCTAssertThrowsError(try SignalingCrypto.open(
            GoldenVectors.hex(GoldenVectors.string(vector, "v2SealedHex")),
            pairSecret: secret(vector),
            pairId: GoldenVectors.string(vector, "pairId"),
            expectedSenderRole: .consumer,
            replays: SignalingReplayGuard(),
            clock: { try! self.v2Clock(vector) }
        )) { error in
            XCTAssertEqual(error as? SignalingCrypto.Failure, .checkFailed)
        }
    }

    func testTheSameVersionTwoMessageOpenedTwiceIsAReplay() throws {
        let secret = Data(repeating: 7, count: 32)
        let replays = SignalingReplayGuard()
        let sealed = try SignalingCrypto.sealV2(
            Data("offer".utf8), pairSecret: secret, pairId: "pair", senderRole: .consumer,
            timestampMillis: now, nonce: Data(repeating: 1, count: 12)
        )
        let open: () throws -> Data = { try SignalingCrypto.open(
            sealed, pairSecret: secret, pairId: "pair", expectedSenderRole: .consumer,
            replays: replays, clock: { self.now }
        ) }

        XCTAssertEqual(try open(), Data("offer".utf8))
        XCTAssertThrowsError(try open()) { error in
            XCTAssertEqual(error as? SignalingCrypto.Failure, .replay)
        }
    }

    func testAVersionTwoTimestampOutsideTheWindowIsSkew() throws {
        let secret = Data(repeating: 7, count: 32)
        let sealed = try SignalingCrypto.sealV2(
            Data("offer".utf8), pairSecret: secret, pairId: "pair", senderRole: .producer,
            timestampMillis: now, nonce: Data(repeating: 2, count: 12)
        )
        for clock in [now - SignalingCrypto.windowMillis - 1, now + SignalingCrypto.windowMillis + 1] {
            XCTAssertThrowsError(try SignalingCrypto.open(
                sealed, pairSecret: secret, pairId: "pair", expectedSenderRole: .producer,
                replays: SignalingReplayGuard(), clock: { clock }
            )) { error in
                XCTAssertEqual(error as? SignalingCrypto.Failure, .skew)
            }
        }
    }

    func testAChangedTimestampByteOfVersionTwoIsAuthFailure() throws {
        let secret = Data(repeating: 7, count: 32)
        var sealed = try SignalingCrypto.sealV2(
            Data("offer".utf8), pairSecret: secret, pairId: "pair", senderRole: .producer,
            timestampMillis: now, nonce: Data(repeating: 3, count: 12)
        )
        sealed[8] ^= 0x01
        XCTAssertThrowsError(try SignalingCrypto.open(
            sealed, pairSecret: secret, pairId: "pair", expectedSenderRole: .producer,
            replays: SignalingReplayGuard(), clock: { self.now }
        )) { error in
            XCTAssertEqual(error as? SignalingCrypto.Failure, .checkFailed)
        }
    }

    func testTheReplayGuardForgetsOldNoncesAndStaysWithinItsCapacity() {
        let guardian = SignalingReplayGuard()
        for index in 0..<(SignalingReplayGuard.capacity + 1) {
            XCTAssertTrue(guardian.accept(nonce: nonce(index), sentAt: now, nowMillis: now))
        }
        XCTAssertEqual(guardian.count, SignalingReplayGuard.capacity)
        XCTAssertFalse(guardian.accept(nonce: nonce(SignalingReplayGuard.capacity), sentAt: now, nowMillis: now))
        XCTAssertTrue(guardian.accept(nonce: nonce(0), sentAt: now, nowMillis: now))
    }

    func testAPairSecretOfTheWrongSizeIsRefused() {
        XCTAssertThrowsError(try SignalingCrypto.key(pairSecret: Data(count: 31))) { error in
            XCTAssertEqual(error as? SignalingCrypto.Failure, .badPairSecret)
        }
    }

    func testARandomSealOpensAgainAsItsProducerRole() throws {
        let secret = Data(repeating: 7, count: 32)
        let sealed = try SignalingCrypto.seal(Data("offer".utf8), pairSecret: secret, pairId: "pair")
        XCTAssertEqual(sealed.count, 1 + 8 + 12 + 5 + 16)
        XCTAssertEqual(sealed.first, 2)
        XCTAssertEqual(
            try SignalingCrypto.open(
                sealed,
                pairSecret: secret,
                pairId: "pair",
                expectedSenderRole: .producer,
                replays: SignalingReplayGuard()
            ),
            Data("offer".utf8)
        )
    }

    func testARandomSealDoesNotOpenAsTheConsumerRole() throws {
        let secret = Data(repeating: 7, count: 32)
        let sealed = try SignalingCrypto.seal(Data("offer".utf8), pairSecret: secret, pairId: "pair")
        XCTAssertThrowsError(try SignalingCrypto.open(
            sealed,
            pairSecret: secret,
            pairId: "pair",
            expectedSenderRole: .consumer,
            replays: SignalingReplayGuard()
        )) { error in
            XCTAssertEqual(error as? SignalingCrypto.Failure, .checkFailed)
        }
    }

    /// A distinct 12-byte nonce for `index`.
    private func nonce(_ index: Int) -> Data {
        var bytes = Data(count: 12)
        for position in 0..<8 {
            bytes[11 - position] = UInt8((index >> (8 * position)) & 0xFF)
        }
        return bytes
    }
}
