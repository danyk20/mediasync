/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.core.model

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class ReleaseTest {
    private val page = "https://github.com/danyk20/mediasync/releases/tag/v0.5.0"
    private val download =
        "https://github.com/danyk20/mediasync/releases/download/v0.5.0/MediaSync-0.5.0-ios-unsigned.ipa"
    private val hash = "a".repeat(64)

    @Test
    fun versionsCompareNumberByNumber() {
        isNewer("0.5.0", "0.4.0") shouldBe true
        isNewer("0.10.0", "0.9.3") shouldBe true
        isNewer("1.0", "0.99.99") shouldBe true
        isNewer("0.4.0", "0.4.0") shouldBe false
        isNewer("0.4.0", "0.4.1") shouldBe false
        isNewer("v0.4.1", "0.4.0-debug") shouldBe true
        isNewer("nightly", "0.4.0") shouldBe false
    }

    @Test
    fun gitHubsAnswerGivesTheVersionAndThePage() {
        parseRelease("""{"tag_name": "v0.5.0", "html_url": "$page", "assets": []}""") shouldBe
            Release("0.5.0", page)
        parseRelease("""{"message": "Not Found"}""") shouldBe null
        parseRelease("not json") shouldBe null
    }

    @Test
    fun theDigestOfAnAssetIsItsSha256InLowerCase() {
        val upper = "A".repeat(64)
        assetOf(digest = "sha256:$upper").sha256 shouldBe "a".repeat(64)
        assetOf(digest = "sha256:$hash").sha256 shouldBe hash
    }

    @Test
    fun aDigestOfAnotherAlgorithmOrLengthOrCharacterIsIgnored() {
        assetOf(digest = "sha1:${"a".repeat(40)}").sha256.shouldBeNull()
        assetOf(digest = "sha256:${"a".repeat(63)}").sha256.shouldBeNull()
        assetOf(digest = "sha256:${"a".repeat(63)}g").sha256.shouldBeNull()
        assetOf(digest = hash).sha256.shouldBeNull()
        assetOf(digest = null).sha256.shouldBeNull()
    }

    @Test
    fun theSizeIsAWholeNumberOfBytesOrNothing() {
        assetOf(size = "2048").size shouldBe 2048L
        assetOf(size = "-1").size.shouldBeNull()
        assetOf(size = "\"2048\"").size.shouldBeNull()
        assetOf(size = "1.5").size.shouldBeNull()
        assetOf(size = "null").size.shouldBeNull()
    }

    @Test
    fun onlyAVerifiedFileFromThisProjectsDownloadsIsTrusted() {
        ReleaseAsset("MediaSync.ipa", download, sha256 = hash, size = 1).isTrusted shouldBe true
        ReleaseAsset("MediaSync.ipa", download, sha256 = null, size = 1).isTrusted shouldBe false
        ReleaseAsset("MediaSync.ipa", "https://example.test/MediaSync.ipa", sha256 = hash).isTrusted shouldBe false
        ReleaseAsset("MediaSync.ipa", download.replace("https://", "http://"), sha256 = hash).isTrusted shouldBe false
        ReleaseAsset("MediaSync.ipa", download.replace("danyk20/mediasync", "danyk20/other"), sha256 = hash)
            .isTrusted shouldBe false
    }

    @Test
    fun anAssetWithoutANameOrUrlIsSkipped() {
        val json = """{"tag_name": "v0.5.0", "html_url": "$page", "assets": [
            {"name": "a.dmg"},
            {"browser_download_url": "$download"},
            {"name": "b.msi", "browser_download_url": "$download", "digest": "sha256:$hash"}
        ]}"""
        parseRelease(json)?.assets shouldBe listOf(ReleaseAsset("b.msi", download, sha256 = hash))
    }

    private fun assetOf(digest: String? = null, size: String? = null): ReleaseAsset {
        val digestField = digest?.let { """, "digest": "$it"""" }.orEmpty()
        val sizeField = size?.let { """, "size": $it""" }.orEmpty()
        val json = """{"tag_name": "v0.5.0", "html_url": "$page", "assets": [
            {"name": "MediaSync.ipa", "browser_download_url": "$download"$digestField$sizeField}]}"""
        return parseRelease(json)!!.assets.single()
    }
}
