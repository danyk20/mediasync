/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The width of the desktop window's content, before its pages are centred (the desktop app's scaffold sets it). Zero
 * everywhere else, so a page there keeps its single column.
 */
val LocalDesktopWidth = compositionLocalOf { 0.dp }

/** The window width from which a desktop overview lays out two columns. */
val DESKTOP_TWO_COLUMN_MIN_WIDTH: Dp = 1000.dp

private val OVERVIEW_COLUMN_GAP = 24.dp
private val OVERVIEW_ITEM_GAP = 16.dp

/** Whether an overview lays out two columns: the desktop layout, in a window [DESKTOP_TWO_COLUMN_MIN_WIDTH] wide. */
@Composable
fun isDesktopTwoColumn(): Boolean =
    LocalDesktopLayout.current && LocalDesktopWidth.current >= DESKTOP_TWO_COLUMN_MIN_WIDTH

/** Full width on Android; on the desktop the control keeps its own width, so it sits start-aligned. */
@Composable
fun Modifier.fillWidthUnlessDesktop(): Modifier = if (LocalDesktopLayout.current) this else fillMaxWidth()

/** On the desktop the pointer shows a hand over this element, which can be clicked; elsewhere nothing changes. */
@Composable
fun Modifier.desktopHandCursor(): Modifier =
    if (LocalDesktopLayout.current) pointerHoverIcon(PointerIcon.Hand) else this

/**
 * The two parts of an overview. In a wide desktop window each part is a column, side by side with 24.dp between them;
 * otherwise [left] and [right] follow each other in the enclosing column, as they always did.
 */
@Composable
fun ColumnScope.TwoColumnOverview(
    left: @Composable ColumnScope.() -> Unit,
    right: @Composable ColumnScope.() -> Unit,
) {
    if (isDesktopTwoColumn()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(OVERVIEW_COLUMN_GAP)) {
            OverviewColumn(Modifier.weight(1f), left)
            OverviewColumn(Modifier.weight(1f), right)
        }
    } else {
        left()
        right()
    }
}

@Composable
private fun OverviewColumn(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(OVERVIEW_ITEM_GAP)) { content() }
}

/**
 * The top bar of a screen, with the same parameters as [TopAppBar]. On Android those are passed on unchanged. On the
 * desktop it is a slim page header: the title as a headline, the [actions] on the right, and no colour change when the
 * page scrolls. A [navigationIcon] is kept on the desktop too, since it is the only way back out of a selection.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaSyncTopBar(
    title: @Composable () -> Unit,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    if (LocalDesktopLayout.current) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, top = 24.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            navigationIcon?.let { icon ->
                icon()
                Spacer(Modifier.width(8.dp))
            }
            CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.headlineSmall) {
                Box(Modifier.weight(1f)) { title() }
            }
            actions()
        }
    } else {
        TopAppBar(title = title, navigationIcon = navigationIcon ?: {}, actions = actions)
    }
}
