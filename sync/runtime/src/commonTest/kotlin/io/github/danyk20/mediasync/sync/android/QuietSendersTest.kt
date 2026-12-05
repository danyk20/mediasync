/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.sync.android

import io.github.danyk20.mediasync.core.model.DeviceId
import io.github.danyk20.mediasync.core.model.DeviceRole
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class QuietSendersTest {

    private val now = 1_000_000_000_000L
    private val day = 86_400_000L
    private val sender = DeviceId("aa".repeat(32))
    private val other = DeviceId("bb".repeat(32))

    private fun producer(
        id: DeviceId = sender,
        name: String = "Pixel",
        pairedAtMillis: Long = 0L,
        lastSeenMillis: Long? = null,
    ) = Peer(id, name, DeviceRole.PRODUCER, pairedAtMillis, null, lastSeenMillis)

    private fun quiet(peers: List<Peer>, days: Int = 7, alerted: Map<DeviceId, Long> = emptyMap(), since: Long = 0L) =
        quietSenders(peers, now, days, alerted, since)

    @Test
    fun aSenderSyncedLessThanTheChosenDaysAgoIsNotQuiet() {
        quiet(listOf(producer(lastSeenMillis = now - 6 * day))).shouldBeEmpty()
    }

    @Test
    fun aSenderSyncedExactlyTheChosenDaysAgoIsQuiet() {
        quiet(listOf(producer(lastSeenMillis = now - 7 * day))) shouldBe
            listOf(QuietSender(sender, "Pixel", now - 7 * day))
    }

    @Test
    fun aSenderThatNeverSyncedCountsFromTheFirstCheckWhenThatIsLater() {
        val since = now - 7 * day

        quiet(listOf(producer(pairedAtMillis = 0L)), since = since) shouldBe
            listOf(QuietSender(sender, "Pixel", since))
    }

    @Test
    fun aSenderPairedBeforeTheCheckDoesNotAlertBeforeTheCheckHasRunForTheChosenDays() {
        val since = now - 3 * day

        quiet(listOf(producer(pairedAtMillis = 0L)), since = since).shouldBeEmpty()
    }

    @Test
    fun aSenderPairedAfterTheCheckCountsFromItsPairing() {
        val since = now - 30 * day

        quiet(listOf(producer(pairedAtMillis = now - 2 * day)), since = since).shouldBeEmpty()
    }

    @Test
    fun aSenderAlreadyAlertedAboutThisQuietSpellIsNotListedAgain() {
        val lastSeen = now - 8 * day

        quiet(listOf(producer(lastSeenMillis = lastSeen)), alerted = mapOf(sender to lastSeen)).shouldBeEmpty()
    }

    @Test
    fun aNewSyncRearmsTheAlertForTheNextQuietSpell() {
        val oldSync = now - 20 * day
        val newSync = now - 8 * day

        quiet(listOf(producer(lastSeenMillis = newSync)), alerted = mapOf(sender to oldSync)) shouldBe
            listOf(QuietSender(sender, "Pixel", newSync))
    }

    @Test
    fun severalQuietSendersAreListedAndTheConsumerIsNot() {
        val consumer = Peer(other, "Tablet", DeviceRole.CONSUMER, 0L, null, now - 30 * day)
        val recent = producer(id = DeviceId("cc".repeat(32)), name = "Recent", lastSeenMillis = now - day)

        quiet(listOf(producer(lastSeenMillis = now - 9 * day), consumer, recent)) shouldBe
            listOf(QuietSender(sender, "Pixel", now - 9 * day))
    }

    @Test
    fun theChosenDaysDecideWhenASenderIsQuiet() {
        val peers = listOf(producer(lastSeenMillis = now - 5 * day))

        quiet(peers, days = 3) shouldBe listOf(QuietSender(sender, "Pixel", now - 5 * day))
        quiet(peers, days = 7).shouldBeEmpty()
        quiet(peers, days = 14).shouldBeEmpty()
    }
}
