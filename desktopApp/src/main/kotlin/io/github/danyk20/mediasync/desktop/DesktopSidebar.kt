/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.github.danyk20.mediasync.core.designsystem.component.LocalDesktopWidth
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
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private val SIDEBAR_WIDTH = 240.dp

/** The widest a page's content gets on the desktop; a wider window centres it. */
private val MAX_CONTENT_WIDTH = 880.dp

/** The test tag of the centred content pane. */
internal const val CONTENT_TAG = "desktop-content"
private val SIDEBAR_PADDING = 12.dp
private val ICON_SIZE = 32.dp
private val ICON_GAP = 8.dp
private val SECTION_GAP = 16.dp
private val ITEM_GAP = 2.dp

/**
 * One sidebar item: its [id] (stable and language-free; the test tag is built from it), its [label] in the computer's
 * language, and the screen it opens.
 */
internal data class SidebarEntry(val id: String, val label: StringResource, val destination: Destination)

/** The sidebar items for [role], in order; empty for no role (the role choice has no sidebar). */
internal fun sidebarEntries(role: DeviceRole?): List<SidebarEntry> = when (role) {
    null -> emptyList()

    DeviceRole.CONSUMER -> listOf(
        SidebarEntry("overview", Res.string.desktop_nav_overview, Destination.ConsumerHome),
        SidebarEntry("pair", Res.string.desktop_pair_device, Destination.ConsumerPairing),
        SidebarEntry("backup", Res.string.desktop_nav_backup_folder, Destination.ConsumerBackup),
        SidebarEntry("schedule", Res.string.desktop_nav_schedule, Destination.ConsumerSchedule),
        SidebarEntry("internet", Res.string.desktop_nav_internet_sync, Destination.ConsumerInternet),
        SidebarEntry("settings", Res.string.desktop_settings, Destination.Settings),
        SidebarEntry("diagnostics", Res.string.desktop_nav_diagnostics, Destination.Diagnostics),
    )

    DeviceRole.PRODUCER -> listOf(
        SidebarEntry("overview", Res.string.desktop_nav_overview, Destination.ProducerHome),
        SidebarEntry("folders", Res.string.desktop_nav_folders, Destination.ProducerFolders),
        SidebarEntry("waiting", Res.string.desktop_nav_waiting, Destination.ProducerWaiting()),
        SidebarEntry("order", Res.string.desktop_nav_sending_order, Destination.ProducerSendingOrder),
        SidebarEntry("pair", Res.string.desktop_pair_device, Destination.ProducerPairing()),
        SidebarEntry("settings", Res.string.desktop_settings, Destination.Settings),
        SidebarEntry("diagnostics", Res.string.desktop_nav_diagnostics, Destination.Diagnostics),
    )
}

/**
 * The index of the entry to highlight for [current], or null. Any Waiting or pairing screen highlights its item;
 * photo details (reached from Overview) highlight Overview.
 */
internal fun selectedEntry(entries: List<SidebarEntry>, current: Destination?): Int? {
    val key = when (current) {
        is Destination.ProducerWaiting -> Destination.ProducerWaiting()
        is Destination.ProducerPairing -> Destination.ProducerPairing()
        Destination.ProducerPhotoDetails -> entries.firstOrNull()?.destination
        else -> current
    }
    return entries.indexOfFirst { it.destination == key }.takeIf { it >= 0 }
}

/** The app's window: the sidebar beside [content] for a role, or [content] alone without one. */
@Composable
internal fun DesktopScaffold(
    role: DeviceRole?,
    current: Destination?,
    navigateTo: (Destination) -> Unit,
    content: @Composable () -> Unit,
) {
    val entries = remember(role) { sidebarEntries(role) }
    if (entries.isEmpty()) {
        content()
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // The pages read the window's width (two columns in a wide one), before they are centred below.
        CompositionLocalProvider(LocalDesktopWidth provides maxWidth) {
            Row(Modifier.fillMaxSize()) {
                DesktopSidebar(entries, selectedEntry(entries, current), navigateTo)
                VerticalDivider()
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    // The pages are centred, and never wider than MAX_CONTENT_WIDTH.
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        Box(Modifier.widthIn(max = MAX_CONTENT_WIDTH).fillMaxSize().testTag(CONTENT_TAG)) { content() }
                    }
                }
            }
        }
    }
}

/** The left column: the app's name and one item per entry; [selected] is highlighted. */
@Composable
internal fun DesktopSidebar(
    entries: List<SidebarEntry>,
    selected: Int?,
    onSelect: (Destination) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(modifier.width(SIDEBAR_WIDTH).fillMaxHeight(), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(SIDEBAR_PADDING)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painter = AppIcon, contentDescription = null, modifier = Modifier.size(ICON_SIZE))
                Spacer(Modifier.width(ICON_GAP))
                Text("MediaSync", style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.height(SECTION_GAP))
            entries.forEachIndexed { index, entry ->
                NavigationDrawerItem(
                    label = { Text(stringResource(entry.label)) },
                    selected = index == selected,
                    onClick = { onSelect(entry.destination) },
                    modifier = Modifier
                        .padding(vertical = ITEM_GAP)
                        .testTag("sidebar-${entry.id}")
                        .pointerHoverIcon(PointerIcon.Hand),
                )
            }
        }
    }
}
