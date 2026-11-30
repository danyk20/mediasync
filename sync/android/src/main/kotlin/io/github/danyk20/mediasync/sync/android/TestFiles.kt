/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.sync.android

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.github.danyk20.mediasync.core.model.DeviceId
import io.github.danyk20.mediasync.sync.engine.IncomingTestFile
import io.github.danyk20.mediasync.sync.engine.TestFile
import io.github.danyk20.mediasync.sync.engine.TestFileHeld
import io.github.danyk20.mediasync.sync.engine.TestFileOutcome
import io.github.danyk20.mediasync.sync.engine.TestFileQueue
import io.github.danyk20.mediasync.sync.engine.TestFileStore
import java.io.File
import kotlinx.coroutines.flow.StateFlow

/**
 * Test files on Android (docs/PLAN.md §7, *Test file*): the shared logic in [PersistentTestFiles], kept in
 * SharedPreferences ("test_file") and, for received files, in the app's no-backup storage.
 *
 * - On a sending phone: the test file waiting to be sent first in the next sync, its size and seed only.
 * - On a receiving phone: where test files are written while they're checked, never the gallery.
 */
@SingleIn(AppScope::class)
@Inject
class TestFiles(context: Context) :
    TestFileQueue,
    TestFileStore {
    private val files = PersistentTestFiles(
        SharedPreferencesValues(context.getSharedPreferences("test_file", Context.MODE_PRIVATE)),
        File(context.noBackupFilesDir, PersistentTestFiles.FOLDER),
    )

    val state: StateFlow<TestFileState> get() = files.state

    /** Adds a test file of [bytes] to send first in the next sync, in place of one waiting already. */
    fun add(bytes: Long) = files.add(bytes)

    /** The user removed the test file before it was sent. */
    fun remove() = files.remove()

    override fun waiting(): TestFile? = files.waiting()

    override fun checked(file: TestFile, outcome: TestFileOutcome) = files.checked(file, outcome)

    override fun held(file: TestFile, reason: TestFileHeld) = files.held(file, reason)

    override fun open(): IncomingTestFile = files.open()

    override fun checked(producer: DeviceId, outcome: TestFileOutcome) = files.checked(producer, outcome)

    override fun cleanLeftovers() = files.cleanLeftovers()
}

/** The test file's values in SharedPreferences. */
private class SharedPreferencesValues(private val preferences: SharedPreferences) : TestFileValues {
    override fun getLong(key: String, default: Long): Long = preferences.getLong(key, default)

    override fun getString(key: String): String? = preferences.getString(key, null)

    override fun edit(change: TestFileValuesEditor.() -> Unit) {
        preferences.edit { EditorValues(this).change() }
    }

    private class EditorValues(private val editor: SharedPreferences.Editor) : TestFileValuesEditor {
        override fun putLong(key: String, value: Long) {
            editor.putLong(key, value)
        }

        override fun putString(key: String, value: String) {
            editor.putString(key, value)
        }

        override fun remove(key: String) {
            editor.remove(key)
        }
    }
}
