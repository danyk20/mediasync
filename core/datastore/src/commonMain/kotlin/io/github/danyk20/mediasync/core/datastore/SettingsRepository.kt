/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.core.datastore

import io.github.danyk20.mediasync.core.model.DeviceRole
import io.github.danyk20.mediasync.core.model.LogSize
import io.github.danyk20.mediasync.core.model.PhotoDetails
import io.github.danyk20.mediasync.core.model.SendRange
import io.github.danyk20.mediasync.core.model.SendingOrder
import io.github.danyk20.mediasync.core.model.SourceSelection
import io.github.danyk20.mediasync.core.model.SyncSchedule
import kotlinx.coroutines.flow.Flow

/** Device-level settings that survive app restarts. */
@Suppress("TooManyFunctions") // One setter per setting.
interface SettingsRepository {
    /** This device's role, or `null` until the user has chosen one. */
    val role: Flow<DeviceRole?>

    suspend fun setRole(role: DeviceRole)

    /** Forgets the role: the next start asks again. A computer's *Reset MediaSync* uses it. */
    suspend fun clearRole()

    /** Which folders a sending phone sends; [SourceSelection.Default] until the user chooses. */
    val sourceSelection: Flow<SourceSelection>

    suspend fun setSourceSelection(selection: SourceSelection)

    /** From which days a sending phone sends; [SendRange.Everything] until the user chooses. */
    val sendRange: Flow<SendRange>

    suspend fun setSendRange(range: SendRange)

    /** A receiving phone's sync schedule, which its sending phones follow; [SyncSchedule.Default] until changed. */
    val syncSchedule: Flow<SyncSchedule>

    suspend fun setSyncSchedule(schedule: SyncSchedule)

    /** Which details a sending phone removes before sending (docs/PLAN.md §6.3); [PhotoDetails.Default] at first. */
    val photoDetails: Flow<PhotoDetails>

    suspend fun setPhotoDetails(details: PhotoDetails)

    /** In which order a sending phone sends what's waiting; [SendingOrder.Default] until the user chooses. */
    val sendingOrder: Flow<SendingOrder>

    suspend fun setSendingOrder(order: SendingOrder)

    /** A receiving phone's rendezvous Worker for internet sync (PLAN §8.4); `null` while it has none. */
    val rendezvousUrl: Flow<String?>

    suspend fun setRendezvousUrl(url: String?)

    /** A sending phone: internet sync (PLAN §8.4) also over mobile data, not only over Wi-Fi; off at first. */
    val internetOverMobileData: Flow<Boolean>

    suspend fun setInternetOverMobileData(allowed: Boolean)

    /** A sending phone: how much internet sync may send over mobile data a month; `null`: no limit (at first). */
    val mobileDataCapBytes: Flow<Long?>

    suspend fun setMobileDataCapBytes(bytes: Long?)

    /**
     * A sending phone: videos also go through the relay; off at first, so over the relay they wait for Wi-Fi or a
     * direct connection (PLAN §17, relay saver).
     */
    val videosOverRelay: Flow<Boolean>

    suspend fun setVideosOverRelay(allowed: Boolean)

    /**
     * A receiving phone: a received file whose name has more than one dot keeps only the last, as the Google Photos
     * app doesn't show the others (docs/PLAN.md §9.3.1); on at first.
     */
    val simpleFileNames: Flow<Boolean>

    suspend fun setSimpleFileNames(on: Boolean)

    /**
     * A sending phone: while a sync the user started runs, its home screen folds each photo or video into a paper
     * airplane that flies away as fast as the file goes (docs/PLAN.md §3.3); on at first.
     */
    val sendAnimation: Flow<Boolean>

    suspend fun setSendAnimation(on: Boolean)

    /**
     * A sending device that syncs only when its user asks: it never runs a scheduled or folder-change sync, and
     * ignores the receiving device's schedule. Sync now, Turbo, shares and drops still send; off at first.
     */
    val manualSyncOnly: Flow<Boolean>

    suspend fun setManualSyncOnly(on: Boolean)

    /**
     * How much of the diagnostic log is kept (docs/PLAN.md §11), in bytes: [LogSize.DEFAULT_BYTES] until the user
     * chooses, always within [LogSize.MIN_BYTES] and [LogSize.MAX_BYTES].
     */
    val diagnosticsLogBytes: Flow<Long>

    /** Stores [bytes], brought within what [LogSize] allows. */
    suspend fun setDiagnosticsLogBytes(bytes: Long)

    /**
     * A computer that receives: the folder (an absolute path) the received files are copied into, or `null` until the
     * user chooses one.
     */
    val backupFolder: Flow<String?>

    /** Stores [path]; `null` stops copying. */
    suspend fun setBackupFolder(path: String?)

    /** The setup cards the user answered with *Not now*; they don't come back. */
    val dismissedPrompts: Flow<Set<SetupPrompt>>

    suspend fun dismissPrompt(prompt: SetupPrompt)

    /**
     * A receiving computer or phone: whether it tells the user when a paired sending phone hasn't synced for
     * [quietAlertDays] days; on at first.
     */
    val quietAlert: Flow<Boolean>

    suspend fun setQuietAlert(on: Boolean)

    /** The quiet spell [quietAlert] counts, one of [QuietAlert.DAY_CHOICES]; [QuietAlert.DEFAULT_DAYS] until chosen. */
    val quietAlertDays: Flow<Int>

    suspend fun setQuietAlertDays(days: Int)
}

/** The quiet-sender alert's choices, in days. */
object QuietAlert {
    val DAY_CHOICES = listOf(3, 7, 14)
    const val DEFAULT_DAYS = 7

    /** [days] when it is one of [DAY_CHOICES], else the default. */
    fun coerce(days: Int): Int = days.takeIf { it in DAY_CHOICES } ?: DEFAULT_DAYS
}

/** A home-screen card that asks the user to allow something background syncs need (docs/PLAN.md §10.3). */
enum class SetupPrompt {
    /** Android 13+: show sync progress. */
    NOTIFICATIONS,

    /** Android 12+: set battery use to *Unrestricted*. */
    BATTERY,
}
