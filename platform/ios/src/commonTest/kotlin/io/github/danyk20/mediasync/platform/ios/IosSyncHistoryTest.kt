/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import io.github.danyk20.mediasync.sync.android.SyncProblem
import io.github.danyk20.mediasync.sync.android.SyncRecord
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class IosSyncHistoryTest {
    private val store = MapKeyValueStore()

    @Test
    fun aNewHistoryHasNoSyncYet() {
        IosSyncHistory(store).record.value shouldBe SyncRecord()
    }

    @Test
    fun aSyncRecordsItsTimeAndWaitingCount() {
        val history = IosSyncHistory(store)

        history.recordSync(atMillis = 1_000L, waitingForSpace = 3)

        history.record.value shouldBe SyncRecord(lastSyncMillis = 1_000L, waitingForSpace = 3)
    }

    @Test
    fun aProblemIsClearedByTheNextSync() {
        val history = IosSyncHistory(store)
        history.recordProblem(SyncProblem.NO_WIFI)

        history.recordSync(atMillis = 2_000L, waitingForSpace = 0)

        history.record.value.problem shouldBe null
    }

    @Test
    fun aProblemIsRecorded() {
        val history = IosSyncHistory(store)

        history.recordProblem(SyncProblem.HOT)

        history.record.value.problem shouldBe SyncProblem.HOT
    }

    @Test
    fun theRecordSurvivesARestart() {
        IosSyncHistory(store).recordSync(atMillis = 5_000L, waitingForSpace = 7)

        IosSyncHistory(store).record.value shouldBe SyncRecord(lastSyncMillis = 5_000L, waitingForSpace = 7)
    }

    @Test
    fun aProblemANewerVersionWroteReadsAsNone() {
        store.putString("problem", "SOMETHING_NEW")

        IosSyncHistory(store).record.value.problem shouldBe null
    }

    private class MapKeyValueStore : KeyValueStore {
        private val values = mutableMapOf<String, Any>()

        override fun getLong(key: String): Long? = values[key] as? Long

        override fun putLong(key: String, value: Long) {
            values[key] = value
        }

        override fun getString(key: String): String? = values[key] as? String

        override fun putString(key: String, value: String) {
            values[key] = value
        }

        override fun remove(key: String) {
            values.remove(key)
        }
    }
}
