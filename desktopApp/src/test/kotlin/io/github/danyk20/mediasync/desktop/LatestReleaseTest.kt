/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.core.model.Release
import io.github.danyk20.mediasync.core.model.ReleaseAsset
import io.github.danyk20.mediasync.core.model.parseRelease
import io.github.danyk20.mediasync.feature.diagnostics.pickInstaller
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class LatestReleaseTest {
    private val page = "https://github.com/danyk20/mediasync/releases/tag/v0.19.0"
    private val assets = listOf(
        "macos-arm64.dmg",
        "macos-x64.dmg",
        "windows-x64.msi",
        "linux-amd64.deb",
        "linux-x86_64.rpm",
    ).map { ReleaseAsset("MediaSync-0.19.0-$it", "https://example.test/$it") }

    @Test
    fun `picks the Apple silicon disk image on an arm64 Mac`() {
        pickInstaller(assets, "Mac OS X", "aarch64", hasDpkg = false)?.url shouldBe
            "https://example.test/macos-arm64.dmg"
    }

    @Test
    fun `picks the Intel disk image on an x86_64 Mac`() {
        pickInstaller(assets, "Mac OS X", "x86_64", hasDpkg = false)?.url shouldBe "https://example.test/macos-x64.dmg"
    }

    @Test
    fun `picks the MSI on Windows`() {
        pickInstaller(assets, "Windows 11", "amd64", hasDpkg = false)?.url shouldBe
            "https://example.test/windows-x64.msi"
    }

    @Test
    fun `picks the deb on Linux with dpkg and the rpm without it`() {
        pickInstaller(assets, "Linux", "amd64", hasDpkg = true)?.url shouldBe "https://example.test/linux-amd64.deb"
        pickInstaller(assets, "Linux", "amd64", hasDpkg = false)?.url shouldBe "https://example.test/linux-x86_64.rpm"
    }

    @Test
    fun `has no installer for an architecture the release lacks`() {
        pickInstaller(assets, "Windows 11", "aarch64", hasDpkg = false) shouldBe null
        pickInstaller(assets, "Linux", "aarch64", hasDpkg = true) shouldBe null
    }

    @Test
    fun `has no installer for an unknown system or an empty release`() {
        pickInstaller(assets, "FreeBSD", "amd64", hasDpkg = false) shouldBe null
        pickInstaller(emptyList(), "Mac OS X", "aarch64", hasDpkg = false) shouldBe null
    }

    @Test
    fun `the latest release points at the installer for this computer, else the page`() {
        val json = """{"tag_name": "v0.19.0", "html_url": "$page", "assets": [
            {"name": "MediaSync-0.19.0-windows-x64.msi", "browser_download_url": "https://example.test/w.msi"}]}"""
        val requested = mutableListOf<String>()
        val get: (String) -> String? = { url ->
            requested += url
            json
        }
        latestForComputer(get, "Windows 11", "amd64", hasDpkg = false) shouldBe
            Release(
                "0.19.0",
                "https://example.test/w.msi",
                listOf(ReleaseAsset("MediaSync-0.19.0-windows-x64.msi", "https://example.test/w.msi")),
            )
        latestForComputer(get, "Linux", "amd64", hasDpkg = true)?.url shouldBe page
        latestForComputer({ null }, "Windows 11", "amd64", hasDpkg = false) shouldBe null
        requested.size shouldBe 2
    }

    @Test
    fun `reads the assets of GitHub's answer`() {
        val json = """
            {"tag_name": "v0.19.0", "html_url": "$page", "assets": [
              {"name": "MediaSync-0.19.0-windows-x64.msi", "browser_download_url": "https://example.test/w.msi"},
              {"name": "no url"}
            ]}
        """.trimIndent()
        parseRelease(json) shouldBe Release(
            "0.19.0",
            page,
            listOf(ReleaseAsset("MediaSync-0.19.0-windows-x64.msi", "https://example.test/w.msi")),
        )
    }
}
