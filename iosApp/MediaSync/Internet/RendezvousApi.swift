// Copyright 2026 The MediaSync Authors
// SPDX-License-Identifier: Apache-2.0

import Foundation

/// One HTTP answer: its status, its headers (names in lower case) and its body.
struct HTTPResult {
    let status: Int
    let headers: [String: String]
    let body: Data
}

/// Sends one HTTP request and waits for the answer. Blocking: the callers run on the sync engine's threads, never the
/// main thread.
protocol HTTPTransport {
    func send(_ request: URLRequest) throws -> HTTPResult
}

/// The real transport: URLSession, waited for on a semaphore.
final class URLSessionTransport: HTTPTransport {
    private let session: URLSession

    init(session: URLSession = .shared) {
        self.session = session
    }

    func send(_ request: URLRequest) throws -> HTTPResult {
        let done = DispatchSemaphore(value: 0)
        var outcome: Result<HTTPResult, Error> = .failure(RendezvousError.transport("No answer"))
        session.dataTask(with: request) { data, response, error in
            if let error {
                outcome = .failure(RendezvousError.transport(error.localizedDescription))
            } else if let http = response as? HTTPURLResponse {
                var headers: [String: String] = [:]
                for (name, value) in http.allHeaderFields {
                    if let name = name as? String, let value = value as? String {
                        headers[name.lowercased()] = value
                    }
                }
                outcome = .success(HTTPResult(status: http.statusCode, headers: headers, body: data ?? Data()))
            }
            done.signal()
        }.resume()
        done.wait()
        return try outcome.get()
    }
}

/// The Worker refused, or the call did not reach it. [code] is the Worker's error code (ADR 0009), e.g.
/// `pair_not_found`, `rate_limited`, `wake_throttled`; `http_<status>` when it gave none.
enum RendezvousError: Error, Equatable {
    case refused(code: String, status: Int, message: String, retryAfterSeconds: Int64?)
    case transport(String)
    case badAnswer(String)
}

/// How long one Worker request may take. A request made for a caller with a deadline gets the time left until it, at most
/// 20 s and at least 1 s; no time left means the request is not sent at all.
enum RequestBudget {
    static let maxTimeout: TimeInterval = 20
    static let minTimeout: TimeInterval = 1

    /// The timeout for a request with [timeLeft] seconds to the deadline; `nil` when none is left.
    static func timeout(timeLeft: TimeInterval) -> TimeInterval? {
        guard timeLeft > 0 else { return nil }
        return max(minTimeout, min(maxTimeout, timeLeft))
    }
}

/// The TURN and STUN servers for a pair, as the Worker gives them (`POST /v1/pairs/{id}/ice-servers`).
struct IceServerList: Equatable {
    struct Server: Equatable {
        let urls: [String]
        let username: String?
        let credential: String?
    }

    let servers: [Server]
    /// Whether TURN is offered now; when not, a relay-less connection is all there is.
    let relayAvailable: Bool
}

/// The rendezvous Worker's API as a phone calls it: every request signed by [signer]. The same calls as
/// transport/rendezvous RendezvousClient.kt, on the same paths. Blocking; run it off the main thread.
///
/// A clock the Worker finds off is corrected once, and the request retried.
final class RendezvousApi {
    private let baseURL: URL
    private let signer: RendezvousSigner
    private let transport: HTTPTransport

    init(baseURL: URL, signer: RendezvousSigner, transport: HTTPTransport = URLSessionTransport()) {
        self.baseURL = baseURL
        self.signer = signer
        self.transport = transport
    }

    /// As the producer: the ICE servers of the pair, STUN always and TURN while the relay budget allows. [deadline] bounds
    /// the request (see RequestBudget); without one it waits up to 20 s.
    func iceServers(pairId: String, deadline: Date? = nil) throws -> IceServerList {
        let body = try call("POST", "/v1/pairs/\(pairId)/ice-servers", body: [:], deadline: deadline)
        let object = try jsonObject(body)
        let servers = (object["iceServers"] as? [[String: Any]] ?? []).map { entry in
            IceServerList.Server(
                urls: entry["urls"] as? [String] ?? [],
                username: entry["username"] as? String,
                credential: entry["credential"] as? String
            )
        }
        let relay = object["relay"] as? [String: Any] ?? [:]
        return IceServerList(servers: servers, relayAvailable: relay["available"] as? Bool ?? false)
    }

    /// As the producer: wakes the consumer through FCM when it is offline (PLAN §10.4). [deadline] as for [iceServers].
    func wake(pairId: String, deadline: Date? = nil) throws {
        _ = try call("POST", "/v1/pairs/\(pairId)/wake", body: [:], deadline: deadline)
    }

    /// During a relayed session: the cumulative bytes of [session] (16 random bytes, base64url) so far.
    func reportRelayUsage(pairId: String, session: String, relayedBytes: Int64) throws {
        _ = try call(
            "POST",
            "/v1/pairs/\(pairId)/relay-usage",
            body: ["session": session, "relayedBytes": relayedBytes]
        )
    }

    private func call(_ method: String, _ path: String, body: [String: Any], deadline: Date? = nil) throws -> Data {
        let bytes = try JSONSerialization.data(withJSONObject: body, options: [.sortedKeys])
        var result = try send(method, path, bytes, deadline: deadline)
        if result.status == 401, errorCode(result.body) == "auth_clock_skew",
           let serverTime = result.headers[RendezvousSigner.serverTimeHeader.lowercased()].flatMap({ Int64($0) }) {
            signer.adjustClock(serverTimeSeconds: serverTime)
            result = try send(method, path, bytes, deadline: deadline)
        }
        guard (200...299).contains(result.status) else { throw refusal(result) }
        return result.body
    }

    private func send(_ method: String, _ path: String, _ body: Data, deadline: Date?) throws -> HTTPResult {
        let timeout: TimeInterval
        if let deadline {
            guard let budget = RequestBudget.timeout(timeLeft: deadline.timeIntervalSinceNow) else {
                throw RendezvousError.transport("No time left for \(path)")
            }
            timeout = budget
        } else {
            timeout = RequestBudget.maxTimeout
        }
        guard let url = URL(string: path, relativeTo: baseURL) else {
            throw RendezvousError.badAnswer("No URL for \(path)")
        }
        var request = URLRequest(url: url)
        request.httpMethod = method
        request.timeoutInterval = timeout
        for (name, value) in try signer.headers(method: method, url: url, body: body) {
            request.setValue(value, forHTTPHeaderField: name)
        }
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.httpBody = body
        return try transport.send(request)
    }

    private func refusal(_ result: HTTPResult) -> RendezvousError {
        let error = errorObject(result.body)
        return .refused(
            code: error?["code"] as? String ?? "http_\(result.status)",
            status: result.status,
            message: error?["message"] as? String ?? "The rendezvous Worker answered \(result.status)",
            retryAfterSeconds: result.headers["retry-after"].flatMap { Int64($0) }
        )
    }

    private func errorCode(_ body: Data) -> String? {
        errorObject(body)?["code"] as? String
    }

    private func errorObject(_ body: Data) -> [String: Any]? {
        let object = try? JSONSerialization.jsonObject(with: body) as? [String: Any]
        return object?["error"] as? [String: Any]
    }

    private func jsonObject(_ body: Data) throws -> [String: Any] {
        guard let object = try JSONSerialization.jsonObject(with: body) as? [String: Any] else {
            throw RendezvousError.badAnswer("The answer is not a JSON object")
        }
        return object
    }
}
