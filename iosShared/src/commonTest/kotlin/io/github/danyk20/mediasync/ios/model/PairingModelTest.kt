/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.model

import io.github.danyk20.mediasync.core.model.DeviceId
import io.github.danyk20.mediasync.sync.android.PairingResult
import io.github.danyk20.mediasync.sync.android.SyncFailure
import io.github.danyk20.mediasync.sync.engine.PairingDecision
import io.github.danyk20.mediasync.sync.engine.PairingLink
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okio.ByteString.Companion.toByteString

@OptIn(ExperimentalCoroutinesApi::class)
class PairingModelTest {
    private val link = PairingLink(
        consumer = DeviceId.of(ByteArray(32) { 7 }),
        token = ByteArray(16) { it.toByte() }.toByteString(),
        addresses = listOf("192.168.1.20:47420"),
        consumerName = "Desk",
    )

    private class FakePairer : Pairer {
        val asked = mutableListOf<PairingLink>()
        val answer = CompletableDeferred<PairingResult>()

        override suspend fun pair(link: PairingLink): PairingResult {
            asked += link
            return answer.await()
        }
    }

    private class FakeLinks : LinkSource {
        private val waiting = MutableStateFlow<String?>(null)
        var taken = 0

        override val opened: StateFlow<String?> = waiting.asStateFlow()

        override fun take() {
            taken++
            waiting.value = null
        }

        fun offer(text: String) {
            waiting.value = text
        }
    }

    @Test
    fun textThatIsNotALinkIsRefused() = runTest {
        val model = PairingModel(FakePairer(), backgroundScope, FakeLinks())
        model.submit("hello")
        assertEquals(PairingUi.Idle(notAPairingCode = true), model.ui.value)
    }

    @Test
    fun aPastedLinkAsksForConfirmation() = runTest {
        val model = PairingModel(FakePairer(), backgroundScope, FakeLinks())
        model.submit("  $link  ")
        assertEquals(PairingUi.Confirm(link), model.ui.value)
    }

    @Test
    fun confirmingPairsAndShowsTheReceiver() = runTest {
        val pairer = FakePairer()
        val model = PairingModel(pairer, backgroundScope, FakeLinks())
        model.submit(link.toString())
        model.confirm()
        runCurrent()
        assertEquals(PairingUi.Pairing("Desk"), model.ui.value)

        pairer.answer.complete(PairingResult.Paired("Desk"))
        runCurrent()
        assertEquals(PairingUi.Paired("Desk"), model.ui.value)
        assertEquals(listOf(link), pairer.asked)
    }

    @Test
    fun refusalsAndFailuresShowTheirProblem() = runTest {
        val cases = listOf(
            PairingResult.Refused(PairingDecision.DECLINED) to PairingProblem.DECLINED,
            PairingResult.Refused(PairingDecision.INVALID_TOKEN) to PairingProblem.EXPIRED,
            PairingResult.Refused(PairingDecision.TIMED_OUT) to PairingProblem.NO_ANSWER,
            PairingResult.Failed(SyncFailure.UNREACHABLE) to PairingProblem.UNREACHABLE,
            PairingResult.Failed(SyncFailure.CONNECTION_LOST) to PairingProblem.CONNECTION_LOST,
            PairingResult.Failed(SyncFailure.INCOMPATIBLE) to PairingProblem.INCOMPATIBLE,
        )
        for ((result, problem) in cases) {
            val pairer = FakePairer()
            val model = PairingModel(pairer, backgroundScope, FakeLinks())
            model.submit(link.toString())
            model.confirm()
            pairer.answer.complete(result)
            runCurrent()
            assertEquals(PairingUi.Failed(problem), model.ui.value, "for $result")
        }
    }

    @Test
    fun retryStartsOverAfterAFailure() = runTest {
        val pairer = FakePairer()
        val model = PairingModel(pairer, backgroundScope, FakeLinks())
        model.submit(link.toString())
        model.confirm()
        pairer.answer.complete(PairingResult.Refused(PairingDecision.DECLINED))
        runCurrent()
        model.retry()
        assertEquals(PairingUi.Idle(), model.ui.value)
    }

    @Test
    fun cancelDropsTheLinkBeforeAnyPairing() = runTest {
        val pairer = FakePairer()
        val model = PairingModel(pairer, backgroundScope, FakeLinks())
        model.submit(link.toString())
        model.cancel()
        model.confirm()
        runCurrent()
        assertEquals(PairingUi.Idle(), model.ui.value)
        assertEquals(emptyList(), pairer.asked)
    }

    @Test
    fun aLinkOpenedFromOutsideAsksForConfirmationAndIsTakenOnce() = runTest {
        val links = FakeLinks()
        val model = PairingModel(FakePairer(), backgroundScope, links)
        links.offer(link.toString())
        runCurrent()
        assertEquals(PairingUi.Confirm(link), model.ui.value)
        assertEquals(1, links.taken)
    }
}
