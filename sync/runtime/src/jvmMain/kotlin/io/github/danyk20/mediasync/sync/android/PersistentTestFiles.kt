/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.sync.android

import io.github.danyk20.mediasync.core.diagnostics.Area
import io.github.danyk20.mediasync.core.diagnostics.Diagnostics
import io.github.danyk20.mediasync.core.model.DeviceId
import io.github.danyk20.mediasync.sync.engine.IncomingTestFile
import io.github.danyk20.mediasync.sync.engine.TestFile
import io.github.danyk20.mediasync.sync.engine.TestFileHeld
import io.github.danyk20.mediasync.sync.engine.TestFileOutcome
import io.github.danyk20.mediasync.sync.engine.TestFilePath
import io.github.danyk20.mediasync.sync.engine.TestFileQueue
import io.github.danyk20.mediasync.sync.engine.TestFileStatus
import io.github.danyk20.mediasync.sync.engine.TestFileStore
import java.io.File
import java.io.FileOutputStream
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The persisted fields of the test file: a few small values, kept across restarts. Android keeps them in
 * SharedPreferences, the computer in a properties file.
 */
interface TestFileValues {
    /** The number stored under [key], or [default]. */
    fun getLong(key: String, default: Long): Long

    /** The text stored under [key], or `null`. */
    fun getString(key: String): String?

    /** Applies [change] in one write. */
    fun edit(change: TestFileValuesEditor.() -> Unit)
}

/** The writes of one [TestFileValues.edit]. */
interface TestFileValuesEditor {
    fun putLong(key: String, value: Long)

    fun putString(key: String, value: String)

    fun remove(key: String)
}

/**
 * Test files (docs/PLAN.md §7, *Test file*), kept across restarts: a sync may run in the background, long after the
 * user added one. The platform-free part, shared by Android and the computer.
 *
 * - On a sending device: the test file waiting to be sent first in the next sync, its size and seed only. Its bytes
 *   are made while they're sent, so it takes no space here.
 * - On a receiving device: where test files are written while they're checked: a [folder] in the app's own storage
 *   that isn't backed up, never the photo library. Each is deleted once checked, or once its sync drops; what a crash
 *   left there goes the first time it's used.
 */
class PersistentTestFiles(private val values: TestFileValues, private val folder: File) :
    TestFileQueue,
    TestFileStore {
    private val cleaned = AtomicBoolean(false)
    private val _state = MutableStateFlow(read())

    val state: StateFlow<TestFileState> = _state.asStateFlow()

    /** Adds a test file of [bytes] to send first in the next sync, in place of one waiting already. */
    fun add(bytes: Long) {
        val file = TestFile(bytes, SecureRandom().nextLong())
        write {
            putLong(WAITING_SIZE, file.size)
            putLong(WAITING_SEED, file.seed)
            remove(PROBLEM)
        }
        Diagnostics.log(Area.SEND, "Test file of ${bytes(bytes)} added; it goes first in the next sync")
    }

    /** The user removed the test file before it was sent. */
    fun remove() {
        if (_state.value.waiting == null) return
        write { clearWaiting() }
        Diagnostics.log(Area.SEND, "Test file removed before it was sent")
    }

    override fun waiting(): TestFile? = _state.value.waiting

    override fun checked(file: TestFile, outcome: TestFileOutcome) {
        write {
            if (_state.value.waiting == file) clearWaiting() // Unless the user added another one meanwhile.
            putLast(outcome)
        }
        Diagnostics.log(Area.SEND, "Test file checked by the receiving phone and deleted there: ${outcome.describe()}")
    }

    override fun held(file: TestFile, reason: TestFileHeld) {
        Diagnostics.log(Area.SEND, "Test file not sent in this sync: ${reason.describe()}; it keeps waiting")
        if (reason == TestFileHeld.STOPPED || _state.value.waiting != file) return
        write { putString(PROBLEM, reason.name) }
    }

    override fun open(): IncomingTestFile {
        cleanLeftovers()
        folder.mkdirs()
        return Incoming(File.createTempFile("test-", ".bin", folder))
    }

    override fun checked(producer: DeviceId, outcome: TestFileOutcome) {
        write { putLast(outcome) }
        Diagnostics.log(Area.RECEIVE, "Test file from ${producer.short()} checked and deleted: ${outcome.describe()}")
    }

    /** Once a run. */
    override fun cleanLeftovers() {
        if (!cleaned.compareAndSet(false, true)) return
        val left = folder.listFiles().orEmpty()
        left.forEach { it.delete() }
        if (left.isNotEmpty()) Diagnostics.log(Area.RECEIVE, "Deleted ${left.size} test file(s) left from before")
    }

    @Synchronized
    private fun write(change: TestFileValuesEditor.() -> Unit) {
        values.edit(change)
        _state.value = read()
    }

    private fun TestFileValuesEditor.clearWaiting() {
        remove(WAITING_SIZE)
        remove(WAITING_SEED)
        remove(PROBLEM)
    }

    private fun TestFileValuesEditor.putLast(outcome: TestFileOutcome) {
        putString(LAST_STATUS, outcome.status.name)
        putLong(LAST_SIZE, outcome.size)
        putLong(LAST_BYTES, outcome.bytes)
        putLong(LAST_MICROS, outcome.micros)
        putString(LAST_PATH, outcome.path.name)
        putLong(LAST_AT, System.currentTimeMillis())
    }

    /** What a newer app version wrote and this one doesn't know reads as none. */
    private fun read(): TestFileState {
        val size = values.getLong(WAITING_SIZE, 0)
        val status = values.getString(LAST_STATUS)?.let { name ->
            TestFileStatus.entries.firstOrNull { it.name == name }
        }
        val path = values.getString(LAST_PATH)?.let { name ->
            TestFilePath.entries.firstOrNull { it.name == name }
        }
        val last = if (status != null && path != null) {
            TestFileOutcome(
                status,
                values.getLong(LAST_SIZE, 0),
                values.getLong(LAST_BYTES, 0),
                values.getLong(LAST_MICROS, 0),
                path,
            )
        } else {
            null
        }
        return TestFileState(
            waiting = if (size > 0) TestFile(size, values.getLong(WAITING_SEED, 0)) else null,
            problem = values.getString(PROBLEM)?.let { name ->
                TestFileHeld.entries.firstOrNull { it.name == name }
            },
            last = last,
            lastAtMillis = last?.let { values.getLong(LAST_AT, 0) },
        )
    }

    /** A test file arriving: written to [file], which only MediaSync can read. */
    private class Incoming(private val file: File) : IncomingTestFile {
        private val output = FileOutputStream(file)

        override fun write(bytes: ByteArray, offset: Int, byteCount: Int) = output.write(bytes, offset, byteCount)

        override fun delete() {
            close()
            if (file.exists() && !file.delete()) Diagnostics.log(Area.RECEIVE, "Couldn't delete a test file")
        }

        override fun close() = output.close()
    }

    companion object {
        /** The folder of received test files, inside the app's own storage. */
        const val FOLDER = "test-files"
        private const val WAITING_SIZE = "waiting_size"
        private const val WAITING_SEED = "waiting_seed"
        private const val PROBLEM = "problem"
        private const val LAST_STATUS = "last_status"
        private const val LAST_SIZE = "last_size"
        private const val LAST_BYTES = "last_bytes"
        private const val LAST_MICROS = "last_micros"
        private const val LAST_PATH = "last_path"
        private const val LAST_AT = "last_at"
    }
}

/** How a test file arrived, for the diagnostic log. */
fun TestFileOutcome.describe(): String {
    val how = when (status) {
        TestFileStatus.MATCHED -> "arrived exactly as sent"
        TestFileStatus.MISMATCHED -> "didn't arrive as sent"
        TestFileStatus.NOT_STORED -> "couldn't be written there"
    }
    val over = when (path) {
        TestFilePath.WIFI -> "Wi-Fi"
        TestFilePath.TURBO -> "Turbo"
        TestFilePath.INTERNET -> "the internet"
        TestFilePath.RELAY -> "the internet, through the relay"
    }
    return "$how, ${bytes(bytes)} of ${bytes(size)} in ${since(0, micros / MICROS_PER_MILLI)} " +
        "(${String.format(Locale.ROOT, "%.1f", megabytesPerSecond)} MB/s) over $over"
}

private fun TestFileHeld.describe(): String = when (this) {
    TestFileHeld.RECEIVER_OUTDATED -> "the receiving phone's MediaSync is too old for test files"
    TestFileHeld.NO_SPACE -> "it doesn't fit in the receiving phone's free space"
    TestFileHeld.NOT_WRITABLE -> "the receiving phone couldn't write it"
    TestFileHeld.STOPPED -> "the sync stopped"
}

private const val MICROS_PER_MILLI = 1000L
