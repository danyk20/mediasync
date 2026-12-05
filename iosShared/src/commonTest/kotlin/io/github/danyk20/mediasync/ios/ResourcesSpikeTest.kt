/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios

import io.github.danyk20.mediasync.ios.generated.resources.Res
import io.github.danyk20.mediasync.ios.generated.resources.ios_cancel
import io.github.danyk20.mediasync.ios.generated.resources.ios_items
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString

// Spike (D4 PR 1): proves the iPhone app's Compose resources load in the Kotlin/Native Simulator test.
class ResourcesSpikeTest {
    @Test
    fun cancelLoadsFromTheIosResources() = runTest {
        assertEquals("Cancel", getString(Res.string.ios_cancel))
    }

    @Test
    fun itemsPluralLoadsFromTheIosResources() = runTest {
        assertEquals("1 item", getPluralString(Res.plurals.ios_items, 1, 1))
        assertEquals("3 items", getPluralString(Res.plurals.ios_items, 3, 3))
    }
}
