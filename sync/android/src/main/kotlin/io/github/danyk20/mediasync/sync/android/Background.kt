/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.sync.android

import android.content.Context
import android.provider.MediaStore
import androidx.core.content.edit
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.OneTimeWorkRequest
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.github.danyk20.mediasync.core.database.PeerStore
import io.github.danyk20.mediasync.core.datastore.SettingsRepository
import io.github.danyk20.mediasync.core.diagnostics.Area
import io.github.danyk20.mediasync.core.diagnostics.Diagnostics
import io.github.danyk20.mediasync.core.model.DeviceRole
import io.github.danyk20.mediasync.core.model.PhotoDetails
import io.github.danyk20.mediasync.core.model.SendingOrder
import io.github.danyk20.mediasync.core.model.SyncSchedule
import io.github.danyk20.mediasync.core.model.effectiveFor
import io.github.danyk20.mediasync.core.model.nextDue
import io.github.danyk20.mediasync.core.model.previousDue
import java.time.Clock
import java.time.Duration
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The receiving phone's schedule from its settings, kept current for the sessions that tell it. */
@SingleIn(AppScope::class)
@Inject
class SettingsScheduleSource(settings: SettingsRepository, @ApplicationScope scope: CoroutineScope) : ScheduleSource {
    private val schedule = settings.syncSchedule.stateIn(scope, SharingStarted.Eagerly, SyncSchedule.Default)

    override fun current(): SyncSchedule = schedule.value
}

/** The sending phone's *Photo details* from its settings, kept current for the sessions that apply them. */
@SingleIn(AppScope::class)
@Inject
class SettingsPhotoDetailsSource(settings: SettingsRepository, @ApplicationScope scope: CoroutineScope) :
    PhotoDetailsSource {
    private val details = settings.photoDetails.stateIn(scope, SharingStarted.Eagerly, PhotoDetails.Default)

    override fun current(): PhotoDetails = details.value
}

/** The sending phone's sending order from its settings, kept current for the syncs that follow it. */
@SingleIn(AppScope::class)
@Inject
class SettingsSendingOrderSource(settings: SettingsRepository, @ApplicationScope scope: CoroutineScope) :
    SendingOrderSource {
    private val order = settings.sendingOrder.stateIn(scope, SharingStarted.Eagerly, SendingOrder.Default)

    override fun current(): SendingOrder = order.value
}

/** The receiving phone's rendezvous Worker from its settings, told to paired phones in every session (PLAN §8.4). */
@SingleIn(AppScope::class)
@Inject
class SettingsRendezvousSource(settings: SettingsRepository, @ApplicationScope scope: CoroutineScope) :
    RendezvousSource {
    private val url = settings.rendezvousUrl.stateIn(scope, SharingStarted.Eagerly, null)

    override fun current(): String? = url.value
}

/** Whether the sending phone's internet sync may use mobile data, from its settings. */
@SingleIn(AppScope::class)
@Inject
class SettingsMobileDataSource(settings: SettingsRepository, @ApplicationScope scope: CoroutineScope) :
    MobileDataSource {
    private val allowed = settings.internetOverMobileData.stateIn(scope, SharingStarted.Eagerly, false)
    private val cap = settings.mobileDataCapBytes.stateIn(scope, SharingStarted.Eagerly, null)

    override fun allowed(): Boolean = allowed.value

    override fun capBytes(): Long? = cap.value
}

/** Whether the sending phone sends videos through the relay too, from its settings. */
@SingleIn(AppScope::class)
@Inject
class SettingsRelayVideosSource(settings: SettingsRepository, @ApplicationScope scope: CoroutineScope) :
    RelayVideosSource {
    private val allowed = settings.videosOverRelay.stateIn(scope, SharingStarted.Eagerly, false)

    override fun allowed(): Boolean = allowed.value
}

/** The settings the sync runtime follows as they change. */
@ContributesTo(AppScope::class)
@BindingContainer
interface SettingsSourcesModule {
    @Binds
    val SettingsScheduleSource.bindScheduleSource: ScheduleSource

    @Binds
    val SettingsPhotoDetailsSource.bindPhotoDetailsSource: PhotoDetailsSource

    @Binds
    val SettingsSendingOrderSource.bindSendingOrderSource: SendingOrderSource

    @Binds
    val SettingsRendezvousSource.bindRendezvousSource: RendezvousSource

    @Binds
    val SettingsMobileDataSource.bindMobileDataSource: MobileDataSource

    @Binds
    val SettingsRelayVideosSource.bindRelayVideosSource: RelayVideosSource
}

/** What runs in the background for one role, and when. `null` schedule: nothing runs. */
internal data class BackgroundPlan(val role: DeviceRole, val schedule: SyncSchedule)

/** The worker of [role]'s background job. */
private fun workerOf(role: DeviceRole): Class<out ListenableWorker> = when (role) {
    DeviceRole.PRODUCER -> ScheduledSyncWorker::class.java
    DeviceRole.CONSUMER -> ReceiveWindowWorker::class.java
}

/**
 * Remembers the latest due time each role has handled. A due time missed while the phone wasn't charging
 * therefore still runs at the next charge, even if the app is opened (and everything rescheduled) in between.
 */
@SingleIn(AppScope::class)
@Inject
class ScheduleState(context: Context) {
    private val preferences = context.getSharedPreferences("sync_schedule_state", Context.MODE_PRIVATE)

    fun lastHandledDue(role: DeviceRole): Long? = preferences.getLong(key(role), NONE).takeIf { it != NONE }

    /** Only ever moves forward. */
    fun markHandled(role: DeviceRole, dueMillis: Long) {
        if (dueMillis > (lastHandledDue(role) ?: Long.MIN_VALUE)) preferences.edit { putLong(key(role), dueMillis) }
    }

    private fun key(role: DeviceRole) = "last_handled_due_${role.name}"

    private companion object {
        const val NONE = Long.MIN_VALUE
    }
}

/**
 * Keeps one background job per role in WorkManager, following the sync schedule (docs/PLAN.md §10.1, §10.2):
 *
 * - A sending phone syncs at each due time while charging. One that isn't charging then syncs at its next
 *   charge. Starts are spread over a few minutes so phones don't all connect at once.
 * - A receiving phone opens a receive window a few minutes before each due time while charging.
 * - *Whenever charging*: a sending phone syncs when it's charging and has new photos; a receiving phone
 *   listens while it's charging. *Manual*: nothing runs in the background.
 *
 * A finished run queues the next one behind itself, so changing the schedule never cancels a transfer. A run waiting
 * to try again keeps its wait when Android starts the app for it, unless the schedule changed meanwhile.
 */
@SingleIn(AppScope::class)
@Inject
class SyncScheduler(
    private val workManager: WorkManager,
    private val settings: SettingsRepository,
    private val peers: PeerStore,
    private val state: ScheduleState,
    private val history: SyncHistory,
    private val clock: Clock,
    @ApplicationScope private val scope: CoroutineScope,
) {
    /**
     * Follows the role and the schedule while the app runs, and checks for quiet senders once a day (see
     * [QuietSendersWorker]). Call once, at start-up.
     */
    fun start() {
        scope.launch { plans().distinctUntilChanged().collect { apply(it) } }
        workManager.enqueueUniquePeriodicWork(
            QUIET_SENDERS,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<QuietSendersWorker>(1, TimeUnit.DAYS).addTag(TAG).build(),
        )
    }

    /**
     * Receiving outside a receive window, with MediaSync open on screen or during *Turbo receive*, runs as foreground
     * work too, so it carries on when the screen goes off or the user switches apps (docs/PLAN.md §7, §10.2). Call
     * once, at start-up, with the receiver's state.
     */
    fun followReceiving(states: Flow<ReceiverState>) {
        scope.launch {
            states.map { it.sessions > 0 || it.directLinkOpen }
                .distinctUntilChanged()
                .collect { busy -> if (busy) receiveNow() }
        }
    }

    /** Receives now, in the foreground until a quiet minute: while busy, and when woken (docs/PLAN.md §10.4). */
    fun receiveNow() {
        val request = OneTimeWorkRequest.Builder(ReceiveNowWorker::class.java)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .addTag(TAG)
            .build()
        workManager.enqueueUniqueWork(RECEIVE_NOW, ExistingWorkPolicy.KEEP, request)
    }

    /**
     * Sends now as a foreground job that carries on when the user leaves the app (docs/PLAN.md §10.2). With
     * [turbo], over a direct link (§8.3).
     */
    fun syncNow(turbo: Boolean = false) {
        val request = OneTimeWorkRequest.Builder(SyncNowWorker::class.java)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setInputData(Data.Builder().putBoolean(SyncNowWorker.TURBO, turbo).build())
            .addTag(TAG)
            .build()
        workManager.enqueueUniqueWork(SYNC_NOW, ExistingWorkPolicy.KEEP, request)
        Diagnostics.log(Area.SCHEDULE, if (turbo) "Turbo transfer requested" else "Sync now requested")
    }

    /**
     * The sending phone's latest due time that should have synced by now but didn't (docs/PLAN.md §10.3), or
     * `null`. A due time counts as missed an hour after it, as background jobs may start up to ~31 minutes late,
     * and no longer once any sync, e.g. *Sync now*, got through after it.
     */
    fun missedSync(schedule: SyncSchedule): ZonedDateTime? {
        val now = ZonedDateTime.now(clock)
        val previous = schedule.previousDue(now) ?: return null
        val handled = state.lastHandledDue(DeviceRole.PRODUCER) ?: return null
        val since = maxOf(handled, history.record.value.lastSyncMillis ?: 0)
        val late = previous.toInstant().toEpochMilli() > since && Duration.between(previous, now) > MISSED_AFTER
        return previous.takeIf { late }
    }

    /** The due time a run starting now serves, or `null` for *whenever charging*. */
    fun servedDue(role: DeviceRole, schedule: SyncSchedule): ZonedDateTime? {
        if (schedule !is SyncSchedule.Timed) return null
        val now = ZonedDateTime.now(clock)
        val next = schedule.nextDue(now)
        // A receive window opens a little early: it serves the due time just ahead.
        return if (next != null && Duration.between(now, next) <= leadOf(role)) next else schedule.previousDue(now)
    }

    /**
     * Called by a run that did its job: [due] won't run again, and the next run is queued behind this one. A run on
     * the charger ([runWhilePluggedIn]) that was unplugged passes no [due]: it's still to do, at the next charge.
     */
    suspend fun finished(role: DeviceRole, due: ZonedDateTime?) {
        due?.let { state.markHandled(role, it.toInstant().toEpochMilli()) }
        val plan = plans().first() ?: return
        if (plan.role != role || plan.schedule == SyncSchedule.Manual) return
        val delay = delayOf(plan)
        workManager.enqueueUniqueWork(nameOf(role), ExistingWorkPolicy.APPEND_OR_REPLACE, request(plan, delay))
        Diagnostics.log(Area.SCHEDULE, "Done with ${due ?: "this charge"}; next ${describe(plan, delay)}")
    }

    /** The current plan: the producer follows its consumer's schedule, the consumer its own. */
    internal fun plans(): Flow<BackgroundPlan?> = combine(
        settings.role,
        settings.syncSchedule,
        settings.manualSyncOnly,
        peers.observeConsumer(),
    ) { role, own, manualOnly, consumer ->
        when (role) {
            DeviceRole.PRODUCER ->
                consumer?.let { BackgroundPlan(DeviceRole.PRODUCER, it.schedule.effectiveFor(manualOnly)) }

            DeviceRole.CONSUMER -> BackgroundPlan(DeviceRole.CONSUMER, own)

            null -> null
        }
    }

    internal suspend fun apply(plan: BackgroundPlan?) {
        DeviceRole.entries.filter { it != plan?.role }.forEach { workManager.cancelUniqueWork(nameOf(it)) }
        if (plan == null) {
            Diagnostics.log(Area.SCHEDULE, "Nothing runs in the background: no role, or not paired")
            return
        }
        if (plan.schedule == SyncSchedule.Manual) {
            workManager.cancelUniqueWork(nameOf(plan.role))
            Diagnostics.log(Area.SCHEDULE, "Nothing runs in the background: ${plan.role.name.lowercase()}, manual")
            return
        }
        val stays = when {
            // It queues the next run itself when it ends, with the schedule as it is then.
            isRunning(plan.role) -> "is in progress; it queues the next"

            // Android starts the app for each try, and a try without Wi-Fi ends at once. Replaced then, the run would
            // start over at the first wait, and run once more right away.
            retryWaiting(plan) -> "waits to try again; it stays"

            else -> null
        }
        if (stays != null) {
            Diagnostics.log(Area.SCHEDULE, "A ${plan.role.name.lowercase()} run $stays")
            return
        }
        val delay = delayOf(plan)
        workManager.enqueueUniqueWork(nameOf(plan.role), ExistingWorkPolicy.REPLACE, request(plan, delay))
        Diagnostics.log(Area.SCHEDULE, "Next ${describe(plan, delay)}")
    }

    private fun describe(plan: BackgroundPlan, delay: Duration): String =
        "${plan.role.name.lowercase()} run (${plan.schedule.encode()}) in ${duration(delay)}, while charging"

    private suspend fun isRunning(role: DeviceRole) =
        workManager.getWorkInfosForUniqueWorkFlow(nameOf(role)).first().any { it.state == WorkInfo.State.RUNNING }

    /** [plan]'s run tried, and waits to try again (WorkManager's growing wait). */
    private suspend fun retryWaiting(plan: BackgroundPlan) =
        workManager.getWorkInfosForUniqueWorkFlow(nameOf(plan.role)).first().any { run ->
            run.state == WorkInfo.State.ENQUEUED && run.runAttemptCount > 0 && planTagOf(plan) in run.tags
        }

    private fun request(plan: BackgroundPlan, delay: Duration = delayOf(plan)): OneTimeWorkRequest =
        OneTimeWorkRequest.Builder(workerOf(plan.role))
            .setInitialDelay(delay.toMillis(), TimeUnit.MILLISECONDS)
            .setConstraints(constraintsOf(plan))
            // Unreachable consumer (its receive window may start late, see receiveWindowDone), or no Wi-Fi:
            // try again while charging (docs/PLAN.md §10.1).
            .setBackoffCriteria(BackoffPolicy.LINEAR, RETRY_INTERVAL.toMillis(), TimeUnit.MILLISECONDS)
            .addTag(TAG)
            .addTag(planTagOf(plan))
            .build()

    /**
     * Runs [role]'s background job again now, on the charger, without WorkManager's charging constraint
     * (docs/PLAN.md §10.1). With the battery held below full, WorkManager stops a job it doesn't count as charging
     * at once, and Android's job scheduler, which does count it, starts it again: many times a second.
     */
    suspend fun runWhilePluggedIn(role: DeviceRole) {
        val constraints = Constraints.Builder().setRequiresStorageNotLow(role == DeviceRole.CONSUMER).build()
        val plan = plans().first()?.takeIf { it.role == role }
        val request = OneTimeWorkRequest.Builder(workerOf(role))
            .setConstraints(constraints)
            .setInputData(Data.Builder().putBoolean(PLUGGED_IN, true).build())
            .setBackoffCriteria(BackoffPolicy.LINEAR, RETRY_INTERVAL.toMillis(), TimeUnit.MILLISECONDS)
            .addTag(TAG)
            .apply { plan?.let { addTag(planTagOf(it)) } }
            .build()
        workManager.enqueueUniqueWork(nameOf(role), ExistingWorkPolicy.REPLACE, request)
        Diagnostics.log(
            Area.SCHEDULE,
            "Plugged in, battery held below full: the ${role.name.lowercase()} run goes ahead",
        )
    }

    private fun delayOf(plan: BackgroundPlan): Duration {
        val schedule = plan.schedule as? SyncSchedule.Timed ?: return Duration.ZERO
        val now = ZonedDateTime.now(clock)
        val previous = schedule.previousDue(now)?.toInstant()?.toEpochMilli()
        // First schedule on this phone: the current period counts as done, the first run is the next due time.
        val handled = state.lastHandledDue(plan.role) ?: previous?.also { state.markHandled(plan.role, it) }
        if (previous != null && handled != null && previous > handled) return Duration.ZERO // Missed: catch up.
        val next = schedule.nextDue(now) ?: return Duration.ZERO
        val stagger = when (plan.role) {
            DeviceRole.PRODUCER -> Duration.ofSeconds(Random.nextLong(STAGGER_SECONDS))
            DeviceRole.CONSUMER -> Duration.ZERO
        }
        return Duration.between(now, next).minus(leadOf(plan.role)).plus(stagger).coerceAtLeast(Duration.ZERO)
    }

    private fun constraintsOf(plan: BackgroundPlan): Constraints = Constraints.Builder()
        // No network constraint: Android only counts Wi-Fi with verified internet as a network, and phones on
        // a Wi-Fi without internet still reach each other. The workers check for a local network themselves.
        .setRequiresCharging(true)
        .apply {
            if (plan.role == DeviceRole.CONSUMER) setRequiresStorageNotLow(true)
            if (plan.role == DeviceRole.PRODUCER && plan.schedule == SyncSchedule.WhileCharging) {
                addContentUriTrigger(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true)
                addContentUriTrigger(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true)
            }
        }
        .build()

    companion object {
        const val TAG = "mediasync-background"

        fun nameOf(role: DeviceRole) = when (role) {
            DeviceRole.PRODUCER -> "scheduled-sync"
            DeviceRole.CONSUMER -> "receive-window"
        }

        /** Which plan a run was queued for: a run waiting to try again stays only while that's still the plan. */
        internal fun planTagOf(plan: BackgroundPlan) = "mediasync-plan:${plan.role.name}:${plan.schedule.encode()}"

        /** How long before a due time a receive window opens. */
        fun leadOf(role: DeviceRole): Duration =
            if (role == DeviceRole.CONSUMER) Duration.ofMinutes(WINDOW_LEAD_MINUTES) else Duration.ZERO

        val RETRY_INTERVAL: Duration = Duration.ofMinutes(15)

        /** Input: a run on the charger, without WorkManager's charging constraint ([runWhilePluggedIn]). */
        const val PLUGGED_IN = "plugged-in"
        private val MISSED_AFTER: Duration = Duration.ofHours(1)
        private const val SYNC_NOW = "sync-now"
        private const val RECEIVE_NOW = "receive-now"
        private const val QUIET_SENDERS = "quiet-senders"

        /** Every background job MediaSync has, for diagnostics. */
        val WORK_NAMES = listOf(
            nameOf(DeviceRole.PRODUCER),
            nameOf(DeviceRole.CONSUMER),
            SYNC_NOW,
            RECEIVE_NOW,
            QUIET_SENDERS,
        )
        private const val WINDOW_LEAD_MINUTES = 5L
        private const val STAGGER_SECONDS = 180L
    }
}
