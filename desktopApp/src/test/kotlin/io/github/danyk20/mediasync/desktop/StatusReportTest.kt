/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.core.model.DeviceRole
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Test

class StatusReportTest {
    private fun receiver(
        listening: Boolean = true,
        backup: String? = "/srv/photos",
        partners: List<String> = listOf("A", "B"),
    ) = StatusFacts(
        version = "0.10.2",
        role = DeviceRole.CONSUMER,
        status = "Last sync: today 14:02 · 12 received",
        listening = listening,
        port = if (listening) 47420 else null,
        partners = partners,
        backupFolder = backup,
        waitingForKeychain = false,
    )

    @Test
    fun `a receiving computer lists what it listens on, its phones and its backup folder`() {
        receiver().lines() shouldBe listOf(
            "MediaSync 0.10.2",
            "Role: receiving",
            "Status: Last sync: today 14:02 · 12 received",
            "Listening on port 47420",
            "Paired devices: 2",
            "Backup folder: /srv/photos",
        )
    }

    @Test
    fun `a sending computer with no pairing yet says so`() {
        val sender = StatusFacts(
            version = "0.10.2",
            role = DeviceRole.PRODUCER,
            status = "Not synced yet",
            listening = null,
            port = null,
            partners = emptyList(),
            backupFolder = null,
            waitingForKeychain = true,
        )
        sender.lines() shouldBe listOf(
            "MediaSync 0.10.2",
            "Role: sending",
            "Status: Not synced yet",
            "Waiting for the keychain to unlock",
            "Paired with: nobody yet",
        )
    }

    @Test
    fun `no role chosen yet is said as such`() {
        val fresh = receiver().copy(
            role = null,
            listening = null,
            port = null,
            partners = emptyList(),
            backupFolder = null,
        )
        fresh.lines()[1] shouldBe "Role: not chosen yet"
    }

    @Test
    fun `json is one line with the facts under stable names`() {
        val json = receiver().json()
        json shouldBe "{\"version\":\"0.10.2\",\"role\":\"receiver\"," +
            "\"status\":\"Last sync: today 14:02 · 12 received\",\"listening\":true,\"port\":47420," +
            "\"paired\":2,\"backupFolder\":\"/srv/photos\",\"waitingForKeychain\":false}"
    }

    @Test
    fun `json shows null where a fact does not apply`() {
        val fresh = receiver().copy(
            role = null,
            listening = null,
            port = null,
            partners = emptyList(),
            backupFolder = null,
        )
        fresh.json() shouldContain "\"role\":null,"
        fresh.json() shouldContain "\"backupFolder\":null"
    }

    @Test
    fun `json strings escape quotes, backslashes, line breaks and control characters`() {
        jsonString("a\"b\\c") shouldBe "\"a\\\"b\\\\c\""
        jsonString("line\nbreak\ttab\r") shouldBe "\"line\\nbreak\\ttab\\r\""
        jsonString("\u0001") shouldBe "\"\\u0001\""
        jsonString("Zoë · 14:02") shouldBe "\"Zoë · 14:02\""
    }
}
