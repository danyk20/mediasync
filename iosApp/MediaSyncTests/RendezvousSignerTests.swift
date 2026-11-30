// Copyright 2026 The MediaSync Authors
// SPDX-License-Identifier: Apache-2.0

import Foundation
import Security
import XCTest

/// The signed requests must be the ones the Kotlin RendezvousSigner makes and the Worker verifies (ADR 0009): the canonical
/// string, the ids, and a signature that checks against the certificate's key.
final class RendezvousSignerTests: XCTestCase {
    private func vector() throws -> [String: Any] {
        try GoldenVectors.load("request-signature")
    }

    private func certificate(of vector: [String: Any]) throws -> Data {
        try GoldenVectors.base64Url(GoldenVectors.string(vector, "certificate"))
    }

    func testTheDeviceIdIsTheVectorsDeviceId() throws {
        let vector = try vector()
        let id = deviceIdOf(certificate: try certificate(of: vector))
        XCTAssertEqual(hexString(id), try GoldenVectors.string(vector, "deviceId"))
    }

    func testThePairIdOfTheTwoDevicesMatchesTheVector() throws {
        let vector = try vector()
        let id = pairId(
            consumer: try GoldenVectors.hex(GoldenVectors.string(vector, "deviceId")),
            producer: try GoldenVectors.hex(GoldenVectors.string(vector, "producerId"))
        )
        XCTAssertEqual(id, try GoldenVectors.string(vector, "pairId"))
    }

    func testTheCanonicalStringOfTheSignedRequestMatchesTheVector() throws {
        let vector = try vector()
        let canonical = canonicalString(
            method: try GoldenVectors.string(vector, "method"),
            url: try XCTUnwrap(URL(string: GoldenVectors.string(vector, "url"))),
            timestamp: try GoldenVectors.string(vector, "timestamp"),
            nonce: try GoldenVectors.string(vector, "nonce"),
            body: Data(try GoldenVectors.string(vector, "body").utf8)
        )
        XCTAssertEqual(canonical, try GoldenVectors.string(vector, "canonicalString"))
    }

    func testTheVectorsSignatureVerifiesWithTheCertificatesKey() throws {
        let vector = try vector()
        let certificateData = try certificate(of: vector) as CFData
        let cert = try XCTUnwrap(SecCertificateCreateWithData(nil, certificateData))
        let publicKey = try XCTUnwrap(SecCertificateCopyKey(cert))
        let message = Data(try GoldenVectors.string(vector, "canonicalString").utf8) as CFData
        let signature = try GoldenVectors.base64Url(GoldenVectors.string(vector, "signature")) as CFData

        XCTAssertTrue(SecKeyVerifySignature(publicKey, .ecdsaSignatureMessageX962SHA256, message, signature, nil))
    }

    func testHeadersCarryTheCertificateTheTimeTheNonceAndTheSignatureOfTheCanonicalString() throws {
        let vector = try vector()
        var signed: [Data] = []
        let signer = RendezvousSigner(
            certificate: try certificate(of: vector),
            sign: { message in
                signed.append(message)
                return Data([0x30, 0x00])
            },
            clock: { Date(timeIntervalSince1970: 1_792_000_000.9) },
            randomNonce: { Data(repeating: 0, count: 16) }
        )
        let url = try XCTUnwrap(URL(string: "https://rendezvous.example.com/v1/pairs/abc/relay-usage"))

        let headers = try signer.headers(method: "POST", url: url, body: Data("{}".utf8))

        XCTAssertEqual(headers[RendezvousSigner.certificateHeader], try GoldenVectors.string(vector, "certificate"))
        XCTAssertEqual(headers[RendezvousSigner.timestampHeader], "1792000000")
        XCTAssertEqual(headers[RendezvousSigner.nonceHeader], "AAAAAAAAAAAAAAAAAAAAAA")
        XCTAssertEqual(headers[RendezvousSigner.signatureHeader], "MAA")
        XCTAssertEqual(
            String(decoding: try XCTUnwrap(signed.first), as: UTF8.self),
            canonicalString(
                method: "POST",
                url: url,
                timestamp: "1792000000",
                nonce: "AAAAAAAAAAAAAAAAAAAAAA",
                body: Data("{}".utf8)
            )
        )
    }

    func testTheClockOffsetFromTheWorkerIsAddedToTheTimestamp() throws {
        let vector = try vector()
        let signer = RendezvousSigner(
            certificate: try certificate(of: vector),
            sign: { _ in Data() },
            clock: { Date(timeIntervalSince1970: 1000) }
        )
        signer.adjustClock(serverTimeSeconds: 1500)
        let url = try XCTUnwrap(URL(string: "https://rendezvous.example.com/v1/pairs/abc/wake"))

        let headers = try signer.headers(method: "POST", url: url)

        XCTAssertEqual(headers[RendezvousSigner.timestampHeader], "1500")
    }

    func testCanonicalStringLowersTheHostAndDropsTheDefaultPort() throws {
        let plain = canonicalString(
            method: "get",
            url: try XCTUnwrap(URL(string: "HTTPS://Rendezvous.Example.com:443/v1/x?a=1")),
            timestamp: "1",
            nonce: "n",
            body: Data()
        )
        XCTAssertTrue(plain.hasPrefix("MEDIASYNC-AUTH-V1\nGET\nrendezvous.example.com\n/v1/x\na=1\n1\nn\n"))

        let port = canonicalString(
            method: "GET",
            url: try XCTUnwrap(URL(string: "https://rendezvous.example.com:8443/v1/x")),
            timestamp: "1",
            nonce: "n",
            body: Data()
        )
        XCTAssertTrue(port.contains("\nrendezvous.example.com:8443\n"))
    }
}

/// Stands in for the Worker: records each request and answers with the next scripted answer.
final class ScriptedTransport: HTTPTransport {
    private(set) var requests: [URLRequest] = []
    private var answers: [HTTPResult]

    init(answers: [HTTPResult]) {
        self.answers = answers
    }

    func send(_ request: URLRequest) throws -> HTTPResult {
        requests.append(request)
        guard !answers.isEmpty else { throw RendezvousError.transport("No scripted answer left") }
        return answers.removeFirst()
    }
}

final class RendezvousApiTests: XCTestCase {
    private let base = URL(string: "https://rendezvous.example.com")!

    private func signer(clock: @escaping () -> Date = { Date(timeIntervalSince1970: 1000) }) throws -> RendezvousSigner {
        let vector = try GoldenVectors.load("request-signature")
        return RendezvousSigner(
            certificate: try GoldenVectors.base64Url(GoldenVectors.string(vector, "certificate")),
            sign: { _ in Data([0x30, 0x00]) },
            clock: clock,
            randomNonce: { Data(repeating: 1, count: 16) }
        )
    }

    private func json(_ text: String, status: Int = 200, headers: [String: String] = [:]) -> HTTPResult {
        HTTPResult(status: status, headers: headers, body: Data(text.utf8))
    }

    func testIceServersAreAskedWithASignedPostAndParsed() throws {
        let transport = ScriptedTransport(answers: [json("""
        {"iceServers":[{"urls":["stun:stun.example.com:3478"]},
        {"urls":["turn:turn.example.com:3478"],"username":"u","credential":"c"}],
        "ttlSeconds":600,"relay":{"available":true}}
        """)])
        let api = RendezvousApi(baseURL: base, signer: try signer(), transport: transport)

        let ice = try api.iceServers(pairId: "pair1")

        XCTAssertEqual(ice.relayAvailable, true)
        XCTAssertEqual(ice.servers.count, 2)
        XCTAssertEqual(ice.servers[1].username, "u")
        let request = try XCTUnwrap(transport.requests.first)
        XCTAssertEqual(request.httpMethod, "POST")
        XCTAssertEqual(request.url?.path, "/v1/pairs/pair1/ice-servers")
        XCTAssertEqual(request.httpBody, Data("{}".utf8))
        XCTAssertNotNil(request.value(forHTTPHeaderField: RendezvousSigner.signatureHeader))
        XCTAssertEqual(request.value(forHTTPHeaderField: "Content-Type"), "application/json")
    }

    func testTheSignatureCoversTheBodyThatIsSent() throws {
        var signedMessages: [String] = []
        let vector = try GoldenVectors.load("request-signature")
        let recording = RendezvousSigner(
            certificate: try GoldenVectors.base64Url(GoldenVectors.string(vector, "certificate")),
            sign: { message in
                signedMessages.append(String(decoding: message, as: UTF8.self))
                return Data([0x30, 0x00])
            },
            clock: { Date(timeIntervalSince1970: 1000) },
            randomNonce: { Data(repeating: 1, count: 16) }
        )
        let transport = ScriptedTransport(answers: [json("{}")])
        let api = RendezvousApi(baseURL: base, signer: recording, transport: transport)

        try api.reportRelayUsage(pairId: "pair1", session: "AAAAAAAAAAAAAAAAAAAAAA", relayedBytes: 1_048_576)

        let request = try XCTUnwrap(transport.requests.first)
        let body = try XCTUnwrap(request.httpBody)
        let sent = try JSONSerialization.jsonObject(with: body) as? [String: Any]
        XCTAssertEqual((sent?["relayedBytes"] as? NSNumber)?.int64Value, 1_048_576)
        let expected = canonicalString(
            method: "POST",
            url: try XCTUnwrap(request.url),
            timestamp: "1000",
            nonce: request.value(forHTTPHeaderField: RendezvousSigner.nonceHeader) ?? "",
            body: body
        )
        XCTAssertEqual(signedMessages, [expected])
    }

    func testAClockTheWorkerFindsOffIsCorrectedOnceAndTheRequestRetried() throws {
        let transport = ScriptedTransport(answers: [
            json(#"{"error":{"code":"auth_clock_skew","message":"late"}}"#, status: 401, headers: [
                RendezvousSigner.serverTimeHeader.lowercased(): "2000",
            ]),
            json("{}"),
        ])
        let api = RendezvousApi(baseURL: base, signer: try signer(), transport: transport)

        try api.wake(pairId: "pair1")

        XCTAssertEqual(transport.requests.count, 2)
        XCTAssertEqual(transport.requests[1].value(forHTTPHeaderField: RendezvousSigner.timestampHeader), "2000")
    }

    func testARefusalCarriesTheWorkersCode() throws {
        let transport = ScriptedTransport(answers: [
            json(#"{"error":{"code":"wake_throttled","message":"Wait"}}"#, status: 429, headers: ["retry-after": "30"]),
        ])
        let api = RendezvousApi(baseURL: base, signer: try signer(), transport: transport)

        XCTAssertThrowsError(try api.wake(pairId: "pair1")) { error in
            XCTAssertEqual(
                error as? RendezvousError,
                .refused(code: "wake_throttled", status: 429, message: "Wait", retryAfterSeconds: 30)
            )
        }
    }

    func testARefusalWithoutACodeNamesItsStatus() throws {
        let transport = ScriptedTransport(answers: [json("gone", status: 503)])
        let api = RendezvousApi(baseURL: base, signer: try signer(), transport: transport)

        XCTAssertThrowsError(try api.wake(pairId: "pair1")) { error in
            XCTAssertEqual(
                error as? RendezvousError,
                .refused(code: "http_503", status: 503, message: "The rendezvous Worker answered 503", retryAfterSeconds: nil)
            )
        }
    }
}
