/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios

import io.github.danyk20.mediasync.ios.generated.resources.Res
import io.github.danyk20.mediasync.ios.generated.resources.ios_photos
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_forget_title
import io.github.danyk20.mediasync.ios.generated.resources.ios_waiting_to_send
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString

// Rendering (D4 PR 2): the iPhone app's translated text, filled in the way the screens show it.
class IosTextRenderingTest {
    @Test
    fun aFormattedStringFillsItsPlaceholder() = runTest {
        assertEquals("Forget Ann?", getString(Res.string.ios_settings_forget_title, "Ann"))
    }

    @Test
    fun aPluralPicksTheFormForItsCount() = runTest {
        assertEquals("1 photo", getPluralString(Res.plurals.ios_photos, 1, 1))
        assertEquals("3 photos", getPluralString(Res.plurals.ios_photos, 3, 3))
    }

    @Test
    fun aSentenceWithTwoValuesRendersAsOneSentence() = runTest {
        assertEquals("3 items waiting to send, 2.5 MB.", getString(Res.string.ios_waiting_to_send, "3 items", "2.5 MB"))
    }
}
