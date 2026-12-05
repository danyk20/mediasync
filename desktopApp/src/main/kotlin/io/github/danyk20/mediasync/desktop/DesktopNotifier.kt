/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import io.github.danyk20.mediasync.core.datastore.SettingsRepository
import io.github.danyk20.mediasync.core.model.DeviceId
import io.github.danyk20.mediasync.core.model.DeviceRole
import io.github.danyk20.mediasync.desktop.generated.resources.Res
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_failure_connection_lost
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_failure_incompatible
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_failure_no_media_access
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_failure_not_allowed
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_failure_not_paired
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_failure_turbo_not_set_up
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_failure_turbo_unreachable
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_failure_unreachable
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_notice_failed_title
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_notice_finished_title
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_notice_received
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_notice_sent
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_peer_unknown
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_quiet_text
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_quiet_title
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_relay_high_text
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_relay_high_title
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_relay_nearly_text
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_relay_nearly_title
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_relay_used_up_text
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_relay_used_up_title
import io.github.danyk20.mediasync.feature.diagnostics.NotificationsSetting
import io.github.danyk20.mediasync.sync.android.Peer
import io.github.danyk20.mediasync.sync.android.ProducerState
import io.github.danyk20.mediasync.sync.android.QuietAlertMemory
import io.github.danyk20.mediasync.sync.android.ReceiverState
import io.github.danyk20.mediasync.sync.android.RelayLevel
import io.github.danyk20.mediasync.sync.android.RelayUsage
import io.github.danyk20.mediasync.sync.android.SyncFailure
import io.github.danyk20.mediasync.sync.android.level
import io.github.danyk20.mediasync.sync.android.quietSenders
import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString

/** Something the computer tells its user by a system notification (docs/desktop.md). */
sealed interface DesktopNotice {
    /** A sync sent [count] photos and videos to [receiver]. */
    data class Sent(val count: Int, val receiver: String?) : DesktopNotice

    /** A sync received [count] photos and videos from [sender]. */
    data class Received(val count: Int, val sender: String?) : DesktopNotice

    /** A sync failed for [reason]; [peer] is the other computer's name, if known. */
    data class SyncFailed(val reason: SyncFailure, val peer: String?) : DesktopNotice

    /**
     * The month's relay allowance reached [level] (80 %, 95 % or used up). [periodMillis] is when it starts over, so
     * each level is told once a month.
     */
    data class RelayLow(
        val level: RelayLevel,
        val usedBytes: Long,
        val freeBytes: Long,
        val limitBytes: Long,
        val periodMillis: Long,
    ) : DesktopNotice

    /** The paired computer [name] hasn't synced for [quietDays] days; [days] is the quiet spell the user chose. */
    data class QuietSender(val name: String, val days: Int, val quietDays: Int) : DesktopNotice
}

/** The title and the message of this notice, in the computer's language (the resources of this module). */
suspend fun DesktopNotice.text(): Pair<String, String> = when (this) {
    is DesktopNotice.Sent ->
        getString(Res.string.desktop_notice_finished_title) to
            getPluralString(Res.plurals.desktop_notice_sent, count, count, peerName(receiver))

    is DesktopNotice.Received ->
        getString(Res.string.desktop_notice_finished_title) to
            getPluralString(Res.plurals.desktop_notice_received, count, count, peerName(sender))

    is DesktopNotice.SyncFailed -> getString(Res.string.desktop_notice_failed_title) to failureText(reason, peer)

    is DesktopNotice.RelayLow -> when (level) {
        RelayLevel.NEARLY_USED_UP ->
            getString(Res.string.desktop_relay_nearly_title) to
                getString(Res.string.desktop_relay_nearly_text, gigabytes(limitBytes))

        RelayLevel.USED_UP ->
            getString(Res.string.desktop_relay_used_up_title) to getString(Res.string.desktop_relay_used_up_text)

        else ->
            getString(Res.string.desktop_relay_high_title) to
                getString(Res.string.desktop_relay_high_text, gigabytes(usedBytes), gigabytes(freeBytes))
    }

    is DesktopNotice.QuietSender ->
        getPluralString(Res.plurals.desktop_quiet_title, days, days) to
            getPluralString(Res.plurals.desktop_quiet_text, quietDays, name, quietDays)
}

/** The other computer's name, or "the other device" when it isn't known (the other end may be a phone). */
private suspend fun peerName(name: String?): String = name ?: getString(Res.string.desktop_peer_unknown)

/**
 * The failure message for [reason]. The `when` has no `else`: a new [SyncFailure] doesn't compile until it has a
 * message.
 */
private suspend fun failureText(reason: SyncFailure, peer: String?): String = when (reason) {
    SyncFailure.NOT_PAIRED -> getString(Res.string.desktop_failure_not_paired)
    SyncFailure.UNREACHABLE -> getString(Res.string.desktop_failure_unreachable, peerName(peer))
    SyncFailure.CONNECTION_LOST -> getString(Res.string.desktop_failure_connection_lost, peerName(peer))
    SyncFailure.NOT_ALLOWED -> getString(Res.string.desktop_failure_not_allowed, peerName(peer))
    SyncFailure.INCOMPATIBLE -> getString(Res.string.desktop_failure_incompatible, peerName(peer))
    SyncFailure.TURBO_UNREACHABLE -> getString(Res.string.desktop_failure_turbo_unreachable, peerName(peer))
    SyncFailure.TURBO_NOT_SET_UP -> getString(Res.string.desktop_failure_turbo_not_set_up, peerName(peer))
    SyncFailure.NO_MEDIA_ACCESS -> getString(Res.string.desktop_failure_no_media_access)
}

private fun gigabytes(bytes: Long): String = (bytes / BYTES_PER_GB).toString()

private const val BYTES_PER_GB = 1_000_000_000L
private const val DAY_MILLIS = 86_400_000L

/** The relay level told last, and the month (its reset time in millis) it was told for. */
data class RelayTold(val periodMillis: Long, val level: RelayLevel)

/** Keeps [RelayTold] across restarts, so a restart doesn't tell the same level again. */
interface RelayAlertMemory {
    fun read(): RelayTold

    fun write(told: RelayTold)
}

/** [RelayAlertMemory] in [file] of the data folder. Unreadable or unwritable, it forgets, and may tell again. */
class FileRelayAlertMemory(private val file: Path) : RelayAlertMemory {
    override fun read(): RelayTold = runCatching {
        if (!Files.isRegularFile(file)) return@runCatching NOTHING_TOLD
        val properties = Properties().apply { Files.newBufferedReader(file).use(::load) }
        RelayTold(
            periodMillis = properties.getProperty(PERIOD)?.toLongOrNull() ?: -1,
            level = properties.getProperty(LEVEL)?.let { name -> RelayLevel.entries.firstOrNull { it.name == name } }
                ?: RelayLevel.FINE,
        )
    }.getOrDefault(NOTHING_TOLD)

    override fun write(told: RelayTold) {
        runCatching {
            Files.createDirectories(file.parent)
            val properties = Properties().apply {
                setProperty(PERIOD, told.periodMillis.toString())
                setProperty(LEVEL, told.level.name)
            }
            Files.newBufferedWriter(file).use { properties.store(it, null) }
        }
    }

    private companion object {
        val NOTHING_TOLD = RelayTold(-1, RelayLevel.FINE)
        const val PERIOD = "period_millis"
        const val LEVEL = "level"
    }
}

/**
 * The quiet-sender alert's memory, in [file] of the data folder. Unreadable or unwritable, it forgets, and may tell
 * again.
 */
class FileQuietAlertMemory(private val file: Path) : QuietAlertMemory {
    override fun since(): Long? = load().getProperty(SINCE)?.toLongOrNull()

    override fun setSince(atMillis: Long) = update { setProperty(SINCE, atMillis.toString()) }

    override fun read(): Map<DeviceId, Long> {
        val properties = load()
        return properties.stringPropertyNames().filter { it.startsWith(TOLD) }.mapNotNull { key ->
            val id = runCatching { DeviceId(key.removePrefix(TOLD)) }.getOrNull() ?: return@mapNotNull null
            properties.getProperty(key)?.toLongOrNull()?.let { id to it }
        }.toMap()
    }

    override fun write(id: DeviceId, lastSyncMillis: Long) =
        update { setProperty(TOLD + id.hex, lastSyncMillis.toString()) }

    private fun load(): Properties = runCatching {
        Properties().apply { if (Files.isRegularFile(file)) Files.newBufferedReader(file).use(::load) }
    }.getOrDefault(Properties())

    private fun update(change: Properties.() -> Unit) {
        runCatching {
            val properties = load().apply(change)
            Files.createDirectories(file.parent)
            Files.newBufferedWriter(file).use { properties.store(it, null) }
        }
    }

    private companion object {
        const val SINCE = "since_millis"
        const val TOLD = "told."
    }
}

/**
 * The quiet senders of a receiving computer (see [quietSenders]), for the user to be told of once each quiet spell.
 * Nothing while this computer sends, or while the alert is off in *Settings*. The first check starts the count for
 * computers paired before it. A computer is remembered as told only once its notice is emitted, with notifications on.
 */
class QuietSenderAlerts(
    /** The quiet spell in days, while the alert applies; see [quietDaysIfAlerting]. */
    private val daysIfAlerting: suspend () -> Int?,
    private val peers: suspend () -> List<Peer>,
    private val memory: QuietAlertMemory,
    private val enabled: () -> Boolean,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** The notices to show now. */
    suspend fun check(): List<DesktopNotice.QuietSender> {
        val days = daysIfAlerting() ?: return emptyList()
        val nowMillis = now()
        val since = memory.since() ?: nowMillis.also(memory::setSince)
        return quietSenders(peers(), nowMillis, days, memory.read(), since).mapNotNull { sender ->
            if (!enabled()) return@mapNotNull null
            memory.write(sender.id, sender.lastSyncMillis)
            DesktopNotice.QuietSender(sender.name, days, ((nowMillis - sender.lastSyncMillis) / DAY_MILLIS).toInt())
        }
    }
}

/** The quiet spell to alert about, in days, while this computer receives and the alert is on; else `null`. */
suspend fun SettingsRepository.quietDaysIfAlerting(): Int? =
    if (role.first() == DeviceRole.CONSUMER && quietAlert.first()) quietAlertDays.first() else null

/** [alerts]' notices now and then once every [every] (a day), for as long as the flow is collected. */
fun quietSenderNotices(alerts: QuietSenderAlerts, every: Duration = 24.hours): Flow<DesktopNotice> = flow {
    while (true) {
        alerts.check().forEach { emit(it) }
        delay(every)
    }
}

/**
 * Turns what the computer does into [DesktopNotice]s: a sync that sent or received photos and videos, a failed sync,
 * and the relay allowance running low. Each event is told once: a sync by its outcome, a session by its id, a relay
 * level once a month. While [enabled] is off nothing is emitted, and nothing that happened meanwhile is told later.
 */
class DesktopNotifier(
    private val sender: Flow<ProducerState>,
    private val receiver: Flow<ReceiverState>,
    private val peerName: () -> String?,
    private val enabled: () -> Boolean,
    private val relayMemory: RelayAlertMemory,
    /** The quiet senders' notices, from [quietSenderNotices]; nothing if none are checked. */
    private val quiet: Flow<DesktopNotice> = emptyFlow(),
) {
    private var lastFailure: SyncFailure? = null
    private var sessionsSeen = false
    private var lastSessionId: Long? = null
    private var lastRelay: RelayUsage? = null

    /** The notices as they happen, while [enabled] is on. Collect it once. */
    fun notices(): Flow<DesktopNotice> = merge(
        sender.map { onSender(it) },
        receiver.map { onReceiver(it) },
        quiet,
    ).filterNotNull().flowOn(Dispatchers.IO) // Reads the database and the files: off the UI thread.

    /** The notice for a sender's new [state], if any. A failure is told once until a sync succeeds. */
    internal fun onSender(state: ProducerState): DesktopNotice? = when (state) {
        is ProducerState.Idle -> {
            lastFailure = null
            state.lastResult
                ?.takeIf { !it.cancelled && it.sent > 0 }
                ?.let { shown(DesktopNotice.Sent(it.sent, peerName())) }
        }

        // A sync the user started tells a failure again, even the same one.
        is ProducerState.Syncing -> {
            if (state.manual) lastFailure = null
            null
        }

        is ProducerState.Failed -> if (state.reason == lastFailure) {
            null
        } else {
            lastFailure = state.reason
            shown(DesktopNotice.SyncFailed(state.reason, peerName()))
        }

        else -> null
    }

    /** The notice for a receiver's new [state]: a session that received photos and videos, or a new relay level. */
    internal fun onReceiver(state: ReceiverState): DesktopNotice? {
        val session = state.lastSession
        if (!sessionsSeen) {
            // What was there when the notifier started is not news.
            sessionsSeen = true
            lastSessionId = session?.id
        } else if (session != null && session.id != lastSessionId) {
            lastSessionId = session.id
            if (session.received > 0) return shown(DesktopNotice.Received(session.received, session.producerName))
        }
        val usage = state.relay
        if (usage == null || usage == lastRelay || !enabled()) return null
        lastRelay = usage
        return relayNotice(usage)
    }

    /** [notice] if notifications are on now, else nothing: what happens while they're off is not told later. */
    private fun shown(notice: DesktopNotice): DesktopNotice? = notice.takeIf { enabled() }

    /**
     * The relay notice for [usage], if its level is new this month. Told only once shown, so a level met with
     * notifications off is told when they're on again; the memory is written here, in order, before the next reading.
     */
    private fun relayNotice(usage: RelayUsage): DesktopNotice.RelayLow? {
        val period = usage.resetsAt?.toEpochMilliseconds() ?: 0L
        val level = usage.level
        val told = relayMemory.read().takeIf { it.periodMillis == period }?.level ?: RelayLevel.FINE
        if (level == RelayLevel.FINE || level.ordinal <= told.ordinal) return null
        relayMemory.write(RelayTold(period, level))
        return DesktopNotice.RelayLow(level, usage.usedBytes, usage.freeBytes, usage.limitBytes, period)
    }
}

/**
 * The desktop's *Show notifications* setting (on by default): a file of the data folder marks it off, as
 * [DesktopStartAtLogin] keeps its decision in a file.
 */
@ContributesBinding(AppScope::class)
@Inject
class DesktopNotificationsSetting(private val paths: AppPaths) : NotificationsSetting {
    private val file: Path get() = paths.root.resolve(OFF_FILE)

    /** Whether notifications are shown now. */
    fun isOn(): Boolean = !Files.exists(file)

    override suspend fun enabled(): Boolean? = withContext(Dispatchers.IO) { isOn() }

    override suspend fun set(on: Boolean): Boolean? = withContext(Dispatchers.IO) {
        runCatching {
            if (on) {
                Files.deleteIfExists(file)
            } else {
                Files.createDirectories(file.parent)
                Files.write(file, ByteArray(0))
            }
        }
        isOn()
    }
}

private const val OFF_FILE = "notifications-off"

/** The relay levels told last, in the data folder. */
internal const val RELAY_TOLD_FILE = "relay-alerts.properties"

/** The quiet senders told last, in the data folder. */
internal const val QUIET_TOLD_FILE = "quiet-alerts.properties"
