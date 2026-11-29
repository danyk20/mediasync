/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest

class E2eRunTest {
    /** A port that pairs (or refuses) and then runs the given sync steps in order. */
    private class FakePort(private val pairProblem: String?, private val steps: List<E2eStep>) : E2eSyncPort {
        val links = mutableListOf<String>()
        var syncs = 0

        override suspend fun pair(link: String): String? {
            links += link
            return pairProblem
        }

        override suspend fun sync(): E2eStep = steps[syncs++]
    }

    @Test
    fun aReportOfTwoRunsIsOneLineOfJson() {
        val report = E2eReport(true, E2eStep.Done(3, 4096), E2eStep.Done(0, 0), null)
        assertEquals(
            "{\"paired\":true,\"first\":{\"sent\":3,\"bytes\":4096}," +
                "\"second\":{\"sent\":0,\"bytes\":0},\"problem\":null}",
            report.toJson(),
        )
    }

    @Test
    fun aProblemIsEscapedInTheJson() {
        val report = E2eReport(false, null, null, "a \"quoted\" line\\\nnext")
        assertEquals(
            "{\"paired\":false,\"first\":null,\"second\":null,\"problem\":\"a \\\"quoted\\\" line\\\\\\nnext\"}",
            report.toJson(),
        )
    }

    @Test
    fun theSequencePairsThenSyncsTwice() = runTest {
        val port = FakePort(null, listOf(E2eStep.Done(3, 900), E2eStep.Done(0, 0)))
        val report = runEndToEnd(port, "mediasync://pair?v=1")
        assertEquals(listOf("mediasync://pair?v=1"), port.links)
        assertEquals(2, port.syncs)
        assertEquals(E2eReport(true, E2eStep.Done(3, 900), E2eStep.Done(0, 0), null), report)
    }

    @Test
    fun aRefusedPairingSyncsNothing() = runTest {
        val port = FakePort("refused", emptyList())
        val report = runEndToEnd(port, "mediasync://pair?v=1")
        assertEquals(0, port.syncs)
        assertEquals(E2eReport(false, null, null, "refused"), report)
    }

    @Test
    fun aFailedFirstSyncIsReportedAndTheSecondDoesNotRun() = runTest {
        val port = FakePort(null, listOf(E2eStep.Problem("photos unavailable")))
        val report = runEndToEnd(port, "mediasync://pair?v=1")
        assertEquals(1, port.syncs)
        assertEquals(E2eReport(true, null, null, "photos unavailable"), report)
    }
}
