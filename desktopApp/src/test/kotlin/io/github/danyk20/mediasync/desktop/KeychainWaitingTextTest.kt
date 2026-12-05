/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.desktop.generated.resources.Res
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_keychain_linux
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_keychain_mac
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_keychain_windows
import io.kotest.matchers.shouldBe
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class KeychainWaitingTextTest {
    private val savedLocale: Locale = Locale.getDefault()

    @BeforeEach
    fun englishFirst() {
        Locale.setDefault(Locale.ENGLISH)
    }

    @AfterEach
    fun restoreLocale() {
        Locale.setDefault(savedLocale)
    }

    @Test
    fun macOsNamesTheKeychain() {
        keychainWaitingText("Mac OS X") shouldBe Res.string.desktop_keychain_mac
        keychainWaitingText("Darwin") shouldBe Res.string.desktop_keychain_mac
    }

    @Test
    fun windowsNamesCredentialManager() {
        keychainWaitingText("Windows 11") shouldBe Res.string.desktop_keychain_windows
    }

    @Test
    fun linuxAndUnknownSystemsNameTheKeyring() {
        keychainWaitingText("Linux") shouldBe Res.string.desktop_keychain_linux
        keychainWaitingText("") shouldBe Res.string.desktop_keychain_linux
    }

    @Test
    fun theWaitingTextReadsInEnglish() {
        runBlocking { getString(keychainWaitingText("Linux")) } shouldBe "Waiting for the system keyring to unlock…"
    }
}
