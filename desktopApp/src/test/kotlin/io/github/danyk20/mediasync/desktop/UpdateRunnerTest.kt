/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.core.model.Release
import io.github.danyk20.mediasync.core.model.ReleaseAsset
import io.github.danyk20.mediasync.feature.diagnostics.DownloadOpener
import io.github.danyk20.mediasync.feature.diagnostics.DownloadResponse
import io.github.danyk20.mediasync.feature.diagnostics.UpdateProgress
import io.github.danyk20.mediasync.feature.diagnostics.UpdateRunner
import io.github.danyk20.mediasync.feature.diagnostics.downloadVerified
import io.kotest.matchers.shouldBe
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class UpdateRunnerTest {
    @TempDir
    lateinit var folder: File

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val release = Release("0.5.0", "https://github.com/danyk20/mediasync/releases/tag/v0.5.0")
    private val bytes = ByteArray(200_000) { 3 }
    private val asset = ReleaseAsset(
        "MediaSync.ipa",
        "https://github.com/danyk20/mediasync/releases/download/v0.5.0/MediaSync.ipa",
        sha256 = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) },
        size = bytes.size.toLong(),
    )
    private val target: File get() = File(folder, "MediaSync.ipa")
    private val part: File get() = File(folder, "MediaSync.ipa.part")

    /** Delivers the first chunk, then blocks in a read until [gate] opens, the way a stalled network does. */
    private class StallingBody(private val content: ByteArray, private val gate: CountDownLatch) : InputStream() {
        private var position = 0
        private var stalled = false

        override fun read(): Int = error("the download reads in chunks")

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (!stalled) {
                stalled = true
                position = minOf(length, FIRST_CHUNK)
                content.copyInto(buffer, offset, 0, position)
                return position
            }
            gate.await()
            val count = minOf(length, content.size - position)
            if (count <= 0) return -1
            content.copyInto(buffer, offset, position, position + count)
            position += count
            return count
        }

        private companion object {
            const val FIRST_CHUNK = 1000
        }
    }

    private fun stalledOpener(gate: CountDownLatch) = DownloadOpener {
        DownloadResponse(200, StallingBody(bytes, gate))
    }

    private fun quickOpener() = DownloadOpener { DownloadResponse(200, ByteArrayInputStream(bytes)) }

    private fun waitUntil(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + WAIT_MILLIS
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(POLL_MILLIS)
        check(condition()) { "the condition didn't come true in time" }
    }

    @Test
    fun aCancelledDownloadStaysIdleAndLeavesNoFile(): Unit = runBlocking {
        val gate = CountDownLatch(1)
        val runner = UpdateRunner(scope)
        runner.start(release) { downloadVerified(asset, target, stalledOpener(gate)) { downloading(it) } }
        waitUntil { (runner.progress.value as? UpdateProgress.Downloading)?.percent != null }

        runner.cancel()
        gate.countDown()
        delay(STAY_IDLE_MILLIS)

        runner.progress.value shouldBe UpdateProgress.Idle
        runner.installing.value shouldBe null
        target.exists() shouldBe false
        part.exists() shouldBe false
    }

    @Test
    fun aNewRunWaitsForTheCancelledOneToStopAndThenInstalls(): Unit = runBlocking {
        val gate = CountDownLatch(1)
        val runner = UpdateRunner(scope)
        runner.start(release) { downloadVerified(asset, target, stalledOpener(gate)) { downloading(it) } }
        waitUntil { (runner.progress.value as? UpdateProgress.Downloading)?.percent != null }
        runner.cancel()

        runner.start(release) {
            downloadVerified(asset, target, quickOpener()) { downloading(it) }
            installing()
        }
        runner.progress.value shouldBe UpdateProgress.Downloading(null)

        gate.countDown()
        waitUntil { runner.progress.value == UpdateProgress.Installing }
        target.readBytes().contentEquals(bytes) shouldBe true
        part.exists() shouldBe false
    }

    @Test
    fun cancelHasNoEffectOnceInstalling(): Unit = runBlocking {
        val runner = UpdateRunner(scope)
        runner.start(release) { installing() }
        waitUntil { runner.progress.value == UpdateProgress.Installing }

        runner.cancel()

        runner.progress.value shouldBe UpdateProgress.Installing
        runner.installing.value shouldBe release
    }

    private companion object {
        const val WAIT_MILLIS = 10_000L
        const val POLL_MILLIS = 20L
        const val STAY_IDLE_MILLIS = 300L
    }
}
