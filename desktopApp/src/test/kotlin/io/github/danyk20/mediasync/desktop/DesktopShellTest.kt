/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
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
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** The desktop window with its sidebar, headless: every sidebar item opens its screen, and Back is never needed. */
@OptIn(ExperimentalTestApi::class)
class DesktopShellTest {

    @TempDir
    lateinit var directory: Path

    private val graphs = TestGraphs()
    private val savedLocale: Locale = Locale.getDefault()

    @BeforeEach
    fun englishFirst() {
        Locale.setDefault(Locale.ENGLISH)
    }

    @AfterEach
    fun restoreLocale() {
        Locale.setDefault(savedLocale)
    }

    @AfterEach
    fun shutDownGraphs() = graphs.shutDown()

    @Test
    fun everyReceivingSidebarItemOpensItsScreen() {
        val graph = graphs.create(directory)
        runBlocking { graph.settings.setRole(DeviceRole.CONSUMER) }

        runComposeUiTest {
            setContent { DesktopRoot(graph) }
            waitUntil(timeoutMillis = WAIT_MILLIS) { sidebarShown("overview") }
            for ((id, marker) in RECEIVING_SCREENS) openScreen(id, marker)
        }
    }

    @Test
    fun everySendingSidebarItemOpensItsScreen() {
        val graph = graphs.create(directory)
        runBlocking { graph.settings.setRole(DeviceRole.PRODUCER) }

        runComposeUiTest {
            setContent { DesktopRoot(graph) }
            waitUntil(timeoutMillis = WAIT_MILLIS) { sidebarShown("overview") }
            for ((id, marker, titleRepeatsLabel) in SENDING_SCREENS) openScreen(id, marker, titleRepeatsLabel)
        }
    }

    @Test
    fun theSidebarIsInTheComputersLanguage() {
        Locale.setDefault(Locale.GERMAN)
        val graph = graphs.create(directory)
        runBlocking { graph.settings.setRole(DeviceRole.CONSUMER) }

        runComposeUiTest {
            setContent { DesktopRoot(graph) }
            waitUntil(timeoutMillis = WAIT_MILLIS) { sidebarShown("overview") }
            onNodeWithTag("sidebar-overview").assertTextEquals("Übersicht")
            onNodeWithTag("sidebar-settings").assertTextEquals("Einstellungen")
        }
    }

    @Test
    fun overviewReturnsToTheHomeFromAnotherScreen() {
        val graph = graphs.create(directory)
        runBlocking { graph.settings.setRole(DeviceRole.CONSUMER) }

        runComposeUiTest {
            setContent { DesktopRoot(graph) }
            waitUntil(timeoutMillis = WAIT_MILLIS) { sidebarShown("settings") }
            onNodeWithTag("sidebar-settings").performClick()
            waitUntil(timeoutMillis = WAIT_MILLIS) {
                onAllNodesWithText("Reset MediaSync").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithTag("sidebar-overview").performClick()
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
            waitUntil(timeoutMillis = WAIT_MILLIS) { sidebarShown("overview") }
            onAllNodesWithContentDescription(MORE_OPTIONS).fetchSemanticsNodes().isEmpty() shouldBe true
            onNodeWithTag("sidebar-settings").performClick()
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
            onAllNodesWithTag("sidebar-overview").fetchSemanticsNodes().isEmpty() shouldBe true
        }
    }

    @Test
    fun theMenuOpensScreensAndKnowsTheRole() {
        val graph = graphs.create(directory)
        runBlocking { graph.settings.setRole(DeviceRole.CONSUMER) }
        val menu = DesktopMenuState()

        runComposeUiTest {
            setContent { DesktopRoot(graph, menu = menu) }
            waitUntil(timeoutMillis = WAIT_MILLIS) { sidebarShown("overview") }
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
            waitUntil(timeoutMillis = WAIT_MILLIS) { sidebarShown("overview") }
            runOnIdle { menu.showAbout = true }
            waitUntil(timeoutMillis = WAIT_MILLIS) {
                onAllNodesWithText("About MediaSync").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText("MediaSync ${AppVersion.current}").assertIsDisplayed()
        }
    }

    /**
     * Clicks the sidebar item [id] and waits for [marker], the text only that screen shows. When [titleRepeatsLabel]
     * is set, the screen's own title shows the same text as the sidebar item, so both must show.
     */
    private fun ComposeUiTest.openScreen(id: String, marker: String, titleRepeatsLabel: Boolean = false) {
        onNodeWithTag("sidebar-$id").performClick()
        val expected = if (titleRepeatsLabel) 2 else 1
        try {
            waitUntil(timeoutMillis = WAIT_MILLIS) {
                onAllNodesWithText(marker).fetchSemanticsNodes().size >= expected
            }
        } catch (failure: ComposeTimeoutException) {
            throw AssertionError("The '$id' item does not show '$marker'", failure)
        }
    }

    private fun ComposeUiTest.sidebarShown(id: String): Boolean =
        onAllNodesWithTag("sidebar-$id").fetchSemanticsNodes().isNotEmpty()

    private companion object {
        /** Each sidebar item's id with a text that only its screen shows. */
        val RECEIVING_SCREENS = listOf(
            "overview" to READY_TEXT,
            "pair" to "Add sending device",
            "backup" to "Choose folder",
            "schedule" to "Sync schedule",
            "internet" to "Set up",
            "settings" to "Reset MediaSync",
            "diagnostics" to "Share log",
        )
        val SENDING_SCREENS = listOf(
            Triple("overview", SENDING_HOME_TEXT, false),
            Triple("folders", "Folders to send", false),
            Triple("waiting", "New photos and videos", false),
            Triple("order", "Sending order", true),
            Triple("pair", "Paste the receiver's link", false),
            Triple("settings", "Reset MediaSync", false),
            Triple("diagnostics", "Share log", false),
        )
        const val READY_TEXT = "Ready to receive"
        const val SENDING_HOME_TEXT = "Not paired yet"
        const val MORE_OPTIONS = "More options"
        const val DONE = "Done"
        const val WAIT_MILLIS = 15_000L
    }
}
