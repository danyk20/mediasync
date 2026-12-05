/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import io.github.danyk20.mediasync.core.util.Lock
import kotlin.time.Clock

/**
 * The photos the user chose to send now: a queue of PhotoKit local ids, kept on the phone in [store] across restarts.
 * The iOS counterpart of Android's `SharedItems`. Queued photos go before everything else, bypass the source filters,
 * and leave the queue once they are sent or withdrawn, once they are gone from the library, or after a week.
 *
 * Stored under one key, one line per photo as `localId|epochMillis`, oldest first. A PhotoKit local id holds no `|`.
 */
class SharedAssets(
    private val store: KeyValueStore,
    private val nowMillis: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    /** Guards every read and write of the stored queue. */
    private val lock = Lock()

    /** Queues [ids] to send now. An id already queued is moved to the back of the queue with a fresh time. */
    fun add(ids: Collection<String>) {
        val wanted = ids.toSet()
        if (wanted.isEmpty()) return
        lock.withLock {
            val at = nowMillis()
            write(entries().filter { it.id !in wanted } + wanted.map { Entry(it, at) })
        }
    }

    /** What is queued, oldest first. Whatever has waited longer than a week is dropped from the queue first. */
    fun all(): List<String> = lock.withLock {
        val now = nowMillis()
        val stored = entries()
        val fresh = stored.filter { now - it.at <= MAX_AGE_MILLIS }
        if (fresh.size != stored.size) write(fresh)
        fresh.sortedBy { it.at }.map { it.id }
    }

    /** Takes [ids] off the queue: sent, withdrawn, or no longer in the library. Ids not queued are ignored. */
    fun remove(ids: Collection<String>) {
        val gone = ids.toSet()
        if (gone.isEmpty()) return
        lock.withLock {
            write(entries().filter { it.id !in gone })
        }
    }

    private fun entries(): List<Entry> = store.getString(KEY).orEmpty().lineSequence().mapNotNull(::parse).toList()

    /** One stored line, or null when it is malformed: a line that cannot be read is skipped, not fatal. */
    private fun parse(line: String): Entry? {
        val split = line.lastIndexOf(SEPARATOR)
        if (split <= 0) return null
        val at = line.substring(split + 1).toLongOrNull() ?: return null
        return Entry(line.substring(0, split), at)
    }

    private fun write(entries: List<Entry>) {
        if (entries.isEmpty()) {
            store.remove(KEY)
        } else {
            store.putString(KEY, entries.joinToString(LINE_END) { "${it.id}$SEPARATOR${it.at}" })
        }
    }

    private data class Entry(val id: String, val at: Long)

    private companion object {
        const val KEY = "sharedAssets"
        const val SEPARATOR = "|"
        const val LINE_END = "\n"
        const val DAY_MILLIS = 86_400_000L
        const val MAX_AGE_MILLIS = 7 * DAY_MILLIS
    }
}
