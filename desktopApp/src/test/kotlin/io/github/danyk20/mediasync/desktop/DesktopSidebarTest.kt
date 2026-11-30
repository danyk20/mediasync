/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.core.model.DeviceRole
import io.github.danyk20.mediasync.navigation.Destination
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class DesktopSidebarTest {

    @Test
    fun aReceivingComputerHasItsItemsInOrder() {
        val entries = sidebarEntries(DeviceRole.CONSUMER)

        entries.map { it.label } shouldBe listOf(
            "Overview",
            "Pair device",
            "Backup folder",
            "Schedule",
            "Internet sync",
            "Settings",
            "Diagnostics",
        )
        entries.map { it.destination } shouldBe listOf(
            Destination.ConsumerHome,
            Destination.ConsumerPairing,
            Destination.ConsumerBackup,
            Destination.ConsumerSchedule,
            Destination.ConsumerInternet,
            Destination.Settings,
            Destination.Diagnostics,
        )
    }

    @Test
    fun aSendingComputerHasItsItemsInOrder() {
        val entries = sidebarEntries(DeviceRole.PRODUCER)

        entries.map { it.label } shouldBe listOf(
            "Overview",
            "Folders",
            "Waiting",
            "Sending order",
            "Pair device",
            "Settings",
            "Diagnostics",
        )
        entries.map { it.destination } shouldBe listOf(
            Destination.ProducerHome,
            Destination.ProducerFolders,
            Destination.ProducerWaiting(),
            Destination.ProducerSendingOrder,
            Destination.ProducerPairing(),
            Destination.Settings,
            Destination.Diagnostics,
        )
    }

    @Test
    fun noRoleHasNoSidebar() {
        sidebarEntries(null).isEmpty() shouldBe true
    }

    @Test
    fun theHighlightFollowsTheScreen() {
        val receiving = sidebarEntries(DeviceRole.CONSUMER)
        val sending = sidebarEntries(DeviceRole.PRODUCER)

        selectedEntry(receiving, Destination.ConsumerBackup) shouldBe 2
        selectedEntry(sending, Destination.ProducerWaiting(leftOut = true)) shouldBe 2
        selectedEntry(sending, Destination.ProducerPairing("https://example.test/link")) shouldBe 4
        selectedEntry(sending, Destination.ProducerPhotoDetails) shouldBe 0
        selectedEntry(sending, Destination.RoleChoice) shouldBe null
    }
}
