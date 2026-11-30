/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.core.model.DeviceId
import io.github.danyk20.mediasync.sync.android.PersistentTestFiles
import io.github.danyk20.mediasync.sync.engine.TestFileOutcome
import io.github.danyk20.mediasync.sync.engine.TestFilePath
import io.github.danyk20.mediasync.sync.engine.TestFileStatus
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import java.nio.file.Files
import java.nio.file.Path
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class PropertiesTestFileValuesTest {

    @TempDir
    lateinit var directory: Path

    private fun testFiles(): PersistentTestFiles = PersistentTestFiles(
        PropertiesTestFileValues(directory.resolve("test-file.properties")),
        directory.resolve("test-files").toFile(),
    )

    @Test
    fun aQueuedTestFileIsTheSameAfterTheAppRestarts() {
        val before = testFiles()
        before.state.value.waiting.shouldBeNull()

        before.add(MB)
        val queued = before.state.value.waiting.shouldNotBeNull()
        queued.size shouldBe MB

        val after = testFiles()
        after.state.value.waiting shouldBe queued
        after.waiting() shouldBe queued
    }

    @Test
    fun theLastCheckedTestFileIsKeptAcrossRestarts() {
        val before = testFiles()
        before.add(MB)
        val sent = before.waiting().shouldNotBeNull()
        val outcome = TestFileOutcome(TestFileStatus.MATCHED, MB, MB, 1_000_000, TestFilePath.WIFI)

        before.checked(sent, outcome)

        testFiles().state.value.last shouldBe outcome
        testFiles().state.value.waiting.shouldBeNull()
    }

    @Test
    fun aRemovedTestFileDoesNotComeBack() {
        val before = testFiles()
        before.add(MB)
        before.remove()

        testFiles().state.value.waiting.shouldBeNull()
    }

    @Test
    fun aPropertiesFileThatCannotBeReadCountsAsNothingStored() {
        Files.writeString(directory.resolve("test-file.properties"), "waiting_size=not a number\n\\u00")

        testFiles().state.value.waiting.shouldBeNull()
    }

    @Test
    fun aReceivedTestFileIsWrittenPrivatelyAndDeleted() {
        val store = testFiles()

        val incoming = store.open()
        incoming.write(ByteArray(10) { 1 }, 0, 10)
        Files.list(directory.resolve("test-files")).use { it.count() } shouldBe 1L
        incoming.delete()
        Files.list(directory.resolve("test-files")).use { it.count() } shouldBe 0L

        store.checked(DeviceId.of(ByteArray(32)), TestFileOutcome(TestFileStatus.MATCHED, 10, 10, 1, TestFilePath.WIFI))
        store.state.value.last?.status shouldBe TestFileStatus.MATCHED
    }

    private companion object {
        const val MB = 1024L * 1024
    }
}
