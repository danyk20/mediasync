/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.model

import io.github.danyk20.mediasync.platform.ios.PhotoAccess
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class) // Virtual time for the debounce: the test scheduler is marked experimental.
class LibraryChangeSyncTest {

    @Suppress("LongParameterList") // Each condition of the rule has a default: a test names only what it changes.
    private fun ready(
        paired: Boolean = true,
        settingOn: Boolean = true,
        wifiOk: Boolean = true,
        access: PhotoAccess = PhotoAccess.FULL,
        inForeground: Boolean = true,
        manualOnly: Boolean = false,
    ): Boolean = shouldSyncOnLibraryChange(paired, settingOn, wifiOk, access, inForeground, manualOnly)

    @Test
    fun `a change syncs while the app is open and everything allows it`() {
        assertTrue(ready())
    }

    @Test
    fun `manual sync only never syncs on a change`() {
        assertFalse(ready(manualOnly = true))
    }

    @Test
    fun `a change does not sync while the app is in the background`() {
        assertFalse(ready(inForeground = false))
    }

    @Test
    fun `a change does not sync when unpaired or when the setting is off or off Wi-Fi or with no photo access`() {
        assertFalse(ready(paired = false))
        assertFalse(ready(settingOn = false))
        assertFalse(ready(wifiOk = false))
        assertFalse(ready(access = PhotoAccess.DENIED))
    }

    @Test
    fun `limited photo access syncs on a change`() {
        assertTrue(ready(access = PhotoAccess.LIMITED))
    }

    @Test
    fun `a burst of changes starts one sync after the library is quiet`() = runTest {
        val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 10)
        var syncs = 0
        val watch = LibraryChangeSync(changes, backgroundScope, shouldSync = { true }, sync = { syncs++ })
        watch.start()
        runCurrent()
        // Five changes 500 ms apart: the quiet time counts from the last one.
        repeat(5) { index ->
            changes.emit(Unit)
            if (index < 4) advanceTimeBy(500)
        }
        advanceTimeBy(LIBRARY_CHANGE_DEBOUNCE_MILLIS - 1)
        runCurrent()
        assertEquals(0, syncs)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(1, syncs)
    }

    @Test
    fun `a change starts nothing when the rule says no at that time`() = runTest {
        val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 10)
        var syncs = 0
        val watch = LibraryChangeSync(changes, backgroundScope, shouldSync = { false }, sync = { syncs++ })
        watch.start()
        runCurrent()
        changes.emit(Unit)
        advanceTimeBy(LIBRARY_CHANGE_DEBOUNCE_MILLIS + 1)
        runCurrent()
        assertEquals(0, syncs)
    }

    @Test
    fun `after stop a change starts nothing`() = runTest {
        val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 10)
        var syncs = 0
        val watch = LibraryChangeSync(changes, backgroundScope, shouldSync = { true }, sync = { syncs++ })
        watch.start()
        runCurrent()
        watch.stop()
        runCurrent()
        changes.emit(Unit)
        advanceTimeBy(LIBRARY_CHANGE_DEBOUNCE_MILLIS + 1)
        runCurrent()
        assertEquals(0, syncs)
    }
}
