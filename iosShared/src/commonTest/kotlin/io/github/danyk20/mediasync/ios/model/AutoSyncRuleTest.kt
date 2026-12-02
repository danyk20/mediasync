/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.model

import io.github.danyk20.mediasync.platform.ios.PhotoAccess
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AutoSyncRuleTest {

    @Suppress("LongParameterList") // Each condition of the rule has a default: a test names only what it changes.
    private fun ready(
        paired: Boolean = true,
        settingOn: Boolean = true,
        wifiOk: Boolean = true,
        access: PhotoAccess = PhotoAccess.FULL,
        lastStartMillis: Long? = null,
        nowMillis: Long = 1_000_000L,
        manualOnly: Boolean = false,
    ): Boolean = shouldSyncOnForeground(paired, settingOn, wifiOk, access, lastStartMillis, nowMillis, manualOnly)

    @Test
    fun `syncs when everything allows it`() {
        assertTrue(ready())
    }

    @Test
    fun `limited photo access still syncs`() {
        assertTrue(ready(access = PhotoAccess.LIMITED))
    }

    @Test
    fun `does not sync unpaired`() {
        assertFalse(ready(paired = false))
    }

    @Test
    fun `does not sync when the setting is off`() {
        assertFalse(ready(settingOn = false))
    }

    @Test
    fun `does not sync off Wi-Fi`() {
        assertFalse(ready(wifiOk = false))
    }

    @Test
    fun `does not sync without photo access`() {
        assertFalse(ready(access = PhotoAccess.DENIED))
        assertFalse(ready(access = PhotoAccess.NOT_DETERMINED))
    }

    @Test
    fun `manual sync only never syncs when the app opens`() {
        assertFalse(ready(manualOnly = true))
    }

    @Test
    fun `waits a minute after the last start`() {
        val last = 1_000_000L
        assertFalse(ready(lastStartMillis = last, nowMillis = last + FOREGROUND_SYNC_DEBOUNCE_MILLIS - 1))
        assertTrue(ready(lastStartMillis = last, nowMillis = last + FOREGROUND_SYNC_DEBOUNCE_MILLIS))
    }
}
