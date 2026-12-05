/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.core.model.DeviceRole
import io.github.danyk20.mediasync.desktop.generated.resources.Res
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_nav_backup_folder
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_nav_diagnostics
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_nav_folders
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_nav_internet_sync
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_nav_overview
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_nav_schedule
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_nav_sending_order
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_nav_waiting
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_pair_device
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_settings
import io.github.danyk20.mediasync.navigation.Destination
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class DesktopSidebarTest {

    @Test
    fun aReceivingComputerHasItsItemsInOrder() {
        val entries = sidebarEntries(DeviceRole.CONSUMER)

        entries.map { it.id } shouldBe listOf(
            "overview",
            "pair",
            "backup",
            "schedule",
            "internet",
            "settings",
            "diagnostics",
        )
        entries.map { it.label } shouldBe listOf(
            Res.string.desktop_nav_overview,
            Res.string.desktop_pair_device,
            Res.string.desktop_nav_backup_folder,
            Res.string.desktop_nav_schedule,
            Res.string.desktop_nav_internet_sync,
            Res.string.desktop_settings,
            Res.string.desktop_nav_diagnostics,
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

        entries.map { it.id } shouldBe listOf(
            "overview",
            "folders",
            "waiting",
            "order",
            "pair",
            "settings",
            "diagnostics",
        )
        entries.map { it.label } shouldBe listOf(
            Res.string.desktop_nav_overview,
            Res.string.desktop_nav_folders,
            Res.string.desktop_nav_waiting,
            Res.string.desktop_nav_sending_order,
            Res.string.desktop_pair_device,
            Res.string.desktop_settings,
            Res.string.desktop_nav_diagnostics,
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
    fun everyRoleHasDistinctIdsAndLabels() {
        for (role in DeviceRole.entries) {
            val entries = sidebarEntries(role)
            entries.map { it.id }.toSet().size shouldBe entries.size
            entries.map { it.label }.toSet().size shouldBe entries.size
        }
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
