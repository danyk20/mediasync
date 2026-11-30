/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.sync.android.ReceivedSession
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalPathApi::class)
class DesktopLastReceiveTest {
    private val folder = createTempDirectory("last-receive")
    private val file = folder.resolve("last-receive.properties")

    @Test
    fun `a stored receive is read back after a restart`() {
        writeReceive(file, StoredReceive(atMillis = 1_700_000_000_000, received = 7, producerName = "Work PC"))

        readReceive(file) shouldBe StoredReceive(1_700_000_000_000, 7, "Work PC")
    }

    @Test
    fun `no file, or an unreadable one, is no last sync`() {
        readReceive(file).shouldBeNull()

        file.toFile().writeText("at_millis=not-a-number\n")
        readReceive(file).shouldBeNull()
    }

    @Test
    fun `a session without a sender name keeps none`() {
        writeReceive(file, StoredReceive(atMillis = 5, received = 1, producerName = null))

        readReceive(file) shouldBe StoredReceive(5, 1, null)
    }

    @Test
    fun `keep writes each receiving session and the latest is in memory`() = runBlocking<Unit> {
        val store = DesktopLastReceive(AppPaths(folder))
        val first = ReceivedSession(id = 1, producerName = "Work PC", received = 2, atMillis = 10)
        val second = ReceivedSession(id = 2, producerName = "Work PC", received = 9, atMillis = 20)

        store.keep(flowOf(null, first, first, second))

        store.latest.value shouldBe StoredReceive(20, 9, "Work PC")
        readReceive(folder.resolve("last-receive.properties")) shouldBe StoredReceive(20, 9, "Work PC")
        DesktopLastReceive(AppPaths(folder)).latest.value shouldBe StoredReceive(20, 9, "Work PC")
    }

    @AfterEach
    fun cleanUp() {
        folder.deleteRecursively()
    }
}
