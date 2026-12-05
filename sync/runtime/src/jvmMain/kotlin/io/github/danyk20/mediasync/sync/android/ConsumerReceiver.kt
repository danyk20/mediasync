/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.sync.android

import io.github.danyk20.mediasync.core.diagnostics.Area
import io.github.danyk20.mediasync.core.diagnostics.Diagnostics
import io.github.danyk20.mediasync.core.model.DeviceId
import io.github.danyk20.mediasync.sync.engine.ConsumerSession
import io.github.danyk20.mediasync.sync.engine.DirectLink
import io.github.danyk20.mediasync.sync.engine.LinkKind
import io.github.danyk20.mediasync.sync.engine.MediaSink
import io.github.danyk20.mediasync.sync.engine.PairedPeer
import io.github.danyk20.mediasync.sync.engine.PairingLink
import io.github.danyk20.mediasync.sync.engine.ReceivedLedger
import io.github.danyk20.mediasync.sync.engine.ServeResult
import io.github.danyk20.mediasync.sync.engine.SpaceBudget
import io.github.danyk20.mediasync.sync.engine.SpeedSample
import io.github.danyk20.mediasync.sync.engine.TestFileStore
import io.github.danyk20.mediasync.sync.engine.TransferEstimate
import io.github.danyk20.mediasync.sync.engine.TransferEstimator
import io.github.danyk20.mediasync.sync.engine.TransferProgress
import io.github.danyk20.mediasync.sync.engine.TurboAnswer
import io.github.danyk20.mediasync.sync.engine.TurboHost
import io.github.danyk20.mediasync.sync.engine.TurboUnavailable
import io.github.danyk20.mediasync.transport.PeerConnection
import io.github.danyk20.mediasync.transport.lan.IdentityProvider
import io.github.danyk20.mediasync.transport.lan.LanServer
import io.github.danyk20.mediasync.transport.lan.PeerTrust
import java.io.Closeable
import java.io.IOException
import java.net.BindException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okio.ByteString

/** What the consumer's home screen shows. */
data class ReceiverState(
    val listening: Boolean = false,
    val port: Int? = null,
    /** Transfers in progress, by producer. */
    val transfers: Map<DeviceId, TransferProgress> = emptyMap(),
    /**
     * How fast each producer's transfer goes, once there's enough to go on. Without the time left: a receiving phone
     * learns the total batch by batch.
     */
    val speeds: Map<DeviceId, TransferEstimate> = emptyMap(),
    /** The phone paired most recently in this run, for the pairing screen's success message. */
    val lastPaired: PairedPeer? = null,
    /** When a phone last connected or sent something; a receive window closes after a quiet spell. */
    val lastActivityMillis: Long? = null,
    /** Photos and videos the last sync offered that didn't fit in the free space. */
    val waitingForSpace: Int = 0,
    /** A direct link for Turbo transfer (docs/PLAN.md §8.3) is open. */
    val directLinkOpen: Boolean = false,
    /** A sending phone asked for Turbo transfer, which needs the user's permission here. */
    val turboNeedsPermission: Boolean = false,
    /** *Turbo receive* is on: waiting for a sending phone that isn't on this phone's network. */
    val turboReceiving: Boolean = false,
    /** Sessions running now; while there are any, receiving runs as foreground work (docs/PLAN.md §7). */
    val sessions: Int = 0,
    /** Paired phones can also reach this one through its rendezvous Worker (docs/PLAN.md §8.4). */
    val overInternet: Boolean = false,
    /** The last session that ended with a sync, in this run: what a desktop's notification tells. */
    val lastSession: ReceivedSession? = null,
    /** This month's relay usage as last read here (docs/PLAN.md §8.5); `null` until it is read. */
    val relay: RelayUsage? = null,
)

/** A session that ended with a sync: [received] photos and videos from [producerName], at [atMillis]. */
data class ReceivedSession(val id: Long, val producerName: String?, val received: Int, val atMillis: Long)

/**
 * The receiving side: listens for paired phones on the local network, and through its rendezvous Worker once it
 * has one, and stores what they send (docs/PLAN.md §5, §8.2, §8.4).
 *
 * It listens while something needs it ([hold]): an open screen, or a scheduled receive window running in the
 * background while charging (docs/PLAN.md §10.1). In every session it tells the sending phone its schedule, and
 * where it listens on its Wi-Fi.
 */
@Suppress("LongParameterList") // Collaborators, one each, and the timings tests shorten.
class ConsumerReceiver(
    private val identity: IdentityProvider,
    private val peers: PeerBook,
    private val ledger: ReceivedLedger,
    private val sink: MediaSink,
    private val device: DeviceInfo,
    network: Connectivity,
    private val scope: CoroutineScope,
    private val preferredPort: Int,
    /** A direct link closes after this long without a session over it (or anywhere). */
    private val directLinkIdleMillis: Long = DIRECT_LINK_IDLE_MILLIS,
    /** Listening over the internet through this Worker, started or again: wake-ups may be checked. */
    private val onInternet: (worker: String) -> Unit = {},
    /** Shows MediaSync while a direct link opens and stays open, where Android only allows one then. */
    private val linkScreen: LinkScreen = LinkScreen.None,
    /** Where test files are checked (docs/PLAN.md §7, *Test file*); `null`: this phone doesn't take them. */
    private val testFiles: TestFileStore? = null,
) {
    private val addresses = network.addresses
    private val discovery = network.discovery
    private val directLinks = network.directLinks
    private val internet = network.internet
    private val window = PairingWindow()
    private val approvals = PairingApprovals()
    private val gate = pairingGate(window, approvals)
    private val _state = MutableStateFlow(ReceiverState())

    /** The LAN sessions served at once; internet sessions aren't capped. */
    private val lanSessions = LanSessionCap(MAX_LAN_SESSIONS)

    @Volatile
    private var server: LanServer? = null
    private var advertisement: Closeable? = null
    private var acceptJob: Job? = null
    private val internetLock = Any()

    /** What it listens for over the internet now, and the handle that stops it; under [internetLock]. */
    private var overInternet: Pair<InternetSetup, Closeable>? = null
    private val holders = mutableSetOf<String>()

    /** One budget for every session at once: a sender's parallel connections, or several senders. */
    private val space = SpaceBudget(sink)

    /** Progress of each session running now, by session; a sender may have several (docs/PLAN.md §7). */
    private val sessions = ConcurrentHashMap<Long, Pair<DeviceId, TransferProgress>>()
    private val nextSession = AtomicLong()
    private val activeSessions = AtomicInteger()

    /**
     * The bytes each producer's ended sessions of this sync brought over the link: its speed counts all its
     * connections, also once one of them is done before the others.
     */
    private val endedBytes = ConcurrentHashMap<DeviceId, Long>()
    private val estimators = ConcurrentHashMap<DeviceId, TransferEstimator>()

    /**
     * When each producer's last session ended ([System.nanoTime]: the phone's clock may be set meanwhile): one that
     * comes back soon after is the same sync going on.
     */
    private val quietSince = ConcurrentHashMap<DeviceId, Long>()

    /** When something last came or went, as [System.nanoTime] (`null`: never): Turbo's idle link closes by it. */
    @Volatile
    private var activeAtNanos: Long? = null

    /**
     * Held while a producer's sessions are added up: each session reports on its own thread, and a total from one
     * moment must not come after a total from the next.
     */
    private val tally = Any()
    private var speedsJob: Job? = null
    private val _speedHistory = MutableStateFlow<Map<DeviceId, List<SpeedSample>>>(emptyMap())

    /** Each producer's speed every second of its sync running now, or of its last one, for the chart. */
    val speedHistory: StateFlow<Map<DeviceId, List<SpeedSample>>> = _speedHistory.asStateFlow()

    /** Turbo transfer, as the receiving phone (docs/PLAN.md §8.3). */
    val turbo = Turbo()

    val state: StateFlow<ReceiverState> = _state.asStateFlow()

    /** A pairing request the user has to answer. */
    val pendingApproval = approvals.pending

    /** Keeps listening until every [holder] (e.g. `"screen"`, `"window"`) has called [release]. */
    @Synchronized
    fun hold(holder: String) {
        holders += holder
        start()
    }

    @Synchronized
    fun release(holder: String) {
        holders -= holder
        if (holders.isEmpty()) stop()
    }

    /** Starts listening, if it isn't already. */
    @Synchronized
    fun start() {
        if (acceptJob?.isActive == true) return
        // TLS authenticates every phone (it proves it holds its key). *Authorization* happens in the session:
        // an unpaired phone may only present a pairing token, and is otherwise told it isn't paired, so its
        // user sees why, instead of an anonymous TLS failure.
        val trust = PeerTrust { true }
        val server = try {
            LanServer(identity.identity(), trust, preferredPort)
        } catch (_: BindException) {
            LanServer(identity.identity(), trust) // Preferred port taken: any free port; mDNS still finds us.
        }
        this.server = server
        advertisement =
            runCatching { discovery.advertise(server.port, serviceIdOf(identity.identity().id)) }.getOrNull()
        _state.update { it.copy(listening = true, port = server.port) }
        acceptJob = scope.launch(Dispatchers.IO) {
            testFiles?.cleanLeftovers()
            acceptLoop(server)
        }
        speedsJob = scope.launch { refreshSpeeds() }
        Diagnostics.log(Area.RECEIVE, "Listening on port ${server.port} for ${holders.joinToString()}")
        refreshInternet()
    }

    /**
     * While listening: listens over the internet as set up now (docs/PLAN.md §8.4), after its Worker changed or a
     * sending phone got its pair secret (in its first session).
     */
    fun refreshInternet(again: Boolean = false) {
        scope.launch(Dispatchers.IO) { listenOverInternet(again) }
    }

    /** [again]: even as set up already, which registers this phone with its Worker anew (a new FCM token). */
    private fun listenOverInternet(again: Boolean = false) = synchronized(internetLock) {
        val worker = device.local().rendezvousUrl
        val pairs = peers.producers().mapNotNull { peer -> peer.pairSecret?.let { peer.id to it } }.toMap()
        val wanted = worker?.takeIf { pairs.isNotEmpty() && server != null }?.let { InternetSetup(it, pairs) }
        if (wanted == overInternet?.first && !again) return@synchronized
        overInternet?.second?.close()
        overInternet = wanted?.let { it to internet.listen(it.worker, it.pairs, ::serveOverInternet) }
        _state.update { it.copy(overInternet = wanted != null) }
        if (wanted != null) {
            Diagnostics.log(Area.RECEIVE, "Internet: listening for ${pairs.size} sending phones")
            onInternet(wanted.worker)
        }
    }

    private fun stopListeningOverInternet() = synchronized(internetLock) {
        overInternet?.second?.close()
        overInternet = null
    }

    @Synchronized
    fun stop() {
        turbo.stopReceive()
        if (server != null) Diagnostics.log(Area.RECEIVE, "Stopped listening")
        acceptJob?.cancel()
        speedsJob?.cancel()
        synchronized(tally) {
            estimators.clear()
            endedBytes.clear()
            quietSince.clear()
        }
        // Forgets the server before closing it: its accept loop then knows the close was asked for, and says nothing.
        val closing = server
        server = null
        closing?.close()
        advertisement?.close()
        advertisement = null
        stopListeningOverInternet()
        _state.update {
            it.copy(listening = false, port = null, transfers = emptyMap(), speeds = emptyMap(), overInternet = false)
        }
    }

    /**
     * Opens a pairing invitation for the QR code. `null` when this phone isn't listening or has no local
     * address (not on Wi-Fi).
     */
    fun openPairing(): PairingLink? {
        val local = wifiAddresses()
        if (local.isEmpty()) return null
        _state.update { it.copy(lastPaired = null) }
        return PairingLink(identity.identity().id, window.open(), local, device.local().name.take(MAX_NAME))
    }

    fun closePairing() = window.close()

    /**
     * Where this phone listens on its Wi-Fi now (`192.168.1.20:47420`): in pairing codes, and told to paired phones in
     * every session, so they find it also where mDNS doesn't get through (docs/PLAN.md §8.2). Empty while it isn't
     * listening, or on no Wi-Fi.
     */
    private fun wifiAddresses(): List<String> {
        val port = _state.value.port ?: return emptyList()
        return pairingAddresses(addresses.localAddresses()).map { formatAddress(it, port) }
    }

    /** How much more this phone can receive; 0 when its storage is full (docs/PLAN.md §2.2). */
    fun freeBytes(): Long = sink.availableBytes()

    /**
     * This month's relay usage at this phone's Worker (docs/PLAN.md §8.5); `null` without internet sync, before a
     * sending phone could use it, or while the Worker can't be asked. Blocks.
     */
    fun relayUsage(): RelayUsage? = readRelayUsage()?.also { usage -> _state.update { it.copy(relay = usage) } }

    private fun readRelayUsage(): RelayUsage? {
        val worker = device.local().rendezvousUrl ?: return null
        val producer = peers.producers().firstOrNull { it.pairSecret != null } ?: return null
        return try {
            internet.relayUsage(worker, producer.id)
        } catch (e: IOException) {
            Diagnostics.log(Area.RECEIVE, "Internet: couldn't read the relay meter", e)
            null
        }
    }

    private suspend fun acceptLoop(server: LanServer) {
        while (scope.isActive) {
            val pending = try {
                server.accept()
            } catch (e: IOException) {
                if (scope.isActive && this.server === server) Diagnostics.log(Area.RECEIVE, "Stopped accepting", e)
                break // Closed by stop().
            }
            if (this.server === server) {
                if (lanSessions.tryEnter()) {
                    scope.launch(Dispatchers.IO) {
                        try {
                            serve(pending)
                        } finally {
                            lanSessions.leave()
                        }
                    }
                } else {
                    // Turned away before the handshake, so a flood of connections costs no TLS work.
                    Diagnostics.log(Area.RECEIVE, "Too many connections; turned one away")
                    pending.close()
                }
            } else {
                // On Linux, closing the socket doesn't end an accept already waiting: it can still take one more
                // connection. A stopped receiver turns that one away, as if it had been refused; the next accept
                // then ends the loop.
                pending.close()
            }
        }
    }

    /** One accepted connection, on its own coroutine: a failure here ends this connection, never the receiver. */
    @Suppress("TooGenericExceptionCaught") // An unexpected failure must not cancel the receiver's scope.
    private fun serve(pending: LanServer.Pending) {
        val connection = try {
            pending.handshake()
        } catch (e: IOException) {
            Diagnostics.log(Area.RECEIVE, "A connection failed its handshake", e)
            return // Not a paired phone (or not MediaSync at all).
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Diagnostics.log(Area.RECEIVE, "A connection failed its handshake unexpectedly", e)
            pending.close()
            return
        }
        Diagnostics.log(Area.RECEIVE, "Session from ${connection.peerId.short()} at ${connection.remoteAddress}")
        try {
            counted(connection)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // An unexpected failure would otherwise cancel the whole receiver: log it and keep listening.
            Diagnostics.log(Area.RECEIVE, "Session from ${connection.peerId.short()} failed unexpectedly", e)
        }
    }

    /** An internet session: an unexpected failure ends it, never the receiver's scope. */
    @Suppress("TooGenericExceptionCaught") // An unexpected failure must not cancel the receiver's scope.
    private fun serveOverInternet(connection: PeerConnection) {
        try {
            Diagnostics.log(
                Area.RECEIVE,
                "Session from ${connection.peerId.short()} over the internet, ${connection.internetRoute()}",
            )
            counted(connection)
            relayUsage() // It may have gone through the relay: the meter, read, tells the user if it runs low.
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Diagnostics.log(
                Area.RECEIVE,
                "Session from ${connection.peerId.short()} over the internet failed unexpectedly",
                e,
            )
        }
    }

    /** A session, counted while it runs: receiving then runs as foreground work (docs/PLAN.md §7). */
    private fun counted(connection: PeerConnection) {
        val started = System.currentTimeMillis()
        markActivity()
        countSession(+1)
        var result: ServeResult? = null
        try {
            result = addresses.keepingAwake { receive(connection.peerId, connection, started) }
        } finally {
            countSession(-1)
            markActivity()
            if (result is ServeResult.Synced) turbo.syncEnded()
            if (server != null) listenAgainOverInternet() // It may have just got its pair secret.
        }
    }

    /** Runs in a `finally`, so it must not throw: an unexpected failure is logged and the receiver goes on. */
    @Suppress("TooGenericExceptionCaught") // An unexpected failure must not cancel the receiver's scope.
    private fun listenAgainOverInternet() {
        try {
            listenOverInternet()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Diagnostics.log(Area.RECEIVE, "Couldn't listen over the internet after a session", e)
        }
    }

    /** One session with [producer], from its first message to its end; `null` if it dropped. */
    @Suppress("TooGenericExceptionCaught") // Whatever a session hits, it ends that session only.
    private fun receive(producer: DeviceId, connection: PeerConnection, started: Long): ServeResult? {
        val id = nextSession.incrementAndGet()
        sessionStarts(producer)
        return connection.use {
            val arrived = AtomicBoolean(false)
            val session = ConsumerSession(
                device.local().copy(wifiAddresses = wifiAddresses()),
                peers,
                ledger,
                sink,
                gate,
                progress = { progress -> showProgress(id, producer, progress) },
                space = space,
                turbo = turbo.host,
                testFiles = testFiles,
                onFirstMessage = { arrived.set(true) },
            )
            val watchdog = scope.watchForFirstMessage(FIRST_MESSAGE_MILLIS, arrived::get) { it.close() }
            val result = try {
                session.serve(it).also { result ->
                    Diagnostics.log(
                        Area.RECEIVE,
                        "Session from ${producer.short()} ended in ${since(started)}: ${result.describe()}",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                val progress = _state.value.transfers[producer]
                Diagnostics.log(
                    Area.RECEIVE,
                    "Session from ${producer.short()} dropped after ${since(started)} at ${progress.describe()}; " +
                        "free ${bytes(sink.availableBytes())}",
                    e,
                )
                null // Dropped: kept partial files resume next time.
            } catch (e: Exception) {
                Diagnostics.log(Area.RECEIVE, "Session from ${producer.short()} failed unexpectedly", e)
                null // Ended: the receiver keeps listening, and the sender offers the files again next time.
            } finally {
                watchdog.cancel()
            }
            sessionEnded(id, producer, result)
            result
        }
    }

    /** Session [id] with [producer] ended with [result] (`null`: dropped). */
    private fun sessionEnded(id: Long, producer: DeviceId, result: ServeResult?) {
        val synced = synchronized(tally) {
            // Its bytes stay in the producer's total: they move from its session to what ended.
            sessions.remove(id)?.let { (_, last) -> endedBytes.merge(producer, last.bytesMoved, Long::plus) }
            if (sessions.values.none { it.first == producer }) quietSince[producer] = System.nanoTime()
            val transfers = transfers()
            val synced = result as? ServeResult.Synced
            val ended = synced?.let {
                ReceivedSession(
                    id = id,
                    producerName = peers.producers().firstOrNull { it.id == producer }?.name,
                    received = it.received,
                    atMillis = System.currentTimeMillis(),
                )
            }
            _state.update { state ->
                state.copy(
                    transfers = transfers,
                    speeds = speeds(transfers),
                    lastPaired = (result as? ServeResult.Paired)?.peer ?: state.lastPaired,
                    lastActivityMillis = activeNow(),
                    waitingForSpace = synced?.waitingForSpace ?: state.waitingForSpace,
                    lastSession = ended ?: state.lastSession,
                )
            }
            synced
        }
        // Outside the lock: recording the session writes to the peer database.
        if (synced != null) peers.recordSession(producer, System.currentTimeMillis())
    }

    /** Session [id] from [producer] got this far. */
    private fun showProgress(id: Long, producer: DeviceId, progress: TransferProgress) = synchronized(tally) {
        sessions[id] = producer to progress
        val transfers = transfers()
        _state.update {
            it.copy(
                transfers = transfers,
                speeds = speeds(transfers),
                lastActivityMillis = activeNow(),
            )
        }
    }

    /**
     * A session from [producer] begins. Soon after its last one ended, it's the same sync going on: its connections
     * may all end at once, as when it swaps Wi-Fi for Turbo. Later, it's another sync, and its speed starts afresh.
     */
    private fun sessionStarts(producer: DeviceId) = synchronized(tally) {
        val quiet = quietSince.remove(producer) ?: return@synchronized
        if (System.nanoTime() - quiet > TimeUnit.MILLISECONDS.toNanos(SAME_SYNC_GAP_MILLIS)) {
            endedBytes.remove(producer)
            estimators[producer]?.reset()
        }
    }

    /** Each producer's speed now, counting the sessions of this sync that ended already. */
    private fun speeds(transfers: Map<DeviceId, TransferProgress>): Map<DeviceId, TransferEstimate> =
        transfers.mapNotNull { (producer, progress) ->
            val all = progress.copy(bytesDone = progress.bytesDone + (endedBytes[producer] ?: 0L))
            estimators.getOrPut(producer) { TransferEstimator() }.update(all)?.let { producer to it }
        }.toMap()

    /** Keeps the speeds current every second, also while nothing comes: a stalled link slows down to nothing. */
    private suspend fun refreshSpeeds() {
        while (true) {
            delay(SPEED_REFRESH_MILLIS)
            val receiving = _state.value.transfers.keys
            if (receiving.isEmpty()) continue
            val speeds = receiving.mapNotNull { producer -> estimators[producer]?.refresh()?.let { producer to it } }
            // A producer whose sync ended keeps its last chart until its next sync.
            _speedHistory.update { shown ->
                shown + receiving.mapNotNull { producer -> estimators[producer]?.let { producer to it.history() } }
            }
            _state.update { state ->
                state.copy(speeds = speeds.filter { (producer, _) -> producer in state.transfers }.toMap())
            }
        }
    }

    /** Each sender's sessions, added up. */
    private fun transfers(): Map<DeviceId, TransferProgress> = sessions.values.groupBy({ it.first }, { it.second })
        .mapValues { (_, parts) ->
            parts.reduce { a, b ->
                TransferProgress(
                    itemsDone = a.itemsDone + b.itemsDone,
                    itemsTotal = a.itemsTotal + b.itemsTotal,
                    bytesDone = a.bytesDone + b.bytesDone,
                    bytesTotal = a.bytesTotal + b.bytesTotal,
                    currentItem = b.currentItem ?: a.currentItem,
                    bytesSkipped = a.bytesSkipped + b.bytesSkipped,
                    testFile = a.testFile || b.testFile,
                )
            }
        }

    private fun markActivity() = _state.update { it.copy(lastActivityMillis = activeNow()) }

    /** Something came or went now: the time, for the user, as the clock shows it. */
    private fun activeNow(): Long {
        activeAtNanos = System.nanoTime()
        return System.currentTimeMillis()
    }

    private fun countSession(change: Int) {
        val now = activeSessions.addAndGet(change)
        _state.update { it.copy(sessions = now) }
    }

    /**
     * Turbo transfer, as the receiving phone (docs/PLAN.md §8.3): the direct links sending phones join, one at a
     * time, whether they asked over Wi-Fi or this phone's user started *Turbo receive*.
     */
    inner class Turbo internal constructor() {
        /** The direct link open now, for every sending phone that asks; `null` while there's none. */
        private val link = AtomicReference<TurboAnswer.Ready?>(null)

        /** One link opened at a time. Never held while calling into the receiver's synchronized methods. */
        private val opening = Any()

        /** Answers sending phones that ask over Wi-Fi. */
        internal val host = TurboHost { aware -> open(aware = aware) }

        /** Whether sending phones can use Turbo transfer with this phone now. */
        fun availability(): TurboAvailability = directLinks.availability()

        /** The user allowed Turbo here, or dismissed the request: stop asking. */
        fun permissionHandled() = _state.update { it.copy(turboNeedsPermission = false) }

        /**
         * A sync ended. Once no other session runs, MediaSync no longer needs to be on screen for the link: it goes,
         * and the phone's screen turns off after its usual timeout, while the link itself stays open a little longer
         * for the sending phone to come back.
         */
        internal fun syncEnded() {
            if (link.get() != null && activeSessions.get() == 0) linkScreen.hide()
        }

        /**
         * *Turbo receive*: opens a direct link that paired sending phones find without a network in common, as its
         * name and passphrase come from this phone's Turbo key and the time. It stays open until [stopReceive], or
         * 10 minutes without a session over it. Blocks while Wi-Fi Direct sets it up.
         */
        fun startReceive(): TurboAnswer {
            hold(TURBO_RECEIVE_HOLDER) // Listening, so there's a port to offer.
            try {
                // A link opened for a sending phone on this Wi-Fi has a random name: replaced by one others can find.
                link.get()?.let { open -> if (forget(open)) directLinks.close(open.link.networkName) }
                val key = device.local().turboKey ?: return TurboAnswer.Unavailable(TurboUnavailable.FAILED)
                val credentials = DirectLink.derived(key, DirectLink.epochAt(System.currentTimeMillis()))
                return open(credentials, TURBO_RECEIVE_IDLE_MILLIS).also { answer ->
                    if (answer is TurboAnswer.Ready) _state.update { it.copy(turboReceiving = true) }
                }
            } finally {
                release(TURBO_RECEIVE_HOLDER) // The link holds on to listening itself while it's open.
            }
        }

        /** Ends *Turbo receive*, or any direct link open. Never waits, so the main thread may call it. */
        fun stopReceive() {
            link.get()?.let(::close)
        }

        /**
         * Opens a direct link for a sending phone that asked for Turbo transfer, or hands out the one already open.
         * It stays open, and this phone keeps listening, until [idleMillis] after the last session. [aware]: the
         * sending phone can join over Wi-Fi Aware, which is then tried if Wi-Fi Direct fails.
         */
        private fun open(
            credentials: Pair<String, String> = DirectLink.credentials(),
            idleMillis: Long = directLinkIdleMillis,
            aware: Boolean = false,
        ): TurboAnswer {
            // A Wi-Fi Aware link only suits phones that can join one: it makes way for Wi-Fi Direct, while this
            // phone keeps listening.
            link.get()?.takeIf { !aware && it.link.kind == LinkKind.WIFI_AWARE }?.let { old ->
                hold(DIRECT_LINK_SWAP_HOLDER)
                try {
                    if (forget(old)) directLinks.close(old.link.networkName)
                    return open(credentials, idleMillis, aware)
                } finally {
                    release(DIRECT_LINK_SWAP_HOLDER)
                }
            }
            var opened: TurboAnswer.Ready? = null
            val answer = synchronized(opening) {
                link.get() ?: run {
                    val port = _state.value.port ?: return TurboAnswer.Unavailable(TurboUnavailable.FAILED)
                    linkScreen.show()
                    openLink(port, credentials, aware).also { answer ->
                        Diagnostics.log(Area.RECEIVE, "Turbo: ${answer.describe()}")
                        if (answer is TurboAnswer.Ready) {
                            link.set(answer)
                            opened = answer
                        } else {
                            linkScreen.hide()
                        }
                    }
                }
            }
            markActivity()
            val new = opened
            when {
                new != null -> {
                    hold(DIRECT_LINK_HOLDER)
                    _state.update { it.copy(directLinkOpen = true, turboNeedsPermission = false) }
                    scope.launch { closeWhenIdle(new, idleMillis) }
                }

                answer is TurboAnswer.Unavailable -> _state.update {
                    it.copy(turboNeedsPermission = answer.reason == TurboUnavailable.NOT_ALLOWED)
                }
            }
            return answer
        }

        /**
         * Over Wi-Fi Direct, else (if it fails, [aware] and this phone can) over Wi-Fi Aware. Wi-Fi Direct comes first:
         * on real phones it set up as fast and moved photos about 15 times faster (docs/PLAN.md §8.3).
         */
        private fun openLink(port: Int, credentials: Pair<String, String>, aware: Boolean): TurboAnswer {
            val answer = openAllowed(port, credentials, LinkKind.WIFI_DIRECT)
            if (answer is TurboAnswer.Ready || !aware || !directLinks.awareAvailable()) return answer
            Diagnostics.log(Area.RECEIVE, "Turbo: Wi-Fi Direct ${answer.describe()}; Wi-Fi Aware instead")
            return openAllowed(port, DirectLink.awareCredentials(), LinkKind.WIFI_AWARE)
        }

        /**
         * Opens a link of [kind], if Android allows it now. Before Android 13, it takes location, which the user may
         * have allowed only while MediaSync is on screen: woken in the background, Android then refuses with an
         * exception. The sending phone is told Turbo didn't work out, and goes on another way.
         */
        private fun openAllowed(port: Int, credentials: Pair<String, String>, kind: LinkKind): TurboAnswer = try {
            directLinks.open(port, credentials, kind)
        } catch (e: SecurityException) {
            val name = if (kind == LinkKind.WIFI_AWARE) "Wi-Fi Aware" else "Wi-Fi Direct"
            Diagnostics.log(Area.RECEIVE, "Turbo: Android didn't allow $name now", e)
            TurboAnswer.Unavailable(TurboUnavailable.FAILED)
        }

        /** Closes [open] once nothing came over it (or anywhere) for [idleMillis]; done if it closed before. */
        private suspend fun closeWhenIdle(open: TurboAnswer.Ready, idleMillis: Long) {
            while (link.get() === open) {
                delay(minOf(idleMillis, IDLE_CHECK_MILLIS))
                val quietFor =
                    activeAtNanos?.let { TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - it) } ?: Long.MAX_VALUE
                if (activeSessions.get() == 0 && quietFor >= idleMillis) close(open)
            }
        }

        private fun close(open: TurboAnswer.Ready) {
            if (!forget(open)) return
            // Waits for Wi-Fi Direct: never on the main thread.
            scope.launch(Dispatchers.IO) { directLinks.close(open.link.networkName) }
        }

        /** Marks [open] closed, if it's the one open; `true` if it was. */
        private fun forget(open: TurboAnswer.Ready): Boolean {
            if (!link.compareAndSet(open, null)) return false
            Diagnostics.log(Area.RECEIVE, "Turbo: direct link closed")
            _state.update { it.copy(directLinkOpen = false, turboReceiving = false) }
            release(DIRECT_LINK_HOLDER)
            linkScreen.hide()
            return true
        }
    }

    companion object {
        /** Fixed when possible, so a phone's last known address keeps working. */
        const val PREFERRED_PORT = PREFERRED_RECEIVER_PORT
        private const val MAX_NAME = 64
        private const val DIRECT_LINK_HOLDER = "turbo"
        private const val DIRECT_LINK_SWAP_HOLDER = "turbo-swap"
        private const val TURBO_RECEIVE_HOLDER = "turbo-receive"
        private const val SPEED_REFRESH_MILLIS = 1_000L

        /** A producer's sessions this close together are one sync: long enough for its swap to Turbo. */
        private const val SAME_SYNC_GAP_MILLIS = 60_000L

        /** Time for the user to walk over to the sending phone and start Turbo there. */
        private const val TURBO_RECEIVE_IDLE_MILLIS = 10 * 60_000L

        /** Time for the sending phone to join the link, and to come back after a short break. */
        private const val DIRECT_LINK_IDLE_MILLIS = 60_000L
        private const val IDLE_CHECK_MILLIS = 5_000L

        /** Sessions over the LAN served at once: more connections are turned away before their handshake. */
        private const val MAX_LAN_SESSIONS = 16

        /** Time for a connected phone to send its first message after Hello, or it is disconnected. */
        private const val FIRST_MESSAGE_MILLIS = 10_000L
    }
}

/** What a receiving phone listens for over the internet: its Worker, and each sending phone's pair secret. */
private data class InternetSetup(val worker: String, val pairs: Map<DeviceId, ByteString>) {
    override fun toString() = "InternetSetup(${pairs.size} sending phones)"
}

/** At most [max] LAN sessions at once: [tryEnter] refuses the rest, and each taken one is given back by [leave]. */
internal class LanSessionCap(max: Int) {
    private val slots = Semaphore(max)

    fun tryEnter(): Boolean = slots.tryAcquire()

    fun leave() = slots.release()
}

/**
 * Closes [connection] unless [arrived] says a first message came within [millis]: a phone that connects and goes
 * silent would otherwise hold its session forever. Cancel the returned job once the session is over.
 */
internal fun CoroutineScope.watchForFirstMessage(millis: Long, arrived: () -> Boolean, close: () -> Unit): Job =
    launch {
        delay(millis)
        if (!arrived()) {
            Diagnostics.log(Area.RECEIVE, "No first message within $millis ms; closing the connection")
            close()
        }
    }
