// Copyright 2026 The MediaSync Authors
// SPDX-License-Identifier: Apache-2.0

import Foundation

/// What happens on an open data channel: a whole message came, the queue changed, or the channel closed ([reason] is
/// why, when it failed).
enum ChannelEvent: Equatable {
    case message(Data)
    case bufferedAmountChanged
    case closed(reason: String?)
}

/// Holds the events of a channel until their handler is set. The sync engine sets the handler right after the connection
/// returns, and the other phone may have sent something before that: those events are kept, in order, and handed over
/// when [attach] is called. After that each event goes straight to the handler.
final class ChannelEventQueue<Event> {
    private let lock = NSLock()
    private var pending: [Event] = []
    private var sink: ((Event) -> Void)?

    func deliver(_ event: Event) {
        lock.lock()
        guard let sink else {
            pending.append(event)
            lock.unlock()
            return
        }
        lock.unlock()
        sink(event)
    }

    /// Sets where the events go, and hands over the ones that were kept.
    func attach(_ newSink: @escaping (Event) -> Void) {
        lock.lock()
        sink = newSink
        let kept = pending
        pending = []
        lock.unlock()
        kept.forEach(newSink)
    }
}
