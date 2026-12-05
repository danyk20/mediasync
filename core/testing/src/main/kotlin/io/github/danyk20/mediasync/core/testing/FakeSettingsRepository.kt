/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.core.testing

import io.github.danyk20.mediasync.core.datastore.QuietAlert
import io.github.danyk20.mediasync.core.datastore.SettingsRepository
import io.github.danyk20.mediasync.core.datastore.SetupPrompt
import io.github.danyk20.mediasync.core.model.DeviceRole
import io.github.danyk20.mediasync.core.model.LogSize
import io.github.danyk20.mediasync.core.model.PhotoDetails
import io.github.danyk20.mediasync.core.model.SendRange
import io.github.danyk20.mediasync.core.model.SendingOrder
import io.github.danyk20.mediasync.core.model.SourceSelection
import io.github.danyk20.mediasync.core.model.SyncSchedule
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** In-memory [SettingsRepository] for ViewModel and UI tests. */
@Suppress("TooManyFunctions") // One setter per setting.
class FakeSettingsRepository(
    initialRole: DeviceRole? = null,
    initialSourceSelection: SourceSelection = SourceSelection.Default,
    initialSyncSchedule: SyncSchedule = SyncSchedule.Default,
) : SettingsRepository {
    private val roleState = MutableStateFlow(initialRole)
    private val sourceSelectionState = MutableStateFlow(initialSourceSelection)

    override val role: StateFlow<DeviceRole?> = roleState

    override suspend fun setRole(role: DeviceRole) {
        roleState.value = role
    }

    override suspend fun clearRole() {
        roleState.value = null
    }

    override val sourceSelection: StateFlow<SourceSelection> = sourceSelectionState

    override suspend fun setSourceSelection(selection: SourceSelection) {
        sourceSelectionState.value = selection
    }

    private val syncScheduleState = MutableStateFlow(initialSyncSchedule)

    override val syncSchedule: StateFlow<SyncSchedule> = syncScheduleState

    override suspend fun setSyncSchedule(schedule: SyncSchedule) {
        syncScheduleState.value = schedule
    }

    private val photoDetailsState = MutableStateFlow(PhotoDetails.Default)

    override val photoDetails: StateFlow<PhotoDetails> = photoDetailsState

    override suspend fun setPhotoDetails(details: PhotoDetails) {
        photoDetailsState.value = details
    }

    private val sendRangeState = MutableStateFlow(SendRange.Everything)

    override val sendRange: StateFlow<SendRange> = sendRangeState

    override suspend fun setSendRange(range: SendRange) {
        sendRangeState.value = range
    }

    private val sendingOrderState = MutableStateFlow(SendingOrder.Default)

    override val sendingOrder: StateFlow<SendingOrder> = sendingOrderState

    override suspend fun setSendingOrder(order: SendingOrder) {
        sendingOrderState.value = order
    }

    private val rendezvousUrlState = MutableStateFlow<String?>(null)

    override val rendezvousUrl: StateFlow<String?> = rendezvousUrlState

    override suspend fun setRendezvousUrl(url: String?) {
        rendezvousUrlState.value = url
    }

    private val internetOverMobileDataState = MutableStateFlow(false)

    override val internetOverMobileData: StateFlow<Boolean> = internetOverMobileDataState

    override suspend fun setInternetOverMobileData(allowed: Boolean) {
        internetOverMobileDataState.value = allowed
    }

    private val mobileDataCapState = MutableStateFlow<Long?>(null)

    override val mobileDataCapBytes: StateFlow<Long?> = mobileDataCapState

    override suspend fun setMobileDataCapBytes(bytes: Long?) {
        mobileDataCapState.value = bytes
    }

    private val videosOverRelayState = MutableStateFlow(false)

    override val videosOverRelay: StateFlow<Boolean> = videosOverRelayState

    override suspend fun setVideosOverRelay(allowed: Boolean) {
        videosOverRelayState.value = allowed
    }

    private val simpleFileNamesState = MutableStateFlow(true)

    override val simpleFileNames: StateFlow<Boolean> = simpleFileNamesState

    override suspend fun setSimpleFileNames(on: Boolean) {
        simpleFileNamesState.value = on
    }

    private val backupFolderState = MutableStateFlow<String?>(null)

    override val backupFolder: StateFlow<String?> = backupFolderState

    override suspend fun setBackupFolder(path: String?) {
        backupFolderState.value = path?.takeIf { it.isNotBlank() }
    }

    private val sendAnimationState = MutableStateFlow(true)

    override val sendAnimation: StateFlow<Boolean> = sendAnimationState

    override suspend fun setSendAnimation(on: Boolean) {
        sendAnimationState.value = on
    }

    private val manualSyncOnlyState = MutableStateFlow(false)

    override val manualSyncOnly: StateFlow<Boolean> = manualSyncOnlyState

    override suspend fun setManualSyncOnly(on: Boolean) {
        manualSyncOnlyState.value = on
    }

    private val quietAlertState = MutableStateFlow(true)

    override val quietAlert: StateFlow<Boolean> = quietAlertState

    override suspend fun setQuietAlert(on: Boolean) {
        quietAlertState.value = on
    }

    private val quietAlertDaysState = MutableStateFlow(QuietAlert.DEFAULT_DAYS)

    override val quietAlertDays: StateFlow<Int> = quietAlertDaysState

    override suspend fun setQuietAlertDays(days: Int) {
        quietAlertDaysState.value = QuietAlert.coerce(days)
    }

    private val diagnosticsLogBytesState = MutableStateFlow(LogSize.DEFAULT_BYTES)

    override val diagnosticsLogBytes: StateFlow<Long> = diagnosticsLogBytesState

    override suspend fun setDiagnosticsLogBytes(bytes: Long) {
        diagnosticsLogBytesState.value = LogSize.clamp(bytes)
    }

    private val dismissedPromptsState = MutableStateFlow(emptySet<SetupPrompt>())

    override val dismissedPrompts: StateFlow<Set<SetupPrompt>> = dismissedPromptsState

    override suspend fun dismissPrompt(prompt: SetupPrompt) {
        dismissedPromptsState.value += prompt
    }
}
