// Copyright 2026 The MediaSync Authors
// SPDX-License-Identifier: Apache-2.0

import Foundation
import XCTest

/// A WebSocket that records what is sent through it, for the mailbox tests.
final class FakeSocket: MailboxSocket {
    private let lock = NSLock()
    private var sentBinary: [Data] = []
    private var sentTexts: [String] = []
    private var isClosed = false

    var binary: [Data] {
        lock.lock()
        defer { lock.unlock() }
        return sentBinary
    }

    var texts: [String] {
        lock.lock()
        defer { lock.unlock() }
        return sentTexts
    }

    var closed: Bool {
        lock.lock()
        defer { lock.unlock() }
        return isClosed
    }

    func sendBinary(_ message: Data) -> Bool {
        lock.lock()
        defer { lock.unlock() }
        guard !isClosed else { return false }
        sentBinary.append(message)
        return true
    }

    func sendText(_ text: String) {
        lock.lock()
        sentTexts.append(text)
        lock.unlock()
    }

    func close() {
        lock.lock()
        isClosed = true
        lock.unlock()
    }
}

/// Opens [socket] and keeps the events it is given, so a test can play the Worker.
final class FakeOpener: MailboxSocketOpener {
    let socket = FakeSocket()
    private(set) var url: URL?
    private(set) var headers: [String: String] = [:]
    private(set) var events: MailboxSocketEvents?

    func open(url: URL, headers: [String: String], events: MailboxSocketEvents) -> MailboxSocket {
        self.url = url
        self.headers = headers
        self.events = events
        return socket
    }
}

private struct SocketFailure: Error {}

/// A notice of the Worker, as the text it is sent in.
private func notice(_ text: String) -> String {
    text
}

final class MailboxTests: XCTestCase {
    private let address = URL(string: "wss://rendezvous.example.com/v1/pairs/abc/signal")!

    private func mailbox(
        opener: FakeOpener,
        pingInterval: TimeInterval = 60,
        onServerTime: @escaping (Int64) -> Void = { _ in },
        log: @escaping (String) -> Void = { _ in }
    ) -> Mailbox {
        Mailbox(
            url: address,
            headers: ["X-MediaSync-Signature": "sig"],
            opener: opener,
            pingInterval: pingInterval,
            onServerTime: onServerTime,
            log: log
        )
    }

    func testTheSocketOpensWithTheSignedHeadersAtTheMailboxAddress() {
        let opener = FakeOpener()
        mailbox(opener: opener).open()

        XCTAssertEqual(opener.url, address)
        XCTAssertEqual(opener.headers["X-MediaSync-Signature"], "sig")
    }

    func testAReadyNoticeWithThePeerOnlineIsReported() {
        let opener = FakeOpener()
        let box = mailbox(opener: opener)
        box.open()

        opener.events?.socketDidReceive(text: notice(#"{"type":"ready","peerOnline":true,"queued":2}"#))

        XCTAssertEqual(box.awaitReady(timeout: 1), true)
    }

    func testAReadyNoticeWithThePeerOfflineIsReported() {
        let opener = FakeOpener()
        let box = mailbox(opener: opener)
        box.open()

        opener.events?.socketDidReceive(text: notice(#"{"type":"ready","peerOnline":false,"queued":0}"#))

        XCTAssertEqual(box.awaitReady(timeout: 1), false)
    }

    func testNoReadyNoticeInTimeIsNil() {
        let box = mailbox(opener: FakeOpener())
        box.open()

        XCTAssertNil(box.awaitReady(timeout: 0.05))
    }

    func testThePeerComingOnlineIsWaitedFor() {
        let opener = FakeOpener()
        let box = mailbox(opener: opener)
        box.open()
        opener.events?.socketDidReceive(text: notice(#"{"type":"ready","peerOnline":false,"queued":0}"#))
        XCTAssertEqual(box.awaitReady(timeout: 1), false)

        DispatchQueue.global().asyncAfter(deadline: .now() + 0.05) {
            opener.events?.socketDidReceive(text: notice(#"{"type":"peer","online":true}"#))
        }

        XCTAssertTrue(box.awaitPeer(timeout: 2))
    }

    func testAPeerThatNeverComesOnlineTimesOut() {
        let opener = FakeOpener()
        let box = mailbox(opener: opener)
        box.open()
        opener.events?.socketDidReceive(text: notice(#"{"type":"ready","peerOnline":false,"queued":0}"#))

        XCTAssertFalse(box.awaitPeer(timeout: 0.05))
    }

    func testSignalsArriveInOrderOnceTheHandlerIsSet() {
        let opener = FakeOpener()
        let box = mailbox(opener: opener)
        box.open()
        opener.events?.socketDidReceive(binary: Data([1]))
        opener.events?.socketDidReceive(binary: Data([2]))
        var received: [Data] = []

        box.setHandler { received.append($0) }
        opener.events?.socketDidReceive(binary: Data([3]))

        XCTAssertEqual(received, [Data([1]), Data([2]), Data([3])])
    }

    func testSendQueuesTheSealedBytesThroughTheSocket() {
        let opener = FakeOpener()
        let box = mailbox(opener: opener)
        box.open()

        XCTAssertTrue(box.send(Data([9, 8])))

        XCTAssertEqual(opener.socket.binary, [Data([9, 8])])
    }

    func testSendFailsOnceTheMailboxIsClosed() {
        let opener = FakeOpener()
        let box = mailbox(opener: opener)
        box.open()

        box.close()

        XCTAssertFalse(box.send(Data([1])))
        XCTAssertTrue(opener.socket.closed)
        XCTAssertNil(box.closeFailure)
    }

    func testAClosedSocketEndsWaitsWithoutReady() {
        let opener = FakeOpener()
        let box = mailbox(opener: opener)
        box.open()

        opener.events?.socketDidClose(code: 4003)

        XCTAssertNil(box.awaitReady(timeout: 0.05))
        XCTAssertFalse(box.awaitPeer(timeout: 0.05))
        XCTAssertFalse(box.send(Data([1])))
        XCTAssertNil(box.closeFailure)
    }

    func testAFailedSocketRecordsItsErrorAndTellsTheWorkersTime() {
        let opener = FakeOpener()
        var serverTime: Int64?
        let box = mailbox(opener: opener, onServerTime: { serverTime = $0 })
        box.open()

        opener.events?.socketDidFail(SocketFailure(), serverTimeSeconds: 2000)

        XCTAssertNil(box.awaitReady(timeout: 0.05))
        XCTAssertNotNil(box.closeFailure)
        XCTAssertEqual(serverTime, 2000)
    }

    func testPingsKeepTheSocketOpen() {
        let opener = FakeOpener()
        let box = mailbox(opener: opener, pingInterval: 0.02)
        box.open()

        Thread.sleep(forTimeInterval: 0.2)
        box.close()

        XCTAssertGreaterThanOrEqual(opener.socket.texts.filter { $0 == "ping" }.count, 2)
    }

    func testPongsAndUnknownNoticesDoNotChangeTheState() {
        let opener = FakeOpener()
        var logged: [String] = []
        let box = mailbox(opener: opener, log: { logged.append($0) })
        box.open()

        opener.events?.socketDidReceive(text: "pong")
        opener.events?.socketDidReceive(text: #"{"type":"something-new"}"#)
        opener.events?.socketDidReceive(text: #"{"type":"error","code":"mailbox_full"}"#)

        XCTAssertNil(box.awaitReady(timeout: 0.05))
        XCTAssertTrue(logged.contains { $0.contains("mailbox_full") })
    }
}

final class SignalTests: XCTestCase {
    func testEachSignalGoesThroughJSONAndBack() throws {
        let signals: [Signal] = [
            .offer(session: "s1", sdp: "v=0 offer"),
            .answer(session: "s1", sdp: "v=0 answer"),
            .candidate(session: "s1", sdpMid: "0", sdpMLineIndex: 0, candidate: "candidate:1 udp"),
            .candidate(session: "s1", sdpMid: nil, sdpMLineIndex: 1, candidate: "candidate:2 tcp"),
            .bye(session: "s1"),
        ]
        for signal in signals {
            XCTAssertEqual(try Signal.decode(try signal.encoded()), signal)
        }
    }

    func testTheKotlinFormIsRead() throws {
        let offer = Data(#"{"type":"offer","session":"abc","sdp":"v=0"}"#.utf8)
        XCTAssertEqual(try Signal.decode(offer), .offer(session: "abc", sdp: "v=0"))

        let candidate = Data(#"{"type":"candidate","session":"abc","sdpMid":null,"sdpMLineIndex":0,"candidate":"c"}"#.utf8)
        XCTAssertEqual(try Signal.decode(candidate), .candidate(session: "abc", sdpMid: nil, sdpMLineIndex: 0, candidate: "c"))
    }

    func testUnknownFieldsAreIgnored() throws {
        let bye = Data(#"{"type":"bye","session":"abc","extra":1}"#.utf8)
        XCTAssertEqual(try Signal.decode(bye), .bye(session: "abc"))
    }

    func testAnUnknownTypeAndBrokenJSONAreRefused() {
        XCTAssertThrowsError(try Signal.decode(Data(#"{"type":"hello","session":"a"}"#.utf8))) { error in
            XCTAssertEqual(error as? Signal.Failure, .unknownType("hello"))
        }
        XCTAssertThrowsError(try Signal.decode(Data("not json".utf8))) { error in
            XCTAssertEqual(error as? Signal.Failure, .malformed)
        }
    }
}

final class ChannelEventQueueTests: XCTestCase {
    func testEventsBeforeTheHandlerAreKeptAndHandedOverInOrder() {
        let queue = ChannelEventQueue<ChannelEvent>()
        queue.deliver(.message(Data([1])))
        queue.deliver(.bufferedAmountChanged)
        var seen: [ChannelEvent] = []

        queue.attach { seen.append($0) }
        queue.deliver(.closed(reason: nil))

        XCTAssertEqual(seen, [.message(Data([1])), .bufferedAmountChanged, .closed(reason: nil)])
    }
}

final class RelayStatsTests: XCTestCase {
    private let stats: [LinkStat] = [
        LinkStat(id: "T1", type: "transport", values: ["selectedCandidatePairId": "P1"]),
        LinkStat(id: "P1", type: "candidate-pair", values: [
            "localCandidateId": "L1",
            "remoteCandidateId": "R1",
            "bytesSent": NSNumber(value: 100),
            "bytesReceived": NSNumber(value: 50),
        ]),
        LinkStat(id: "L1", type: "local-candidate", values: ["candidateType": "host"]),
        LinkStat(id: "R1", type: "remote-candidate", values: ["candidateType": "srflx"]),
    ]

    func testADirectPairHasNoRelayedBytes() {
        XCTAssertNil(RelayStats.relayedPair(stats))
        XCTAssertEqual(RelayStats.relayedBytes(stats), 0)
    }

    func testARelayedPairCountsItsBytes() {
        let relayed = stats.map { stat -> LinkStat in
            guard stat.id == "R1" else { return stat }
            return LinkStat(id: "R1", type: "remote-candidate", values: ["candidateType": "relay"])
        }

        XCTAssertNotNil(RelayStats.relayedPair(relayed))
        XCTAssertEqual(RelayStats.relayedBytes(relayed), 150)
    }

    func testWithoutASelectedPairTheNominatedOneIsUsed() {
        let nominated = [
            LinkStat(id: "P2", type: "candidate-pair", values: [
                "localCandidateId": "L2",
                "remoteCandidateId": "R2",
                "nominated": NSNumber(value: true),
                "state": "succeeded",
                "bytesSent": NSNumber(value: 7),
            ]),
            LinkStat(id: "L2", type: "local-candidate", values: ["candidateType": "relay"]),
        ]

        XCTAssertEqual(RelayStats.relayedBytes(nominated), 7)
    }
}
