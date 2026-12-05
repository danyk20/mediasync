/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.transport.rendezvous

import okio.ByteString
import okio.ByteString.Companion.toByteString

/**
 * Remembers the nonces of the version 2 signaling messages a cipher accepted, so a message can't be replayed.
 *
 * Each nonce is kept with the message's timestamp. A message whose timestamp is more than [windowMillis] from now is
 * refused anyway, so an entry older than that is dropped; at most [capacity] entries are kept, the oldest going first.
 * Calls come from the mailbox's socket threads, so every method is synchronized on the instance.
 */
internal class ReplayGuard(private val windowMillis: Long, private val capacity: Int) {
    private val seen = LinkedHashMap<ByteString, Long>()

    /** Records [nonce] of a message sent at [sentAtMillis], as of [nowMillis]. False if it was already recorded. */
    @Synchronized
    fun accept(nonce: ByteArray, sentAtMillis: Long, nowMillis: Long): Boolean {
        val oldest = nowMillis - windowMillis
        val entries = seen.entries.iterator()
        while (entries.hasNext()) {
            if (entries.next().value < oldest) entries.remove()
        }
        val key = nonce.toByteString()
        if (key in seen) return false
        while (seen.size >= capacity) {
            val first = seen.keys.iterator()
            first.next()
            first.remove()
        }
        seen[key] = sentAtMillis
        return true
    }

    /** How many nonces are remembered now. */
    @Synchronized
    fun size(): Int = seen.size
}
