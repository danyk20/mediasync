// Copyright 2026 The MediaSync Authors
// SPDX-License-Identifier: Apache-2.0

import CryptoKit
import XCTest

/// The sealed signals must be the bytes the Kotlin SignalingCipher makes (ADR 0009 section 4): the golden vector fixes the
/// HKDF key, a sealed message with a fixed nonce, and that it opens only for its pair.
final class SignalingCryptoTests: XCTestCase {
    private func vector() throws -> [String: Any] {
        try GoldenVectors.load("signaling-seal")
    }

    func testTheHkdfKeyOfThePairSecretMatchesTheVector() throws {
        let vector = try vector()
        let key = try SignalingCrypto.key(pairSecret: GoldenVectors.hex(GoldenVectors.string(vector, "pairSecretHex")))

        let bytes = key.withUnsafeBytes { Data($0) }
        XCTAssertEqual(hexString(bytes), try GoldenVectors.string(vector, "keyHex"))
    }

    func testTheSaltAndInfoAreTheVectorsStrings() throws {
        let vector = try vector()
        XCTAssertEqual(String(decoding: SignalingCrypto.salt, as: UTF8.self), try GoldenVectors.string(vector, "hkdfSalt"))
        XCTAssertEqual(String(decoding: SignalingCrypto.info, as: UTF8.self), try GoldenVectors.string(vector, "hkdfInfo"))
    }

    func testASealedSignalWithTheFixedNonceMatchesTheVector() throws {
        let vector = try vector()
        let sealed = try SignalingCrypto.seal(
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
            pairId: GoldenVectors.string(vector, "pairId")
        )

        XCTAssertEqual(String(decoding: opened, as: UTF8.self), try GoldenVectors.string(vector, "plaintextUtf8"))
    }

    func testTheVectorDoesNotOpenForAnotherPair() throws {
        let vector = try vector()
        XCTAssertThrowsError(try SignalingCrypto.open(
            GoldenVectors.hex(GoldenVectors.string(vector, "sealedHex")),
            pairSecret: GoldenVectors.hex(GoldenVectors.string(vector, "pairSecretHex")),
            pairId: String(repeating: "00", count: 32)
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
            pairId: GoldenVectors.string(vector, "pairId")
        ))
    }

    func testAnUnknownVersionIsNotSealed() throws {
        let vector = try vector()
        var sealed = try GoldenVectors.hex(GoldenVectors.string(vector, "sealedHex"))
        sealed[0] = 2
        XCTAssertThrowsError(try SignalingCrypto.open(
            sealed,
            pairSecret: GoldenVectors.hex(GoldenVectors.string(vector, "pairSecretHex")),
            pairId: GoldenVectors.string(vector, "pairId")
        )) { error in
            XCTAssertEqual(error as? SignalingCrypto.Failure, .notSealed)
        }
    }

    func testAPairSecretOfTheWrongSizeIsRefused() {
        XCTAssertThrowsError(try SignalingCrypto.key(pairSecret: Data(count: 31))) { error in
            XCTAssertEqual(error as? SignalingCrypto.Failure, .badPairSecret)
        }
    }

    func testARandomSealOpensAgain() throws {
        let secret = Data(repeating: 7, count: 32)
        let sealed = try SignalingCrypto.seal(Data("offer".utf8), pairSecret: secret, pairId: "pair")
        XCTAssertEqual(sealed.count, 1 + 12 + 5 + 16)
        XCTAssertEqual(try SignalingCrypto.open(sealed, pairSecret: secret, pairId: "pair"), Data("offer".utf8))
    }
}
