/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.model

import io.github.danyk20.mediasync.core.model.PhotoDetails
import io.github.danyk20.mediasync.core.model.SendingOrder
import io.github.danyk20.mediasync.platform.ios.KeyValueStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsModelTest {
    private class FakeSendingPreferences : SendingPreferences {
        override val photoDetails = MutableStateFlow(PhotoDetails.Default)
        override val sendingOrder = MutableStateFlow(SendingOrder.Default)

        override suspend fun setPhotoDetails(details: PhotoDetails) {
            photoDetails.value = details
        }

        override suspend fun setSendingOrder(order: SendingOrder) {
            sendingOrder.value = order
        }

        override val internetOverMobileData = MutableStateFlow(false)

        override suspend fun setInternetOverMobileData(allowed: Boolean) {
            internetOverMobileData.value = allowed
        }
    }

    /** An in-memory store, as NSUserDefaults is on the phone. */
    private class FakeStore : KeyValueStore {
        val longs = mutableMapOf<String, Long>()
        val strings = mutableMapOf<String, String>()

        override fun getLong(key: String): Long? = longs[key]

        override fun putLong(key: String, value: Long) {
            longs[key] = value
        }

        override fun getString(key: String): String? = strings[key]

        override fun putString(key: String, value: String) {
            strings[key] = value
        }

        override fun remove(key: String) {
            longs.remove(key)
            strings.remove(key)
        }
    }

    private fun TestScope.settings(
        sending: SendingPreferences = FakeSendingPreferences(),
        store: KeyValueStore = FakeStore(),
        receiver: Flow<String?> = MutableStateFlow(null),
        forget: suspend () -> Unit = {},
        diagnostics: () -> String = { "" },
    ) = SettingsModel(
        sending = sending,
        prefs = AppPreferences(store),
        scope = backgroundScope,
        receiverName = receiver,
        appVersion = "1.2.3",
        fallbackName = "iPhone-1a2b",
        forget = forget,
        diagnosticsText = diagnostics,
    )

    @Test
    fun theDefaultsAreTheSyncDefaults() = runTest {
        val model = settings()
        runCurrent()
        assertEquals(PhotoDetails.Default, model.photoDetails.value)
        assertEquals(SendingOrder.Default, model.sendingOrder.value)
    }

    @Test
    fun aPhotoDetailsChoiceReachesTheSettings() = runTest {
        val sending = FakeSendingPreferences()
        val model = settings(sending = sending)
        model.setPhotoDetails(PhotoDetails.REMOVE_ALL)
        runCurrent()
        assertEquals(PhotoDetails.REMOVE_ALL, model.photoDetails.value)
        assertEquals(PhotoDetails.REMOVE_ALL, sending.photoDetails.value)
    }

    @Test
    fun aSendingOrderChoiceReachesTheSettings() = runTest {
        val sending = FakeSendingPreferences()
        val model = settings(sending = sending)
        model.setSendingOrder(SendingOrder.OLDEST_FIRST)
        runCurrent()
        assertEquals(SendingOrder.OLDEST_FIRST, model.sendingOrder.value)
        assertEquals(SendingOrder.OLDEST_FIRST, sending.sendingOrder.value)
    }

    @Test
    fun theMobileDataChoiceIsTheSharedSettingAndOffAtFirst() = runTest {
        val sending = FakeSendingPreferences()
        val model = settings(sending = sending)
        runCurrent()
        assertEquals(false, model.internetOverMobileData.value)

        model.setInternetOverMobileData(true)
        runCurrent()
        assertEquals(true, model.internetOverMobileData.value)
        assertEquals(true, sending.internetOverMobileData.value)
    }

    @Test
    fun manualSyncOnlyIsOffAtFirstAndSticksOnceTurnedOn() = runTest {
        val store = FakeStore()
        val model = settings(store = store)
        assertEquals(false, model.manualSyncOnly.value)

        model.setManualSyncOnly(true)
        assertEquals(true, model.manualSyncOnly.value)
        assertEquals(true, settings(store = store).manualSyncOnly.value)
    }

    @Test
    fun turningManualSyncOnlyOnCancelsTheBackgroundRequests() = runTest {
        var cancelled = 0
        val model = SettingsModel(
            sending = FakeSendingPreferences(),
            prefs = AppPreferences(FakeStore()),
            scope = backgroundScope,
            receiverName = MutableStateFlow(null),
            appVersion = "1.2.3",
            fallbackName = "iPhone-1a2b",
            forget = {},
            diagnosticsText = { "" },
            manualSyncOnlyTurnedOn = { cancelled++ },
        )

        model.setManualSyncOnly(false)
        assertEquals(0, cancelled)
        model.setManualSyncOnly(true)
        assertEquals(1, cancelled)
    }

    @Test
    fun theDeviceNameStartsAtTheDefault() = runTest {
        val model = settings()
        assertEquals("iPhone-1a2b", model.deviceName.value)
    }

    @Test
    fun aRenamedDeviceKeepsItsNameOnTheNextStart() = runTest {
        val store = FakeStore()
        settings(store = store).renameDevice("  Kitchen  ")
        assertEquals("Kitchen", settings(store = store).deviceName.value)
    }

    @Test
    fun aBlankNameGoesBackToTheDefault() = runTest {
        val store = FakeStore()
        val model = settings(store = store)
        model.renameDevice("Kitchen")
        model.renameDevice("   ")
        assertEquals("iPhone-1a2b", model.deviceName.value)
        assertEquals("iPhone-1a2b", settings(store = store).deviceName.value)
    }

    @Test
    fun syncOnOpenIsOnUntilTurnedOff() = runTest {
        val store = FakeStore()
        val model = settings(store = store)
        assertTrue(model.syncOnOpen.value)
        model.setSyncOnOpen(false)
        assertFalse(model.syncOnOpen.value)
        assertFalse(settings(store = store).syncOnOpen.value)
    }

    @Test
    fun backgroundSendingWaitsForTheChargerUntilTurnedOff() = runTest {
        val store = FakeStore()
        val model = settings(store = store)
        assertTrue(model.backgroundOnlyWhileCharging.value)
        model.setBackgroundOnlyWhileCharging(false)
        assertFalse(model.backgroundOnlyWhileCharging.value)
        assertFalse(settings(store = store).backgroundOnlyWhileCharging.value)
    }

    @Test
    fun theReceiverNameFollowsThePairing() = runTest {
        val receiver = MutableStateFlow<String?>(null)
        val model = settings(receiver = receiver)
        runCurrent()
        assertEquals(null, model.receiver.value)
        receiver.value = "Desk"
        runCurrent()
        assertEquals("Desk", model.receiver.value)
    }

    @Test
    fun forgettingTheReceiverUnpairsIt() = runTest {
        var forgotten = false
        val model = settings(forget = { forgotten = true })
        model.forgetReceiver()
        runCurrent()
        assertTrue(forgotten)
    }

    @Test
    fun theDiagnosticsAreTheLogText() = runTest {
        val model = settings(diagnostics = { "a line" })
        assertEquals("a line", model.diagnostics())
    }
}
