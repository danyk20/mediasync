/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.model

import io.github.danyk20.mediasync.core.datastore.SettingsRepository
import io.github.danyk20.mediasync.core.model.PhotoDetails
import io.github.danyk20.mediasync.core.model.SendRange
import io.github.danyk20.mediasync.core.model.SendingOrder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The sending settings the sync reads: what is removed before sending, and in which order it goes. */
interface SendingPreferences {
    val photoDetails: Flow<PhotoDetails>

    suspend fun setPhotoDetails(details: PhotoDetails)

    val sendingOrder: Flow<SendingOrder>

    suspend fun setSendingOrder(order: SendingOrder)

    /** Whether internet sync may also use mobile data (the shared setting, off at first). */
    val internetOverMobileData: Flow<Boolean>

    suspend fun setInternetOverMobileData(allowed: Boolean)

    /** From which days a sending phone sends; [SendRange.Everything] until the user chooses. */
    val sendRange: Flow<SendRange>

    suspend fun setSendRange(range: SendRange)
}

/** The sync settings repository as the [SendingPreferences] the settings screen uses: the values the sync reads. */
class RepositorySendingPreferences(private val settings: SettingsRepository) : SendingPreferences {
    override val photoDetails: Flow<PhotoDetails> = settings.photoDetails

    override suspend fun setPhotoDetails(details: PhotoDetails) = settings.setPhotoDetails(details)

    override val sendingOrder: Flow<SendingOrder> = settings.sendingOrder

    override suspend fun setSendingOrder(order: SendingOrder) = settings.setSendingOrder(order)

    override val internetOverMobileData: Flow<Boolean> = settings.internetOverMobileData

    override suspend fun setInternetOverMobileData(allowed: Boolean) = settings.setInternetOverMobileData(allowed)

    override val sendRange: Flow<SendRange> = settings.sendRange

    override suspend fun setSendRange(range: SendRange) = settings.setSendRange(range)
}

/**
 * The settings screen's state and actions. Changes are written to the [sending] settings and the app's own [prefs]; the
 * values shown are kept current in [scope]. The receiving device's name comes from [receiverName]; [forget] unpairs it;
 * [diagnosticsText] gives the diagnostic log.
 */
@Suppress("LongParameterList") // One collaborator each, as the app model hands them over.
class SettingsModel(
    private val sending: SendingPreferences,
    private val prefs: AppPreferences,
    private val scope: CoroutineScope,
    receiverName: Flow<String?>,
    /** The app's version, as the About row shows it. */
    val appVersion: String,
    private val fallbackName: String,
    private val forget: suspend () -> Unit,
    private val diagnosticsText: () -> String,
    /** Runs when manual sync only is turned on, so the background requests already asked for are cancelled. */
    private val manualSyncOnlyTurnedOn: () -> Unit = {},
    /** What is sent from the library: the albums, the screenshot rule and the days. */
    val source: SourceSettings,
) {
    /** What is removed before sending. */
    val photoDetails: StateFlow<PhotoDetails> =
        sending.photoDetails.stateIn(scope, SharingStarted.Eagerly, PhotoDetails.Default)

    /** In which order sending goes. */
    val sendingOrder: StateFlow<SendingOrder> =
        sending.sendingOrder.stateIn(scope, SharingStarted.Eagerly, SendingOrder.Default)

    /** The name of the paired receiving device, or `null` while not paired. */
    val receiver: StateFlow<String?> = receiverName.stateIn(scope, SharingStarted.Eagerly, null)

    private val name = MutableStateFlow(prefs.deviceName ?: fallbackName)

    /** The name this iPhone shows to the receiving device: the user's own, or the default. */
    val deviceName: StateFlow<String> = name.asStateFlow()

    private val syncOn = MutableStateFlow(prefs.syncOnOpen)

    /** Whether a sync starts when the app opens. */
    val syncOnOpen: StateFlow<Boolean> = syncOn.asStateFlow()

    /** Sends the user's choice of photo details. */
    fun setPhotoDetails(details: PhotoDetails) {
        scope.launch { sending.setPhotoDetails(details) }
    }

    /** Sends the user's choice of sending order. */
    fun setSendingOrder(order: SendingOrder) {
        scope.launch { sending.setSendingOrder(order) }
    }

    /** Whether internet sync may also use mobile data. */
    val internetOverMobileData: StateFlow<Boolean> =
        sending.internetOverMobileData.stateIn(scope, SharingStarted.Eagerly, false)

    /** Turns internet sync over mobile data on or off. */
    fun setInternetOverMobileData(allowed: Boolean) {
        scope.launch { sending.setInternetOverMobileData(allowed) }
    }

    /** Names this iPhone as [text] says, trimmed; a blank name goes back to the default. */
    fun renameDevice(text: String) {
        val trimmed = text.trim()
        prefs.deviceName = trimmed.ifEmpty { null }
        name.value = trimmed.ifEmpty { fallbackName }
    }

    /** Turns the sync at app start on or off. */
    fun setSyncOnOpen(on: Boolean) {
        prefs.syncOnOpen = on
        syncOn.value = on
    }

    private val chargingOnly = MutableStateFlow(prefs.backgroundOnlyWhileCharging)

    /** Whether a background sync waits for the charger. */
    val backgroundOnlyWhileCharging: StateFlow<Boolean> = chargingOnly.asStateFlow()

    /** Turns the wait for the charger of a background sync on or off. */
    fun setBackgroundOnlyWhileCharging(on: Boolean) {
        prefs.backgroundOnlyWhileCharging = on
        chargingOnly.value = on
    }

    private val manualOnly = MutableStateFlow(prefs.manualSyncOnly)

    /** Whether this iPhone syncs only when the user asks. */
    val manualSyncOnly: StateFlow<Boolean> = manualOnly.asStateFlow()

    /** Turns manual sync only on or off. On, no background or automatic sync starts from then on. */
    fun setManualSyncOnly(on: Boolean) {
        prefs.manualSyncOnly = on
        manualOnly.value = on
        if (on) manualSyncOnlyTurnedOn()
    }

    /** Forgets the receiving device; the navigator then shows the pairing screen. */
    fun forgetReceiver() {
        scope.launch { forget() }
    }

    /** The diagnostic log's text, to copy. */
    fun diagnostics(): String = diagnosticsText()
}
