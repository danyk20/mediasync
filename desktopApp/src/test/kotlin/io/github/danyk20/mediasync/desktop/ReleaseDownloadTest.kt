/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.core.model.ReleaseAsset
import io.github.danyk20.mediasync.feature.diagnostics.DownloadException
import io.github.danyk20.mediasync.feature.diagnostics.DownloadOpener
import io.github.danyk20.mediasync.feature.diagnostics.DownloadResponse
import io.github.danyk20.mediasync.feature.diagnostics.downloadVerified
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class ReleaseDownloadTest {
    @TempDir
    lateinit var folder: File

    private val url = "https://github.com/danyk20/mediasync/releases/download/v0.5.0/MediaSync-0.5.0-ios-unsigned.ipa"
    private val bytes = ByteArray(300_000) { (it % 251).toByte() }

    /** A download that answers [status] with [body], and counts how often it was asked. */
    private class FakeOpener(private val status: Int = 200, private val body: ByteArray) : DownloadOpener {
        var asked = 0

        override fun open(url: String): DownloadResponse {
            asked++
            return DownloadResponse(status, ByteArrayInputStream(body))
        }
    }

    private fun asset(sha256: String? = sha256Of(bytes), size: Long? = bytes.size.toLong(), url: String = this.url) =
        ReleaseAsset("MediaSync-0.5.0-ios-unsigned.ipa", url, sha256 = sha256, size = size)

    private fun target() = File(folder, "updates/MediaSync.ipa")

    private fun leftovers() = folder.walkTopDown().filter { it.isFile }.map { it.name }.toList()

    @Test
    fun aVerifiedDownloadAppearsAtTheTargetAndLeavesNoPartFile() {
        val target = target()
        val progress = mutableListOf<Int?>()
        runBlocking {
            downloadVerified(asset(), target, FakeOpener(body = bytes)) { progress += it }
        }
        Files.readAllBytes(target.toPath()) shouldBe bytes
        leftovers() shouldBe listOf("MediaSync.ipa")
        progress.last() shouldBe 100
        progress.zipWithNext().all { (a, b) -> a!! <= b!! } shouldBe true
    }

    @Test
    fun aFileWithTheWrongSha256IsRemoved() {
        val failure = shouldThrow<DownloadException> {
            runBlocking { downloadVerified(asset(sha256 = sha256Of(ByteArray(3))), target(), FakeOpener(body = bytes)) }
        }
        failure.message!!.contains("SHA-256") shouldBe true
        target().exists() shouldBe false
        leftovers() shouldBe emptyList()
    }

    @Test
    fun aFileLongerThanPromisedStopsAndIsRemoved() {
        shouldThrow<DownloadException> {
            runBlocking { downloadVerified(asset(), target(), FakeOpener(body = bytes + ByteArray(10))) }
        }
        target().exists() shouldBe false
        leftovers() shouldBe emptyList()
    }

    @Test
    fun aTruncatedFileIsRemoved() {
        shouldThrow<DownloadException> {
            runBlocking { downloadVerified(asset(), target(), FakeOpener(body = bytes.copyOf(1000))) }
        }
        target().exists() shouldBe false
        leftovers() shouldBe emptyList()
    }

    @Test
    fun anErrorAnswerDownloadsNothing() {
        shouldThrow<DownloadException> {
            runBlocking { downloadVerified(asset(), target(), FakeOpener(status = 404, body = bytes)) }
        }
        leftovers() shouldBe emptyList()
    }

    @Test
    fun anAssetThatIsNotTrustedIsRefusedBeforeAnyFetch() {
        val opener = FakeOpener(body = bytes)
        shouldThrow<DownloadException> { runBlocking { downloadVerified(asset(sha256 = null), target(), opener) } }
        shouldThrow<DownloadException> {
            runBlocking { downloadVerified(asset(url = "https://example.test/x.ipa"), target(), opener) }
        }
        opener.asked shouldBe 0
        leftovers() shouldBe emptyList()
    }

    @Test
    fun aCancelledDownloadDeletesItsPartFile() {
        val big = ByteArray(1 shl 20) { 7 }
        val job = Job()
        runBlocking {
            val running = launch(job + Dispatchers.IO) {
                val promised = asset(sha256 = sha256Of(big), size = big.size.toLong())
                downloadVerified(promised, target(), FakeOpener(body = big)) {
                    if (it != null && it >= 10) job.cancel()
                }
            }
            running.join()
        }
        target().exists() shouldBe false
        leftovers() shouldBe emptyList()
    }

    @Test
    fun aDownloadOfUnknownSizeReportsNoPercentAndStillNeedsTheSha256() {
        val progress = mutableListOf<Int?>()
        runBlocking {
            downloadVerified(asset(size = null), target(), FakeOpener(body = bytes)) { progress += it }
        }
        progress.all { it == null } shouldBe true
        leftovers() shouldBe listOf("MediaSync.ipa")
    }

    private companion object {
        fun sha256Of(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}
