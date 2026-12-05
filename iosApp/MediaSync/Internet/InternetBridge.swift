// Copyright 2026 The MediaSync Authors
// SPDX-License-Identifier: Apache-2.0

import Foundation
import MediaSyncShared
import os

/// The Swift side of internet sync, as the Kotlin sender calls it (IosInternetBridge, M11 F4): the Worker's pair, the
/// mailbox, the wake-up, the WebRTC data channel and the relay reports. The Kotlin side wraps the channel for the sync
/// engine; the protocol code is in this folder, and the Kotlin contract is in platform/ios IosInternetBridge.kt.
///
/// The calls block (they run on the sync engine's threads, never the main thread).
final class InternetBridge: NSObject, IosInternetBridge {
    /// The waits of InternetPath.kt's Timeouts: the mailbox opens in 15 s; a woken receiving phone comes online in 30 s.
    static let readyTimeout: TimeInterval = 15
    static let wakeTimeout: TimeInterval = 30

    private let transport: HTTPTransport
    private let opener: MailboxSocketOpener
    private let log: (String) -> Void
    private let lock = NSLock()
    /// The signer of this phone, made at the first call from the Kotlin side's identity; the identity does not change
    /// while the app runs, and the signer keeps the clock correction that the Worker asked for.
    private var signer: RendezvousSigner?

    init(
        transport: HTTPTransport = URLSessionTransport(),
        opener: MailboxSocketOpener = URLSessionMailboxOpener(),
        log: @escaping (String) -> Void = { message in
            Logger(subsystem: "io.github.danyk20.mediasync", category: "internet").info("\(message, privacy: .public)")
        }
    ) {
        self.transport = transport
        self.opener = opener
        self.log = log
    }

    /// Connects to the device [consumerId] as the sending phone, signed by [requestSigner]: opens the mailbox, wakes the
    /// consumer if it is offline and waits for it, then sets up the data channel. Returns `nil` when there is no way to it
    /// now; [timeoutMillis] is the time for the channel to open.
    func connect(
        worker: String,
        consumerId: KotlinByteArray,
        pairSecret: KotlinByteArray,
        signer requestSigner: IosRequestSigner,
        timeoutMillis: Int64
    ) -> IosMessageChannel? {
        let consumer = consumerId.toData()
        let secret = pairSecret.toData()
        // The whole connection, including the mailbox and wake-up waits, ends by this deadline: a background run passes
        // less time than a foreground one (BackgroundDeadline.kt), and nothing here may wait past it.
        let deadline = Date(timeIntervalSinceNow: Double(timeoutMillis) / 1000)
        func left() -> TimeInterval { max(0, deadline.timeIntervalSinceNow) }
        do {
            let signer = currentSigner(requestSigner)
            let pair = pairId(consumer: consumer, producer: signer.deviceId)
            let api = try makeApi(worker, signer)
            let ice = try api.iceServers(pairId: pair, deadline: deadline)
            if !ice.relayAvailable {
                log("The relay is unavailable; direct connections only")
            }
            let url = try mailboxURL(worker, pair: pair)
            let mailbox = Mailbox(
                url: url,
                headers: try signer.headers(method: "GET", url: url),
                opener: opener,
                onServerTime: { signer.adjustClock(serverTimeSeconds: $0) },
                log: log
            )
            mailbox.open()

            guard let peerOnline = mailbox.awaitReady(timeout: min(Self.readyTimeout, left())) else {
                mailbox.close()
                log("The rendezvous Worker didn't open the mailbox")
                return nil
            }
            if !peerOnline {
                do {
                    try api.wake(pairId: pair, deadline: deadline)
                } catch {
                    mailbox.close()
                    log("The receiving phone isn't online, and couldn't be woken")
                    return nil
                }
                log("The receiving phone isn't online; woke it")
                guard mailbox.awaitPeer(timeout: min(Self.wakeTimeout, left())) else {
                    mailbox.close()
                    log("The receiving phone didn't come online in time")
                    return nil
                }
            }

            let attempt = WebRtcAttempt(session: UUID().uuidString) { signal in
                guard let encoded = try? signal.encoded(),
                      let sealed = try? SignalingCrypto.seal(encoded, pairSecret: secret, pairId: pair) else {
                    return
                }
                _ = mailbox.send(sealed)
            }
            // The phone on the other end is the consumer: its signals are sealed as the consumer.
            let replays = SignalingReplayGuard()
            mailbox.setHandler { sealed in
                guard let opened = try? SignalingCrypto.open(
                    sealed,
                    pairSecret: secret,
                    pairId: pair,
                    expectedSenderRole: .consumer,
                    replays: replays
                ),
                      let signal = try? Signal.decode(opened) else {
                    self.log("A signal that wasn't sealed for this pair was ignored")
                    return
                }
                attempt.apply(signal)
            }
            attempt.start(servers: ice.servers)
            guard attempt.awaitOpen(timeout: left()) else {
                attempt.giveUp()
                mailbox.close()
                log("The internet connection didn't open")
                return nil
            }
            return InternetChannel(attempt: attempt, mailbox: mailbox)
        } catch {
            log("No internet connection to the receiving phone: \(error.localizedDescription)")
            return nil
        }
    }

    /// Reports the cumulative bytes that went through the relay of the pair with [consumerId] (PLAN §8.5). `false` when the
    /// Worker didn't take it; the next report tries again.
    func reportRelayUsage(
        worker: String,
        consumerId: KotlinByteArray,
        session: String,
        relayedBytes: Int64,
        signer requestSigner: IosRequestSigner
    ) -> Bool {
        do {
            let signer = currentSigner(requestSigner)
            let pair = pairId(consumer: consumerId.toData(), producer: signer.deviceId)
            try makeApi(worker, signer).reportRelayUsage(pairId: pair, session: session, relayedBytes: relayedBytes)
            return true
        } catch {
            log("Couldn't report the bytes relayed: \(error.localizedDescription)")
            return false
        }
    }

    /// The signer of this phone: made at the first call, from the Kotlin side's certificate and its signatures.
    private func currentSigner(_ requestSigner: IosRequestSigner) -> RendezvousSigner {
        lock.lock()
        defer { lock.unlock() }
        if let signer {
            return signer
        }
        let made = RendezvousSigner(
            certificate: requestSigner.certificateDer().toData(),
            sign: { data in try requestSigner.sign(data: KotlinByteArray.from(data)).toData() }
        )
        signer = made
        return made
    }

    private func makeApi(_ worker: String, _ signer: RendezvousSigner) throws -> RendezvousApi {
        guard let base = URL(string: worker) else {
            throw RendezvousError.badAnswer("The Worker's address is not a URL")
        }
        return RendezvousApi(baseURL: base, signer: signer, transport: transport)
    }

    /// The mailbox's WebSocket address at the Worker: the same host, with `wss`, and the pair's path.
    private func mailboxURL(_ worker: String, pair: String) throws -> URL {
        guard var parts = URLComponents(string: worker) else {
            throw RendezvousError.badAnswer("The Worker's address is not a URL")
        }
        parts.scheme = parts.scheme == "http" ? "ws" : "wss"
        guard let base = parts.url, let url = URL(string: "/v1/pairs/\(pair)/signal", relativeTo: base) else {
            throw RendezvousError.badAnswer("No mailbox address")
        }
        return url
    }
}

/// The open channel as the sync engine sees it (IosMessageChannel). A message is a whole frame; its events wait for the
/// handler, which the sync engine sets right after the connection is made.
final class InternetChannel: NSObject, IosMessageChannel {
    private let attempt: WebRtcAttempt
    private let mailbox: Mailbox

    init(attempt: WebRtcAttempt, mailbox: Mailbox) {
        self.attempt = attempt
        self.mailbox = mailbox
    }

    func send(message: KotlinByteArray) -> Bool {
        attempt.send(message.toData())
    }

    func bufferedAmount() -> Int64 {
        attempt.bufferedAmount()
    }

    func relayedBytes() -> Int64 {
        attempt.relayedBytes()
    }

    func throughRelay() -> Bool {
        attempt.throughRelay()
    }

    func close() {
        attempt.close()
        mailbox.close()
    }

    func setHandler(handler: IosChannelHandler) {
        attempt.events.attach { event in
            switch event {
            case let .message(data):
                handler.onMessage(message: KotlinByteArray.from(data))
            case .bufferedAmountChanged:
                handler.onBufferedAmountChange()
            case let .closed(reason):
                handler.onClosed(error: reason)
            }
        }
    }
}

extension KotlinByteArray {
    /// The bytes of [data], as a Kotlin byte array.
    static func from(_ data: Data) -> KotlinByteArray {
        let array = KotlinByteArray(size: Int32(data.count))
        for (index, byte) in data.enumerated() {
            array.set(index: Int32(index), value: Int8(bitPattern: byte))
        }
        return array
    }

    /// These bytes as Swift data.
    func toData() -> Data {
        Data((0..<Int(size)).map { UInt8(bitPattern: get(index: Int32($0))) })
    }
}
