/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.feature.diagnostics

import io.github.danyk20.mediasync.core.model.Release
import io.github.danyk20.mediasync.core.model.ReleaseAsset
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.Test

class ApkChoiceTest {
    private val names = listOf(
        "mediasync-v0.5.0.apk",
        "mediasync-v0.5.0-arm64-v8a.apk",
        "mediasync-v0.5.0-armeabi-v7a.apk",
        "mediasync-v0.5.0-x86_64.apk",
        "mediasync-v0.5.0.aab",
    )
    private val release = Release("0.5.0", "https://example.test/page", names.map { ReleaseAsset(it, "https://x/$it") })

    @Test
    fun aPhoneGetsTheSplitForItsFirstPreferredCpu() {
        pickApk(release, listOf("arm64-v8a", "armeabi-v7a"))?.name shouldBe "mediasync-v0.5.0-arm64-v8a.apk"
    }

    @Test
    fun aPhoneWithoutItsOwnSplitGetsTheNextCpuThatHasOne() {
        pickApk(release, listOf("x86", "armeabi-v7a"))?.name shouldBe "mediasync-v0.5.0-armeabi-v7a.apk"
    }

    @Test
    fun aPhoneWithNoSplitGetsTheUniversalApk() {
        pickApk(release, listOf("riscv64"))?.name shouldBe "mediasync-v0.5.0.apk"
        val withoutSplit = release.copy(assets = release.assets.filterNot { it.name.endsWith("arm64-v8a.apk") })
        pickApk(withoutSplit, listOf("arm64-v8a"))?.name shouldBe "mediasync-v0.5.0.apk"
    }

    @Test
    fun noApkMeansNothingToInstall() {
        pickApk(release.copy(assets = emptyList()), listOf("arm64-v8a")).shouldBeNull()
        pickApk(release.copy(version = "0.6.0"), listOf("arm64-v8a")).shouldBeNull()
    }
}
