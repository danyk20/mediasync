/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.core.datastore.SettingsRepository
import io.github.danyk20.mediasync.core.model.DeviceRole
import io.github.danyk20.mediasync.platform.desktop.DropQueue
import io.github.danyk20.mediasync.platform.desktop.DroppedFiles
import io.github.danyk20.mediasync.platform.desktop.DroppedMediaSource
import io.github.danyk20.mediasync.platform.desktop.expandDropped
import io.github.danyk20.mediasync.sync.android.LeftOutItems
import io.github.danyk20.mediasync.sync.android.PeerBook
import io.github.danyk20.mediasync.sync.android.ProducerSync
import io.github.danyk20.mediasync.sync.engine.SentLedger
import java.io.IOException
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What a drop did, for the window's banner. */
sealed interface DropResult {
    /**
     * [added] photos and videos were queued now, [alreadyQueued] were queued before, and [ignored] files were
     * skipped.
     */
    data class Queued(val added: Int, val alreadyQueued: Int, val ignored: Int) : DropResult

    /** Nothing dropped is a photo or video: [ignored] files were skipped. */
    data class NothingToSend(val ignored: Int) : DropResult

    /** No receiver is paired: nothing was queued. */
    data object NotPaired : DropResult
}

/**
 * Sends what the user drops on the window, once (docs/desktop.md, *Send files once by dropping them*). A drop is picked
 * down to its photos and videos ([expandDropped]) and queued ([DropQueue]), and the queue is sent to the paired
 * receiver as shared items, so the send range and the chosen folders do not apply. Nothing is sent while this computer
 * receives.
 *
 * [sendQueued] runs in the background. Each round removes what the receiver already has, then syncs
 * ([ProducerSync.syncAndWait]), and goes on only while some queued file left the queue. A sync that began before a
 * drop does not include it, and a receiver that is off stops the rounds, leaving the queue for the next sync.
 */
@Suppress("LongParameterList") // Collaborators, one each.
class DropSender(
    private val dropped: DroppedMediaSource,
    private val queue: DropQueue,
    private val settings: SettingsRepository,
    private val peers: PeerBook,
    private val ledger: SentLedger,
    private val sync: ProducerSync,
    private val leftOut: LeftOutItems,
    private val scope: CoroutineScope,
    private val log: (String) -> Unit,
) {
    private val _results = MutableSharedFlow<DropResult>(extraBufferCapacity = RESULTS_BUFFER)

    /** What each drop did, for the window's banner. Nobody listening misses it. */
    val results: SharedFlow<DropResult> = _results.asSharedFlow()

    /** The queued paths that some round has tried to send; a path not among them is new to the sender. */
    private val attempted: MutableSet<Path> = ConcurrentHashMap.newKeySet()

    /** Whether a run of [sendQueued] is going. */
    private val running = AtomicBoolean(false)

    /**
     * Queues what the user dropped, then sends it in the background. Returns what it did, or `null` when this computer
     * is not the sending one (the window refuses drops then, so this is a second check).
     */
    suspend fun drop(paths: List<Path>): DropResult? {
        if (settings.role.first() != DeviceRole.PRODUCER) return null
        val result = withContext(Dispatchers.IO) {
            val found = expandDropped(paths)
            when {
                found.media.isEmpty() -> DropResult.NothingToSend(found.skipped)
                peers.consumer() == null -> DropResult.NotPaired
                else -> queueing(found)
            }
        }
        _results.tryEmit(result)
        if (result is DropResult.Queued) sendQueued()
        return result
    }

    /**
     * Queues what [found] holds. A queue that cannot be written (a full disk, say) is logged, and the drop reports
     * nothing queued, as the window shows for a drop with no photos or videos.
     */
    private fun queueing(found: DroppedFiles): DropResult = try {
        val added = queue.add(found.media)
        DropResult.Queued(added, found.media.size - added, found.skipped)
    } catch (e: IOException) {
        log("Dropped files: not queued: ${e.message}")
        DropResult.NothingToSend(found.skipped)
    }

    /** Whether a run of [sendQueued] is going: it is, from the moment [sendQueued] starts it, until it has ended. */
    fun isSending(): Boolean = running.get()

    /**
     * Sends the queued files in the background, unless a run is already going: that run sends them as far as its
     * rounds reach. Called at start, on each sync, and on each drop. A call from outside starts over: paths an earlier
     * run failed to send are tried again, while a run itself never retries a path it already tried.
     */
    fun sendQueued() {
        attempted.clear()
        startRun()
    }

    private fun startRun() {
        if (!running.compareAndSet(false, true)) return
        scope.launch(Dispatchers.IO) {
            try {
                sendRounds()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                log("Dropped files: not sent: ${e.message}")
            } finally {
                running.set(false)
            }
            // A drop that arrived after the last round looked starts one more run. A path some round already tried is
            // never a reason to run again, so a receiver that is off ends the rounds.
            val queued = queue.all()
            val fresh = queued.any { it !in attempted }
            attempted.retainAll(queued.toSet()) // A path sent and dropped again later is new.
            if (fresh) startRun()
        }
    }

    private suspend fun sendRounds() {
        var again = true
        while (again) again = sendingRound()
    }

    /**
     * One round: the files the receiver has are taken off the queue, then the queue is synced. Returns whether a file
     * left the queue, which is when another round may send the rest; nothing left means the receiver is off or refuses.
     */
    private suspend fun sendingRound(): Boolean {
        val consumer = peers.consumer()?.id
        if (settings.role.first() != DeviceRole.PRODUCER || consumer == null) return false
        dropped.forgetSent(ledger.sentFingerprints(consumer))
        val before = queue.all().toSet()
        attempted += before
        if (before.isEmpty()) return false
        // A drop is a choice: a file left out of the folders is sent when it is dropped.
        val fingerprints = leftOut.fingerprints.first()
        leftOut.bringBack(dropped.queued().filter { it.descriptor.fingerprint in fingerprints })
        sync.syncAndWait(manual = true)
        val after = queue.all().toSet()
        return before.any { it !in after }
    }

    private companion object {
        const val RESULTS_BUFFER = 8
    }
}
