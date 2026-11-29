/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import io.github.danyk20.mediasync.core.util.Lock
import io.github.danyk20.mediasync.sync.android.SyncProblem
import io.github.danyk20.mediasync.sync.android.SyncRecord
import io.github.danyk20.mediasync.sync.android.SyncRecorder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A small key-value store that survives restarts: NSUserDefaults on the iPhone (iosMain). */
interface KeyValueStore {
    fun getLong(key: String): Long?

    fun putLong(key: String, value: Long)

    fun getString(key: String): String?

    fun putString(key: String, value: String)

    fun remove(key: String)
}

/**
 * Keeps the sending phone's [SyncRecord] across restarts: background syncs usually run while the app isn't open.
 * The iOS counterpart of the Android `SyncHistory`, over a [KeyValueStore].
 */
class IosSyncHistory(private val store: KeyValueStore) : SyncRecorder {
    private val lock = Lock()
    private val current = MutableStateFlow(read())

    val record: StateFlow<SyncRecord> = current.asStateFlow()

    override fun recordSync(atMillis: Long, waitingForSpace: Int) = write {
        putLong(LAST_SYNC, atMillis)
        putLong(WAITING_FOR_SPACE, waitingForSpace.toLong())
        remove(PROBLEM)
    }

    fun recordProblem(problem: SyncProblem) = write { putString(PROBLEM, problem.name) }

    private fun write(change: KeyValueStore.() -> Unit) = lock.withLock {
        store.change()
        current.value = read()
    }

    private fun read() = SyncRecord(
        lastSyncMillis = store.getLong(LAST_SYNC),
        waitingForSpace = store.getLong(WAITING_FOR_SPACE)?.toInt() ?: 0,
        // A problem a newer app version wrote and this one doesn't know reads as none.
        problem = store.getString(PROBLEM)?.let { name -> SyncProblem.entries.firstOrNull { it.name == name } },
    )

    private companion object {
        const val LAST_SYNC = "last_sync"
        const val WAITING_FOR_SPACE = "waiting_for_space"
        const val PROBLEM = "problem"
    }
}
