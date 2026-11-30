// Copyright 2026 The MediaSync Authors
// SPDX-License-Identifier: Apache-2.0

import CryptoKit
import Foundation
import Security

/// Signs requests to the rendezvous Worker (docs/adr/0009-rendezvous-device-authentication.md), the same as
/// transport/rendezvous RendezvousSigner.kt. Every request carries this phone's certificate and an ECDSA signature by
/// its identity key over the canonical string, so the Worker knows which device asks without any account or secret.
final class RendezvousSigner {
    static let certificateHeader = "X-MediaSync-Certificate"
    static let timestampHeader = "X-MediaSync-Timestamp"
    static let nonceHeader = "X-MediaSync-Nonce"
    static let signatureHeader = "X-MediaSync-Signature"
    /// In an `auth_clock_skew` refusal: the Worker's time, Unix seconds.
    static let serverTimeHeader = "X-MediaSync-Server-Time"

    /// The device's certificate, DER: its SHA-256 is the device id that paired phones pin.
    let certificate: Data
    /// The SHA-256 of [certificate].
    let deviceId: Data

    private let sign: (Data) throws -> Data
    private let clock: () -> Date
    private let randomNonce: () -> Data
    private let lock = NSLock()
    private var offsetSeconds: Int64 = 0

    /// - Parameters:
    ///   - sign: signs the canonical string's UTF-8 bytes with the identity key; returns the DER signature.
    ///   - clock: now; tests give a fixed one.
    ///   - randomNonce: 16 random bytes; tests give fixed ones.
    init(
        certificate: Data,
        sign: @escaping (Data) throws -> Data,
        clock: @escaping () -> Date = Date.init,
        randomNonce: @escaping () -> Data = RendezvousSigner.randomBytes16
    ) {
        self.certificate = certificate
        self.deviceId = deviceIdOf(certificate: certificate)
        self.sign = sign
        self.clock = clock
        self.randomNonce = randomNonce
    }

    /// The four authentication headers for a request to [url] with [body] (empty when there is none).
    func headers(method: String, url: URL, body: Data = Data()) throws -> [String: String] {
        let timestamp = String(currentSeconds())
        let nonce = base64Url(randomNonce())
        let canonical = canonicalString(method: method, url: url, timestamp: timestamp, nonce: nonce, body: body)
        let signature = try sign(Data(canonical.utf8))
        return [
            Self.certificateHeader: base64Url(certificate),
            Self.timestampHeader: timestamp,
            Self.nonceHeader: nonce,
            Self.signatureHeader: base64Url(signature),
        ]
    }

    /// After an `auth_clock_skew` refusal: the Worker's time, so the retry is signed with a corrected timestamp.
    func adjustClock(serverTimeSeconds: Int64) {
        lock.lock()
        defer { lock.unlock() }
        offsetSeconds = serverTimeSeconds - Int64(clock().timeIntervalSince1970)
    }

    private func currentSeconds() -> Int64 {
        lock.lock()
        defer { lock.unlock() }
        return Int64(clock().timeIntervalSince1970) + offsetSeconds
    }

    static func randomBytes16() -> Data {
        var bytes = [UInt8](repeating: 0, count: 16)
        _ = SecRandomCopyBytes(kSecRandomDefault, bytes.count, &bytes)
        return Data(bytes)
    }
}

/// What a request's signature covers (ADR 0009 section 1): eight lines joined by "\n". The host is lower case, with its
/// port only when it isn't the scheme's default; the path and the query exactly as sent; the body by its SHA-256.
func canonicalString(method: String, url: URL, timestamp: String, nonce: String, body: Data) -> String {
    let components = URLComponents(url: url, resolvingAgainstBaseURL: false)
    let host = (url.host ?? "").lowercased()
    let scheme = (url.scheme ?? "").lowercased()
    var defaultPort: Int? = nil
    if scheme == "https" || scheme == "wss" {
        defaultPort = 443
    } else if scheme == "http" || scheme == "ws" {
        defaultPort = 80
    }
    let authority: String
    if let port = url.port, port != defaultPort {
        authority = "\(host):\(port)"
    } else {
        authority = host
    }
    let rawPath = components?.percentEncodedPath ?? url.path
    let rawQuery = components?.percentEncodedQuery ?? ""
    return [
        authVersion,
        method.uppercased(),
        authority,
        rawPath.isEmpty ? "/" : rawPath,
        rawQuery,
        timestamp,
        nonce,
        hexString(SHA256.hash(data: body)),
    ].joined(separator: "\n")
}

/// A device's id: the SHA-256 of its DER certificate.
func deviceIdOf(certificate: Data) -> Data {
    Data(SHA256.hash(data: certificate))
}

/// A pair's mailbox at the Worker: the SHA-256 (hex) of the label, the consumer's id and the producer's id, as
/// transport/rendezvous `pairId` does (ADR 0009 section 2). Not a secret.
func pairId(consumer: Data, producer: Data) -> String {
    var input = Data(pairLabel.utf8)
    input += consumer
    input += producer
    return hexString(SHA256.hash(data: input))
}

/// Base64url without padding, as the Kotlin side writes it.
func base64Url(_ bytes: Data) -> String {
    bytes.base64EncodedString()
        .replacingOccurrences(of: "+", with: "-")
        .replacingOccurrences(of: "/", with: "_")
        .replacingOccurrences(of: "=", with: "")
}

func hexString<Digest: Sequence>(_ digest: Digest) -> String where Digest.Element == UInt8 {
    digest.map { String(format: "%02x", $0) }.joined()
}

private let authVersion = "MEDIASYNC-AUTH-V1"
private let pairLabel = "mediasync-pair-v1"
