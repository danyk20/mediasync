// Copyright 2026 The MediaSync Authors
// SPDX-License-Identifier: Apache-2.0

import Foundation
import WebRTC

/// One attempt by this phone, the sending one, to open a WebRTC data channel to the receiving phone: the same as
/// transport/webrtc WebRtcLink.kt's offerer. It creates the channel `mediasync` (ordered, reliable), offers, applies the
/// answer and the candidates that come through the mailbox, and reports when the channel opens or the attempt fails.
///
/// The signals it produces go out through [sendSignal] (sealed by the caller); the caller feeds the other phone's signals
/// to [apply]. Only signals of this attempt's [session] matter. Thread-safe: WebRTC calls back on its own threads.
final class WebRtcAttempt: NSObject, RTCPeerConnectionDelegate, RTCDataChannelDelegate {
    static let channelLabel = "mediasync"

    /// One factory for the process: it starts WebRTC's threads, which are costly to start again.
    private static let factory = RTCPeerConnectionFactory()

    let session: String
    /// The channel's events, held until the owner sets their handler.
    let events = ChannelEventQueue<ChannelEvent>()

    private let sendSignal: (Signal) -> Void
    private let condition = NSCondition()
    private var peerConnection: RTCPeerConnection?
    private var dataChannel: RTCDataChannel?
    private var opened = false
    private var failure: String?
    private var closed = false
    private var lastRelayedBytes: Int64 = 0

    init(session: String, sendSignal: @escaping (Signal) -> Void) {
        self.session = session
        self.sendSignal = sendSignal
    }

    /// Creates the connection with the pair's [servers], the data channel, and the offer, which goes out as a signal.
    func start(servers: [IceServerList.Server]) {
        let configuration = RTCConfiguration()
        configuration.iceServers = servers.map {
            RTCIceServer(urlStrings: $0.urls, username: $0.username, credential: $0.credential)
        }
        configuration.sdpSemantics = .unifiedPlan
        configuration.continualGatheringPolicy = .gatherOnce
        let noConstraints = RTCMediaConstraints(mandatoryConstraints: nil, optionalConstraints: nil)
        guard let connection = WebRtcAttempt.factory.peerConnection(
            with: configuration,
            constraints: noConstraints,
            delegate: self
        ) else {
            fail("WebRTC couldn't create a connection")
            return
        }
        let channelConfiguration = RTCDataChannelConfiguration()
        channelConfiguration.isOrdered = true
        guard let channel = connection.dataChannel(forLabel: Self.channelLabel, configuration: channelConfiguration) else {
            fail("WebRTC couldn't create the data channel")
            return
        }
        channel.delegate = self

        condition.lock()
        peerConnection = connection
        dataChannel = channel
        condition.unlock()

        connection.offer(for: noConstraints) { [weak self] description, error in
            guard let self else { return }
            guard let description, error == nil else {
                self.fail("WebRTC couldn't describe the session: \(error?.localizedDescription ?? "no description")")
                return
            }
            connection.setLocalDescription(description) { error in
                if let error {
                    self.fail("WebRTC couldn't apply a session description: \(error.localizedDescription)")
                    return
                }
                self.sendSignal(.offer(session: self.session, sdp: description.sdp))
            }
        }
    }

    /// Applies a signal of the other phone. Signals of another session are ignored.
    func apply(_ signal: Signal) {
        guard signal.session == session else { return }
        condition.lock()
        let connection = peerConnection
        condition.unlock()
        guard let connection else { return }
        switch signal {
        case let .answer(_, sdp):
            connection.setRemoteDescription(RTCSessionDescription(type: .answer, sdp: sdp)) { [weak self] error in
                if let error {
                    self?.fail("WebRTC couldn't apply a session description: \(error.localizedDescription)")
                }
            }
        case let .candidate(_, mid, index, candidate):
            connection.add(RTCIceCandidate(sdp: candidate, sdpMLineIndex: index, sdpMid: mid)) { _ in }
        case .bye:
            fail("The other phone gave up")
        case .offer:
            break // Only the sending phone offers.
        }
    }

    /// Waits until the data channel is open: `true` when it is, `false` when the attempt failed or the time ran out.
    func awaitOpen(timeout: TimeInterval) -> Bool {
        condition.lock()
        defer { condition.unlock() }
        let deadline = Date(timeIntervalSinceNow: timeout)
        while !opened && failure == nil {
            if !condition.wait(until: deadline) { break }
        }
        return opened && failure == nil
    }

    /// Sends a message on the open channel; `false` when it is not open.
    func send(_ message: Data) -> Bool {
        condition.lock()
        let channel = dataChannel
        condition.unlock()
        guard let channel else { return false }
        return channel.sendData(RTCDataBuffer(data: message, isBinary: true))
    }

    func bufferedAmount() -> Int64 {
        condition.lock()
        let channel = dataChannel
        condition.unlock()
        return Int64(channel?.bufferedAmount ?? 0)
    }

    /// The bytes that went through the relay, from the connection's statistics; the last known value when they don't come
    /// in time.
    func relayedBytes() -> Int64 {
        if let stats = statistics() {
            let relayed = RelayStats.relayedBytes(stats)
            condition.lock()
            lastRelayedBytes = relayed
            condition.unlock()
        }
        condition.lock()
        defer { condition.unlock() }
        return lastRelayedBytes
    }

    /// Whether the selected pair goes through the relay; `false` when direct or none is selected yet.
    func throughRelay() -> Bool {
        guard let stats = statistics() else { return false }
        return RelayStats.relayedPair(stats) != nil
    }

    /// Ends the attempt: tells the other phone it gave up, then closes the connection.
    func giveUp() {
        sendSignal(.bye(session: session))
        close()
    }

    /// Closes the channel and the connection, once.
    func close() {
        condition.lock()
        if closed {
            condition.unlock()
            return
        }
        closed = true
        let channel = dataChannel
        let connection = peerConnection
        condition.unlock()
        channel?.delegate = nil
        channel?.close()
        connection?.close()
    }

    // MARK: private

    /// The connection's statistics, or `nil` once closed or when they don't come in 5 s.
    private func statistics() -> [LinkStat]? {
        condition.lock()
        let connection = peerConnection
        let isClosed = closed
        condition.unlock()
        guard let connection, !isClosed else { return nil }
        let done = DispatchSemaphore(value: 0)
        var result: [LinkStat]?
        connection.statistics { report in
            result = report.statistics.values.map { LinkStat(id: $0.id, type: $0.type, values: $0.values) }
            done.signal()
        }
        guard done.wait(timeout: .now() + 5) == .success else { return nil }
        return result
    }

    private func fail(_ reason: String) {
        condition.lock()
        if failure != nil || opened {
            condition.unlock()
            return
        }
        failure = reason
        condition.broadcast()
        condition.unlock()
        events.deliver(.closed(reason: reason))
    }

    // MARK: RTCDataChannelDelegate

    func dataChannelDidChangeState(_ dataChannel: RTCDataChannel) {
        switch dataChannel.readyState {
        case .open:
            condition.lock()
            opened = true
            condition.broadcast()
            condition.unlock()
        case .closed:
            events.deliver(.closed(reason: nil))
        default:
            break
        }
    }

    func dataChannel(_ dataChannel: RTCDataChannel, didReceiveMessageWith buffer: RTCDataBuffer) {
        events.deliver(.message(buffer.data))
    }

    func dataChannel(_ dataChannel: RTCDataChannel, didChangeBufferedAmount amount: UInt64) {
        events.deliver(.bufferedAmountChanged)
    }

    // MARK: RTCPeerConnectionDelegate

    func peerConnection(_ peerConnection: RTCPeerConnection, didGenerate candidate: RTCIceCandidate) {
        sendSignal(.candidate(session: session, sdpMid: candidate.sdpMid, sdpMLineIndex: candidate.sdpMLineIndex, candidate: candidate.sdp))
    }

    func peerConnection(_ peerConnection: RTCPeerConnection, didChange newState: RTCIceConnectionState) {
        switch newState {
        case .failed:
            fail("WebRTC found no way between the phones")
        case .closed:
            events.deliver(.closed(reason: nil))
        default:
            break
        }
    }

    func peerConnection(_ peerConnection: RTCPeerConnection, didChange stateChanged: RTCSignalingState) {}

    func peerConnection(_ peerConnection: RTCPeerConnection, didAdd stream: RTCMediaStream) {}

    func peerConnection(_ peerConnection: RTCPeerConnection, didRemove stream: RTCMediaStream) {}

    func peerConnectionShouldNegotiate(_ peerConnection: RTCPeerConnection) {}

    func peerConnection(_ peerConnection: RTCPeerConnection, didChange newState: RTCIceGatheringState) {}

    func peerConnection(_ peerConnection: RTCPeerConnection, didRemove candidates: [RTCIceCandidate]) {}

    func peerConnection(_ peerConnection: RTCPeerConnection, didOpen dataChannel: RTCDataChannel) {}
}
