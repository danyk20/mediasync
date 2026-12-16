/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.model

import io.github.danyk20.mediasync.core.model.Release
import io.github.danyk20.mediasync.core.model.ReleaseAsset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class UpdateModelTest {
    private val page = "https://github.com/danyk20/mediasync/releases/tag/v0.5.0"
    private val ipaUrl =
        "https://github.com/danyk20/mediasync/releases/download/v0.5.0/MediaSync-0.5.0-ios-unsigned.ipa"
    private val hash = "a".repeat(64)

    /** GitHub's answer for release [version] with one .ipa, [digest] (or none) and [url]. */
    private fun answer(version: String = "0.5.0", digest: String? = "sha256:$hash", url: String = ipaUrl): String {
        val digestField = digest?.let { """, "digest": "$it"""" }.orEmpty()
        return """{"tag_name": "v$version", "html_url": "$page", "assets": [
            {"name": "MediaSync-$version-ios-unsigned.ipa", "browser_download_url": "$url"$digestField}]}"""
    }

    @Test
    fun noAnswerFromGitHubFailsTheCheck() {
        assertEquals(UpdateState.Failed, latestState(null, "0.4.0") { true })
    }

    @Test
    fun anOlderOrSameReleaseIsTheLatest() {
        assertEquals(UpdateState.Latest, latestState(answer("0.4.0"), "0.4.0") { true })
        assertEquals(UpdateState.Latest, latestState(answer("0.3.0"), "0.4.0") { true })
    }

    @Test
    fun aNewerReleaseOffersTheSideloadersThatAreInstalled() {
        val asset = ReleaseAsset("MediaSync-0.5.0-ios-unsigned.ipa", ipaUrl, sha256 = hash)
        assertEquals(
            UpdateState.Newer(Release("0.5.0", page, listOf(asset)), ipaUrl, listOf(Sideloader.ALTSTORE)),
            latestState(answer(), "0.4.0") { it == "altstore://" },
        )
    }

    @Test
    fun anIpaWithoutAShaOrFromAnotherHostIsNotOffered() {
        val withoutSha = latestState(answer(digest = null), "0.4.0") { true }
        assertEquals(null, (withoutSha as UpdateState.Newer).ipaUrl)
        val otherHost = latestState(answer(url = "https://example.test/x.ipa"), "0.4.0") { true }
        assertEquals(null, (otherHost as UpdateState.Newer).ipaUrl)
    }

    @Test
    fun noInstalledSideloaderLeavesNothingToInstallWith() {
        val state = latestState(answer(), "0.4.0") { false } as UpdateState.Newer
        assertEquals(emptyList(), state.sideloaders)
    }

    @Test
    fun theCheckRunsOnlyWhenAskedAndAgainOnlyWhenIdle() = runTest {
        var asked = 0
        val model = UpdateModel(this, "0.4.0", fetchLatest = {
            asked++
            answer()
        }, canOpen = { it == "sidestore://" })
        assertEquals(UpdateState.Idle, model.update.value)
        assertEquals(0, asked)

        model.check()
        model.check()
        advanceUntilIdle()

        assertEquals(1, asked)
        assertEquals(listOf(Sideloader.SIDESTORE), (model.update.value as UpdateState.Newer).sideloaders)
    }

    @Test
    fun aSpaceAndPlusAndSlashAreEncoded() {
        assertEquals("https%3A%2F%2Fa.b%2Fc%20d%2Be", percentEncode("https://a.b/c d+e"))
    }

    @Test
    fun unreservedCharactersStayAsTheyAre() {
        assertEquals("AZaz09-._~", percentEncode("AZaz09-._~"))
    }

    @Test
    fun otherBytesAreEncodedAsUtf8() {
        assertEquals("%C3%A9%E2%82%AC", percentEncode("é€"))
    }

    @Test
    fun theInstallLinkCarriesTheEncodedIpaAddress() {
        assertEquals(
            "sidestore://install?url=https%3A%2F%2Fx.test%2Fy%20z.ipa",
            Sideloader.SIDESTORE.installLink("https://x.test/y z.ipa"),
        )
        assertEquals(
            "altstore://install?url=https%3A%2F%2Fx.test%2Fa.ipa",
            Sideloader.ALTSTORE.installLink("https://x.test/a.ipa"),
        )
    }
}
