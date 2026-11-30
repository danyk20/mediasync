/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class KeychainWaitingTextTest {
    @Test
    fun macOsNamesTheKeychain() {
        keychainWaitingText("Mac OS X") shouldBe "Waiting for the Keychain to unlock…"
        keychainWaitingText("Darwin") shouldBe "Waiting for the Keychain to unlock…"
    }

    @Test
    fun windowsNamesCredentialManager() {
        keychainWaitingText("Windows 11") shouldBe "Waiting for Windows Credential Manager…"
    }

    @Test
    fun linuxAndUnknownSystemsNameTheKeyring() {
        keychainWaitingText("Linux") shouldBe "Waiting for the system keyring to unlock…"
        keychainWaitingText("") shouldBe "Waiting for the system keyring to unlock…"
    }
}
