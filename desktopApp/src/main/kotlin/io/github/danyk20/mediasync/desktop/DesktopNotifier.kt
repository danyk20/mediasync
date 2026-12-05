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

/** The title and the message of this notice, in English. */
fun DesktopNotice.text(): Pair<String, String> = when (this) {
    is DesktopNotice.Sent -> "Sync finished" to "Sent ${photosAndVideos(count)} to ${peerName(receiver)}."

    is DesktopNotice.Received -> "Sync finished" to "Received ${photosAndVideos(count)} from ${peerName(sender)}."

    is DesktopNotice.SyncFailed -> "Sync failed" to failureText(reason, peer)

    is DesktopNotice.RelayLow -> when (level) {
        RelayLevel.NEARLY_USED_UP ->
            "The relay allowance is nearly used up" to
                "Internet sync stops using the relay at ${gigabytes(limitBytes)} GB this month, so it stays free. " +
                "Computers that can connect directly, and Wi-Fi, still sync."

        RelayLevel.USED_UP ->
            "The relay allowance is used up" to
                "Until it starts over next month, computers that can't connect directly sync over Wi-Fi only."

        else ->
            "80% of the relay allowance used" to
                "Internet sync used ${gigabytes(usedBytes)} GB of the ${gigabytes(freeBytes)} GB Cloudflare's relay " +
                "carries for free this month. Wi-Fi and direct connections don't count."
    }

    is DesktopNotice.QuietSender ->
        "Not synced for $days days" to "$name hasn't synced in $quietDays days."
}

private fun photosAndVideos(count: Int): String = if (count == 1) "1 photo or video" else "$count photos and videos"

private fun peerName(name: String?): String = name ?: "the other computer"

/** The failure wording of the phone's home screens, for a computer. */
private fun failureText(reason: SyncFailure, peer: String?): String {
    val name = peerName(peer)
    return when (reason) {
        SyncFailure.NOT_PAIRED -> "No receiving computer is paired yet."

        SyncFailure.UNREACHABLE ->
            "Couldn't find $name. Check that both computers are on the same network and MediaSync is open on it."

        SyncFailure.CONNECTION_LOST ->
            "The connection to $name dropped. Nothing is lost: the next sync continues where this one stopped."

        SyncFailure.NOT_ALLOWED ->
            "$name no longer recognises this computer: it was removed there. Unpair it here, then pair them again."

        SyncFailure.INCOMPATIBLE -> "$name runs a different MediaSync version. Update the app on both computers."

        else -> "Sync failed: ${reason.name.lowercase().replace('_', ' ')}."
    }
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
