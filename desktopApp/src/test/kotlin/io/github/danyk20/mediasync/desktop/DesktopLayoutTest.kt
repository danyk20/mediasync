/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import io.github.danyk20.mediasync.core.model.DeviceRole
import io.kotest.matchers.comparables.shouldBeGreaterThanOrEqualTo
import io.kotest.matchers.comparables.shouldBeLessThanOrEqualTo
import io.kotest.matchers.shouldBe
import java.nio.file.Path
import kotlin.math.roundToInt
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** The desktop pages: their width in a wide window, and their overview's columns in wide and narrow windows. */
@OptIn(ExperimentalTestApi::class)
class DesktopLayoutTest {

    @TempDir
    lateinit var directory: Path

    private val graphs = TestGraphs()

    @AfterEach
    fun shutDownGraphs() = graphs.shutDown()

    @Test
    fun thePagesAreAtMostEightHundredEightyDpWideInAWideWindow() {
        val graph = graphs.create(directory)
        runBlocking { graph.settings.setRole(DeviceRole.CONSUMER) }

        runComposeUiTest {
            var density = 1f
            setContent {
                density = LocalDensity.current.density
                Box(Modifier.size(WIDE_WINDOW.dp, WINDOW_HEIGHT.dp)) { DesktopRoot(graph) }
            }
            waitUntil(timeoutMillis = WAIT_MILLIS) {
                onAllNodesWithText(READY_TEXT).fetchSemanticsNodes().isNotEmpty()
            }
            val width = onNodeWithTag(CONTENT_TAG).fetchSemanticsNode().size.width
            width shouldBeLessThanOrEqualTo (MAX_CONTENT_DP * density).roundToInt()
        }
    }

    @Test
    fun theOverviewHasTwoColumnsInAWideWindow() {
        val graph = graphs.create(directory)
        runBlocking { graph.settings.setRole(DeviceRole.CONSUMER) }
        runBlocking { graph.settings.setBackupFolder(directory.resolve("Backup").toString()) }

        runComposeUiTest {
            setContent { Box(Modifier.size(TWO_COLUMN_WINDOW.dp, WINDOW_HEIGHT.dp)) { DesktopRoot(graph) } }
            waitUntil(timeoutMillis = WAIT_MILLIS) { pageShows(READY_TEXT) && pageShows(BACKUP_ROW) }
            val ready = pageNode(READY_TEXT).boundsInRoot
            val backup = pageNode(BACKUP_ROW).boundsInRoot
            // Side by side: the backup row starts to the right of the status card.
            (backup.left > ready.right) shouldBe true
        }
    }

    @Test
    fun theOverviewHasOneColumnInANarrowWindow() {
        val graph = graphs.create(directory)
        runBlocking { graph.settings.setRole(DeviceRole.CONSUMER) }
        runBlocking { graph.settings.setBackupFolder(directory.resolve("Backup").toString()) }

        runComposeUiTest {
            setContent { Box(Modifier.size(NARROW_WINDOW.dp, WINDOW_HEIGHT.dp)) { DesktopRoot(graph) } }
            waitUntil(timeoutMillis = WAIT_MILLIS) { pageShows(READY_TEXT) && pageShows(BACKUP_ROW) }
            val ready = pageNode(READY_TEXT).boundsInRoot
            val backup = pageNode(BACKUP_ROW).boundsInRoot
            // One column: the backup row comes below the status card.
            backup.top shouldBeGreaterThanOrEqualTo ready.bottom
        }
    }

    /** Whether the page (not the sidebar, which has some of the same words) shows [text]. */
    private fun ComposeUiTest.pageShows(text: String): Boolean =
        onAllNodes(hasText(text) and hasAnyAncestor(hasTestTag(CONTENT_TAG))).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeUiTest.pageNode(text: String): SemanticsNode =
        onAllNodes(hasText(text) and hasAnyAncestor(hasTestTag(CONTENT_TAG))).fetchSemanticsNodes().first()

    private companion object {
        const val READY_TEXT = "Ready to receive"
        const val BACKUP_ROW = "Backup folder"
        const val WAIT_MILLIS = 15_000L
        const val WINDOW_HEIGHT = 800
        const val WIDE_WINDOW = 1400
        const val TWO_COLUMN_WINDOW = 1200
        const val NARROW_WINDOW = 900
        const val MAX_CONTENT_DP = 880
    }
}
