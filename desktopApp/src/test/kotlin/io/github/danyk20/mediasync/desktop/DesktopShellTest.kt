/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.danyk20.mediasync.core.model.DeviceRole
import io.github.danyk20.mediasync.navigation.Destination
import io.kotest.matchers.shouldBe
import java.nio.file.Path
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** The desktop window with its sidebar, headless: every sidebar item opens its screen, and Back is never needed. */
@OptIn(ExperimentalTestApi::class)
class DesktopShellTest {

    @TempDir
    lateinit var directory: Path

    private val graphs = TestGraphs()

    @AfterEach
    fun shutDownGraphs() = graphs.shutDown()

    @Test
    fun everyReceivingSidebarItemOpensItsScreen() {
        val graph = graphs.create(directory)
        runBlocking { graph.settings.setRole(DeviceRole.CONSUMER) }

        runComposeUiTest {
            setContent { DesktopRoot(graph) }
            waitUntil(timeoutMillis = WAIT_MILLIS) { sidebarShown("Overview") }
            for ((label, marker) in RECEIVING_SCREENS) openScreen(label, marker)
        }
    }

    @Test
    fun everySendingSidebarItemOpensItsScreen() {
        val graph = graphs.create(directory)
        runBlocking { graph.settings.setRole(DeviceRole.PRODUCER) }

        runComposeUiTest {
            setContent { DesktopRoot(graph) }
            waitUntil(timeoutMillis = WAIT_MILLIS) { sidebarShown("Overview") }
            for ((label, marker) in SENDING_SCREENS) openScreen(label, marker)
        }
    }

    @Test
    fun overviewReturnsToTheHomeFromAnotherScreen() {
        val graph = graphs.create(directory)
        runBlocking { graph.settings.setRole(DeviceRole.CONSUMER) }

        runComposeUiTest {
            setContent { DesktopRoot(graph) }
            waitUntil(timeoutMillis = WAIT_MILLIS) { sidebarShown("Settings") }
            onNodeWithTag("sidebar-Settings").performClick()
            waitUntil(timeoutMillis = WAIT_MILLIS) {
                onAllNodesWithText("Reset MediaSync").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithTag("sidebar-Overview").performClick()
            waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodesWithText(READY_TEXT).fetchSemanticsNodes().isNotEmpty() }
            onAllNodesWithText("Reset MediaSync").fetchSemanticsNodes().isEmpty() shouldBe true
        }
    }

    @Test
    fun theDesktopScreensHaveNoDoneButtonAndNoMoreMenu() {
        val graph = graphs.create(directory)
        runBlocking { graph.settings.setRole(DeviceRole.CONSUMER) }

        runComposeUiTest {
            setContent { DesktopRoot(graph) }
            waitUntil(timeoutMillis = WAIT_MILLIS) { sidebarShown("Overview") }
            onAllNodesWithContentDescription(MORE_OPTIONS).fetchSemanticsNodes().isEmpty() shouldBe true
            onNodeWithTag("sidebar-Settings").performClick()
            waitUntil(timeoutMillis = WAIT_MILLIS) {
                onAllNodesWithText("Reset MediaSync").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText("Reset MediaSync").performScrollTo()
            onAllNodesWithText(DONE).fetchSemanticsNodes().isEmpty() shouldBe true
        }
    }

    @Test
    fun theRoleChoiceHasNoSidebar() {
        val graph = graphs.create(directory)

        runComposeUiTest {
            setContent { DesktopRoot(graph) }
            waitUntil(timeoutMillis = WAIT_MILLIS) {
                onAllNodesWithText("This computer sends").fetchSemanticsNodes().isNotEmpty()
            }
            onAllNodesWithTag("sidebar-Overview").fetchSemanticsNodes().isEmpty() shouldBe true
        }
    }

    @Test
    fun theMenuOpensScreensAndKnowsTheRole() {
        val graph = graphs.create(directory)
        runBlocking { graph.settings.setRole(DeviceRole.CONSUMER) }
        val menu = DesktopMenuState()

        runComposeUiTest {
            setContent { DesktopRoot(graph, menu = menu) }
            waitUntil(timeoutMillis = WAIT_MILLIS) { sidebarShown("Overview") }
            runOnIdle { menu.navigation.trySend(Destination.Settings) }
            waitUntil(timeoutMillis = WAIT_MILLIS) {
                onAllNodesWithText("Reset MediaSync").fetchSemanticsNodes().isNotEmpty()
            }
            menu.role shouldBe DeviceRole.CONSUMER
        }
    }

    @Test
    fun theAboutBoxShowsTheVersion() {
        val graph = graphs.create(directory)
        runBlocking { graph.settings.setRole(DeviceRole.CONSUMER) }
        val menu = DesktopMenuState()

        runComposeUiTest {
            setContent { DesktopRoot(graph, menu = menu) }
            waitUntil(timeoutMillis = WAIT_MILLIS) { sidebarShown("Overview") }
            runOnIdle { menu.showAbout = true }
            waitUntil(timeoutMillis = WAIT_MILLIS) {
                onAllNodesWithText("About MediaSync").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText("MediaSync ${AppVersion.current}").assertIsDisplayed()
        }
    }

    /**
     * Clicks the sidebar item [label] and waits for [marker], the text only that screen shows. When the marker is the
     * label itself, the screen's own title must show as well (the sidebar has the same text).
     */
    private fun ComposeUiTest.openScreen(label: String, marker: String) {
        onNodeWithTag("sidebar-$label").performClick()
        val expected = if (marker == label) 2 else 1
        try {
            waitUntil(timeoutMillis = WAIT_MILLIS) {
                onAllNodesWithText(marker).fetchSemanticsNodes().size >= expected
            }
        } catch (failure: ComposeTimeoutException) {
            throw AssertionError("The '$label' item does not show '$marker'", failure)
        }
    }

    private fun ComposeUiTest.sidebarShown(label: String): Boolean =
        onAllNodesWithTag("sidebar-$label").fetchSemanticsNodes().isNotEmpty()

    private companion object {
        /** Each sidebar label with a text that only its screen shows. */
        val RECEIVING_SCREENS = listOf(
            "Overview" to READY_TEXT,
            "Pair device" to "Add sending device",
            "Backup folder" to "Choose folder",
            "Schedule" to "Sync schedule",
            "Internet sync" to "Set up",
            "Settings" to "Reset MediaSync",
            "Diagnostics" to "Share log",
        )
        val SENDING_SCREENS = listOf(
            "Overview" to SENDING_HOME_TEXT,
            "Folders" to "Folders to send",
            "Waiting" to "New photos and videos",
            "Sending order" to "Sending order",
            "Pair device" to "Paste the receiver's link",
            "Settings" to "Reset MediaSync",
            "Diagnostics" to "Share log",
        )
        const val READY_TEXT = "Ready to receive"
        const val SENDING_HOME_TEXT = "Not paired yet"
        const val MORE_OPTIONS = "More options"
        const val DONE = "Done"
        const val WAIT_MILLIS = 15_000L
    }
}
