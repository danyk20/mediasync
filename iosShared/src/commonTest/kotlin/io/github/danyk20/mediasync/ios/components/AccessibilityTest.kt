/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.components

import androidx.compose.material3.Text
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.danyk20.mediasync.ios.theme.MediaSyncIosTheme
import kotlin.test.Test

// What VoiceOver reads on the iPhone screens (D4 PR 4): headings, cards and rows as one element, and error notices
// announced when they appear. Each test renders the shared component and checks its semantics tree.
@OptIn(ExperimentalTestApi::class)
class AccessibilityTest {
    @Test
    fun aScreenTitleIsAHeading() = runComposeUiTest {
        setContent {
            MediaSyncIosTheme(dark = false) {
                ScreenScaffold(title = "MediaSync home", onBack = null) { Text("content") }
            }
        }
        onNode(isHeading() and hasText("MediaSync home")).assertExists()
    }

    @Test
    fun aStatusCardIsOneElementWithItsTitleAndBody() = runComposeUiTest {
        setContent {
            MediaSyncIosTheme(dark = false) {
                StatusCard(title = "Sent", body = "All 12 items are on your receiver.", tone = Tone.OK)
            }
        }
        // Merged: one node holds both texts, so VoiceOver reads them together.
        onNode(hasText("Sent") and hasText("All 12 items are on your receiver.")).assertExists()
    }

    @Test
    fun aLabeledRowIsOneElement() = runComposeUiTest {
        setContent {
            MediaSyncIosTheme(dark = false) { LabeledRow(label = "Version", value = "0.21.0") }
        }
        onNode(hasText("Version") and hasText("0.21.0")).assertExists()
    }

    @Test
    fun anErrorNoticeIsAnnouncedPolitely() = runComposeUiTest {
        setContent {
            MediaSyncIosTheme(dark = false) { NoticeBanner("Pairing failed", Tone.ERROR) }
        }
        onNode(hasText("Pairing failed") and liveRegionIs(LiveRegionMode.Polite)).assertExists()
    }

    @Test
    fun aQuietNoticeIsNotAnnounced() = runComposeUiTest {
        setContent {
            MediaSyncIosTheme(dark = false) { NoticeBanner("Copied", Tone.OK) }
        }
        onNode(hasText("Copied") and liveRegionIs(LiveRegionMode.Polite)).assertDoesNotExist()
    }

    @Test
    fun anErrorStatusCardIsAnnouncedPolitely() = runComposeUiTest {
        setContent {
            MediaSyncIosTheme(dark = false) {
                StatusCard(title = "Failed", body = "Try again.", tone = Tone.ERROR)
            }
        }
        onNode(hasText("Failed") and liveRegionIs(LiveRegionMode.Polite)).assertExists()
    }

    private fun liveRegionIs(mode: LiveRegionMode): SemanticsMatcher =
        SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, mode)
}
