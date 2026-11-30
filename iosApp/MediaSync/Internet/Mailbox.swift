// Copyright 2026 The MediaSync Authors
// SPDX-License-Identifier: Apache-2.0

import Foundation

/// The WebSocket a mailbox talks through: URLSession's in the app, a fake in the tests.
protocol MailboxSocket: AnyObject {
    /// Queues [message]; `false` once the socket is closing.
    func sendBinary(_ message: Data) -> Bool
    func sendText(_ text: String)
    func close()
}

/// What a [MailboxSocket] reports, on its own thread.
protocol MailboxSocketEvents: AnyObject {
    func socketDidReceive(text: String)
    func socketDidReceive(binary: Data)
    /// The socket closed (`code` is the WebSocket close code).
    func socketDidClose(code: Int)
    /// The socket failed. [serverTimeSeconds] is the Worker's time when it refused for a clock that is off.
    func socketDidFail(_ error: Error, serverTimeSeconds: Int64?)
}

/// Opens a [MailboxSocket] to [url] with [headers] (the signed ones), reporting to [events].
protocol MailboxSocketOpener {
    func open(url: URL, headers: [String: String], events: MailboxSocketEvents) -> MailboxSocket
}

/// A pair's signaling mailbox at the Worker (ADR 0009 section 4), as transport/rendezvous SignalingMailbox.kt and the
/// sender side of InternetPath.kt's Mailbox: one WebSocket through which the two phones exchange sealed signals. The
/// Worker sends notices as text: `ready` (whether the other phone is online), `peer` (it came or went) and `error`.
/// `pong` is ignored; a `ping` every 45 s keeps the socket open. A binary message is a sealed signal, handed to the
/// handler as it came. Messages that arrive before a handler is set are kept and handed over when it is set.
///
/// Thread-safe: the socket's events and the callers may be on different threads.
final class Mailbox: MailboxSocketEvents {
    /// The mailbox is closed for good: the Worker dropped it, or it was closed here.
    private let condition = NSCondition()
    private var readyKnown = false
    private var peerOnline = false
    private var down = false
    private var socket: MailboxSocket?
    private var handler: ((Data) -> Void)?
    private var waiting: [Data] = []
    private var pinger: DispatchSourceTimer?
    private var failure: Error?

    private let url: URL
    private let headers: [String: String]
    private let opener: MailboxSocketOpener
    private let pingInterval: TimeInterval
    private let onServerTime: (Int64) -> Void
    private let log: (String) -> Void

    /// - Parameters:
    ///   - pingInterval: seconds between pings (45 in the app); tests give a short one.
    ///   - onServerTime: the Worker's time, when it refused the mailbox for a clock that is off (the signer corrects it).
    ///   - log: what happened, for the diagnostic log; never names files.
    init(
        url: URL,
        headers: [String: String],
        opener: MailboxSocketOpener,
        pingInterval: TimeInterval = 45,
        onServerTime: @escaping (Int64) -> Void = { _ in },
        log: @escaping (String) -> Void = { _ in }
    ) {
        self.url = url
        self.headers = headers
        self.opener = opener
        self.pingInterval = pingInterval
        self.onServerTime = onServerTime
        self.log = log
    }

    /// The error that closed the mailbox, if it failed rather than being closed.
    var closeFailure: Error? {
        condition.lock()
        defer { condition.unlock() }
        return failure
    }

    /// Opens the WebSocket and starts the pings.
    func open() {
        condition.lock()
        defer { condition.unlock() }
        guard socket == nil, !down else { return }
        let opened = opener.open(url: url, headers: headers, events: self)
        socket = opened
        startPinging(opened)
    }

    /// Whether the other phone is online, once the Worker said so; `nil` if the mailbox did not become ready in time, or
    /// closed before it did.
    func awaitReady(timeout: TimeInterval) -> Bool? {
        condition.lock()
        defer { condition.unlock() }
        let deadline = Date(timeIntervalSinceNow: timeout)
        while !readyKnown && !down {
            if !condition.wait(until: deadline) { break }
        }
        return readyKnown && !down ? peerOnline : nil
    }

    /// Whether the other phone is online within [timeout]: true as soon as it is, false if the time runs out first or the
    /// mailbox closes.
    func awaitPeer(timeout: TimeInterval) -> Bool {
        condition.lock()
        defer { condition.unlock() }
        let deadline = Date(timeIntervalSinceNow: timeout)
        while !peerOnline && !down {
            if !condition.wait(until: deadline) { break }
        }
        return peerOnline
    }

    /// Sends a sealed signal. `false` once the mailbox is closing.
    func send(_ sealed: Data) -> Bool {
        condition.lock()
        let current = socket
        let isDown = down
        condition.unlock()
        guard !isDown, let current else { return false }
        return current.sendBinary(sealed)
    }

    /// Where the sealed signals of the other phone go. The ones that came before are handed over now, in order.
    func setHandler(_ newHandler: @escaping (Data) -> Void) {
        condition.lock()
        handler = newHandler
        let pending = waiting
        waiting = []
        condition.unlock()
        pending.forEach(newHandler)
    }

    /// Closes the mailbox on purpose; no failure is recorded.
    func close() {
        condition.lock()
        let current = socket
        down = true
        stopPinging()
        condition.broadcast()
        condition.unlock()
        current?.close()
    }

    // MARK: MailboxSocketEvents

    func socketDidReceive(text: String) {
        guard text != "pong" else { return }
        guard let notice = (try? JSONSerialization.jsonObject(with: Data(text.utf8))) as? [String: Any],
              let type = notice["type"] as? String else {
            return
        }
        condition.lock()
        switch type {
        case "ready":
            readyKnown = true
            peerOnline = notice["peerOnline"] as? Bool ?? false
        case "peer":
            peerOnline = notice["online"] as? Bool ?? false
        case "error":
            log("The rendezvous Worker refused a signal: \(notice["code"] as? String ?? "unknown")")
        default:
            break
        }
        condition.broadcast()
        condition.unlock()
    }

    func socketDidReceive(binary: Data) {
        condition.lock()
        if let handler {
            condition.unlock()
            handler(binary)
        } else {
            waiting.append(binary)
            condition.unlock()
        }
    }

    func socketDidClose(code: Int) {
        // 4001: replaced by a newer connection of this phone; 4003: unpaired. Neither is a failure to report.
        log("The rendezvous Worker closed the mailbox (\(code))")
        stop(failure: nil)
    }

    func socketDidFail(_ error: Error, serverTimeSeconds: Int64?) {
        if let serverTimeSeconds { onServerTime(serverTimeSeconds) }
        log("The rendezvous Worker's mailbox dropped")
        stop(failure: error)
    }

    // MARK: private

    private func stop(failure error: Error?) {
        condition.lock()
        down = true
        failure = error
        stopPinging()
        condition.broadcast()
        condition.unlock()
    }

    /// Called with the lock held.
    private func startPinging(_ socket: MailboxSocket) {
        let timer = DispatchSource.makeTimerSource(queue: DispatchQueue(label: "mediasync.mailbox.ping"))
        timer.schedule(deadline: .now() + pingInterval, repeating: pingInterval)
        timer.setEventHandler { socket.sendText("ping") }
        timer.resume()
        pinger = timer
    }

    /// Called with the lock held.
    private func stopPinging() {
        pinger?.cancel()
        pinger = nil
    }
}

/// The real WebSocket: URLSessionWebSocketTask, its messages received in a loop until it closes.
final class URLSessionMailboxOpener: MailboxSocketOpener {
    private let session: URLSession

    init(session: URLSession = URLSession(configuration: .ephemeral)) {
        self.session = session
    }

    func open(url: URL, headers: [String: String], events: MailboxSocketEvents) -> MailboxSocket {
        var request = URLRequest(url: url)
        for (name, value) in headers {
            request.setValue(value, forHTTPHeaderField: name)
        }
        let task = session.webSocketTask(with: request)
        let socket = URLSessionMailboxSocket(task: task, events: events)
        task.resume()
        socket.receiveNext()
        return socket
    }
}

/// A WebSocket task as a [MailboxSocket].
private final class URLSessionMailboxSocket: MailboxSocket {
    private let task: URLSessionWebSocketTask
    private weak var events: MailboxSocketEvents?

    init(task: URLSessionWebSocketTask, events: MailboxSocketEvents) {
        self.task = task
        self.events = events
    }

    func sendBinary(_ message: Data) -> Bool {
        task.send(.data(message)) { _ in }
        return true
    }

    func sendText(_ text: String) {
        task.send(.string(text)) { _ in }
    }

    func close() {
        task.cancel(with: .normalClosure, reason: nil)
    }

    /// Receives one message, and the next after it, until the task ends.
    func receiveNext() {
        task.receive { [weak self] result in
            guard let self else { return }
            switch result {
            case let .success(.string(text)):
                self.events?.socketDidReceive(text: text)
                self.receiveNext()
            case let .success(.data(data)):
                self.events?.socketDidReceive(binary: data)
                self.receiveNext()
            case let .failure(error):
                let code = self.task.closeCode
                if code == .invalid {
                    let serverTime = (self.task.response as? HTTPURLResponse)?
                        .value(forHTTPHeaderField: RendezvousSigner.serverTimeHeader)
                        .flatMap { Int64($0) }
                    self.events?.socketDidFail(error, serverTimeSeconds: serverTime)
                } else {
                    self.events?.socketDidClose(code: code.rawValue)
                }
            @unknown default:
                self.events?.socketDidFail(RendezvousError.transport("Unknown WebSocket message"), serverTimeSeconds: nil)
            }
        }
    }
}
