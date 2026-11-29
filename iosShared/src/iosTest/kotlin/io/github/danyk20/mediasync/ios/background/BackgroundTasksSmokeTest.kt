/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
@file:OptIn(ExperimentalForeignApi::class)

package io.github.danyk20.mediasync.ios.background

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.cinterop.ExperimentalForeignApi
import platform.BackgroundTasks.BGAppRefreshTaskRequest
import platform.BackgroundTasks.BGProcessingTaskRequest
import platform.Foundation.NSDate

/**
 * Builds the iOS requests and reads their fields. It does not register or submit anything: the test runner has no app
 * with the identifiers in its Info.plist, and iOS would refuse them.
 */
class BackgroundTasksSmokeTest {

    private val earliest = 1_700_000_000_000L
    private val earliestSeconds = 1_700_000_000.0

    private fun unixSeconds(date: NSDate?): Double? =
        date?.let { it.timeIntervalSinceReferenceDate + UNIX_TO_REFERENCE_SECONDS }

    @Test
    fun processingRequestCarriesItsIdentifierTimeAndConditions() {
        val request = assertIs<BGProcessingTaskRequest>(
            backgroundRequest(RequestSpec(RequestKind.PROCESSING, earliest, needsNetwork = true, needsPower = true)),
        )
        assertEquals(PROCESSING_TASK_ID, request.identifier)
        assertEquals(earliestSeconds, unixSeconds(request.earliestBeginDate))
        assertTrue(request.requiresNetworkConnectivity)
        assertTrue(request.requiresExternalPower)
    }

    @Test
    fun processingRequestWithoutPowerDoesNotWaitForIt() {
        val request = assertIs<BGProcessingTaskRequest>(
            backgroundRequest(RequestSpec(RequestKind.PROCESSING, earliest, needsNetwork = true, needsPower = false)),
        )
        assertFalse(request.requiresExternalPower)
    }

    @Test
    fun refreshRequestCarriesItsIdentifierAndTime() {
        val request = assertIs<BGAppRefreshTaskRequest>(
            backgroundRequest(RequestSpec(RequestKind.REFRESH, earliest, needsNetwork = true, needsPower = false)),
        )
        assertEquals(REFRESH_TASK_ID, request.identifier)
        assertEquals(earliestSeconds, unixSeconds(request.earliestBeginDate))
    }
}
