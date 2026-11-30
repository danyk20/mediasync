/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.core.model.PhotoDetails
import io.github.danyk20.mediasync.core.model.SendingOrder
import io.kotest.matchers.shouldBe
import java.nio.file.Path
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** What a sending computer tells phones about its sending, as the user set it in Settings. */
class DesktopDeviceInfoTest {

    @TempDir
    lateinit var directory: Path

    private lateinit var graphs: TestGraphs

    @BeforeEach
    fun setUp() {
        graphs = TestGraphs()
    }

    @AfterEach
    fun tearDown() {
        graphs.shutDown()
    }

    @Test
    fun `the computer sends the photo details, sending order and relay choice the user saved`() {
        val graph = graphs.create(directory)
        runBlocking {
            graph.settings.setPhotoDetails(PhotoDetails.REMOVE_LOCATION)
            graph.settings.setSendingOrder(SendingOrder.OLDEST_FIRST)
            graph.settings.setVideosOverRelay(true)
        }

        val info = DesktopDeviceInfo(graph.settings)

        info.photoDetails() shouldBe PhotoDetails.REMOVE_LOCATION
        info.sendingOrder() shouldBe SendingOrder.OLDEST_FIRST
        info.videosOverRelay() shouldBe true
    }

    @Test
    fun `before anything is saved the computer sends the defaults`() {
        val info = DesktopDeviceInfo(graphs.create(directory).settings)

        info.photoDetails() shouldBe PhotoDetails.Default
        info.sendingOrder() shouldBe SendingOrder.Default
        info.videosOverRelay() shouldBe false
    }
}
