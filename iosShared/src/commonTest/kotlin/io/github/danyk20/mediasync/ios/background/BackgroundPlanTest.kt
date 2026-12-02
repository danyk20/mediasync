/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.background

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BackgroundPlanTest {

    private val now = 1_000_000_000L

    @Test
    fun `an unpaired iPhone or one without photo access asks for nothing`() {
        assertTrue(BackgroundPlan.nextRequests(BackgroundResult.NOT_PAIRED, now, true).isEmpty())
        assertTrue(BackgroundPlan.nextRequests(BackgroundResult.NO_ACCESS, now, true).isEmpty())
    }

    @Test
    fun `a finished sync asks for the next long run in six hours`() {
        val requests = BackgroundPlan.nextRequests(BackgroundResult.DONE, now, onlyWhileCharging = true)
        assertEquals(
            listOf(
                RequestSpec(RequestKind.PROCESSING, now + 6 * 60 * 60 * 1000L, needsNetwork = true, needsPower = true),
            ),
            requests,
        )
    }

    @Test
    fun `an incomplete sync asks for a long run in an hour and a short refresh in fifteen minutes`() {
        val requests = BackgroundPlan.nextRequests(BackgroundResult.INCOMPLETE, now, onlyWhileCharging = false)
        assertEquals(
            listOf(
                RequestSpec(RequestKind.PROCESSING, now + 60 * 60 * 1000L, needsNetwork = true, needsPower = false),
                RequestSpec(RequestKind.REFRESH, now + 15 * 60 * 1000L, needsNetwork = true, needsPower = false),
            ),
            requests,
        )
    }

    @Test
    fun `a run without Wi-Fi or a failed run asks for one long run in an hour`() {
        for (result in listOf(BackgroundResult.NO_WIFI, BackgroundResult.FAILED)) {
            val requests = BackgroundPlan.nextRequests(result, now, onlyWhileCharging = true)
            assertEquals(
                listOf(
                    RequestSpec(RequestKind.PROCESSING, now + 60 * 60 * 1000L, needsNetwork = true, needsPower = true),
                ),
                requests,
            )
        }
    }

    @Test
    fun `manual sync only asks for no background run whatever the result`() {
        for (result in BackgroundResult.entries) {
            assertTrue(BackgroundPlan.nextRequests(result, now, onlyWhileCharging = false, manualOnly = true).isEmpty())
        }
        assertTrue(BackgroundPlan.afterBackground(now, onlyWhileCharging = false, manualOnly = true).isEmpty())
    }

    @Test
    fun `the refresh never waits for power`() {
        val requests = BackgroundPlan.nextRequests(BackgroundResult.INCOMPLETE, now, onlyWhileCharging = true)
        assertFalse(requests.single { it.kind == RequestKind.REFRESH }.needsPower)
    }
}
