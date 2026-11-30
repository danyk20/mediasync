/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.desktop

import io.github.danyk20.mediasync.sync.android.DirectLinks
import io.github.danyk20.mediasync.sync.android.JoinedLink
import io.github.danyk20.mediasync.sync.android.TurboAvailability
import io.github.danyk20.mediasync.sync.engine.DirectLink
import io.github.danyk20.mediasync.sync.engine.LinkKind
import io.github.danyk20.mediasync.sync.engine.TurboAnswer
import io.github.danyk20.mediasync.sync.engine.TurboUnavailable
import java.io.IOException
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The sending side of Turbo transfer on a computer (docs/PLAN.md §8.3). A phone opens a Wi-Fi Direct group; a
 * computer joins it as an ordinary Wi-Fi network with the name and passphrase it was given, then connects to the
 * phone's address on it. The operating system's own tools do the joining ([prepare], [connect], [disconnect],
 * [unprepare]); this class waits for the network to come up and checks that the phone answers there. A computer never
 * opens a link itself: it only joins.
 *
 * The computer leaves its normal Wi-Fi while it's joined, as it has one Wi-Fi radio. Ethernet is unaffected.
 */
abstract class WifiGroupLinks(
    private val interfaces: () -> List<LocalInterface>,
    private val reachable: (host: String, port: Int) -> Boolean,
    private val pollMillis: Long,
    private val log: (String) -> Unit,
) : DirectLinks {
    @Volatile
    private var joined: String? = null

    /** Gets ready to join the network of [link]; false if it can't. Nothing is joined yet. */
    protected abstract fun prepare(link: DirectLink): Boolean

    /** Joins the network of [link] now; false if the system refused. */
    protected abstract fun connect(link: DirectLink): Boolean

    /** Leaves the network [networkName] that [connect] joined. */
    protected abstract fun disconnect(networkName: String)

    /** Removes what [prepare] left for [networkName]. Never fails. */
    protected abstract fun unprepare(networkName: String)

    /** A computer never opens a link: the phone does. */
    override fun open(port: Int, credentials: Pair<String, String>, kind: LinkKind): TurboAnswer =
        TurboAnswer.Unavailable(TurboUnavailable.UNSUPPORTED)

    override fun close(networkName: String) = Unit

    override suspend fun join(link: DirectLink, timeoutMillis: Long): JoinedLink? = withContext(Dispatchers.IO) {
        if (availability() != TurboAvailability.AVAILABLE) return@withContext null
        val before = addresses()
        var prepared = false
        var connected = false
        var result: JoinedLink? = null
        try {
            log("Turbo: joining $link")
            prepared = prepare(link)
            if (prepared && connect(link)) {
                connected = true
                result = withTimeoutOrNull(timeoutMillis) { reach(link, before) }
                if (result == null) log("Turbo: $link did not answer in time")
            }
        } finally {
            if (result != null) {
                joined = link.networkName
            } else {
                // Only a network this join made is left: a failed join must not drop the Wi-Fi the computer was on.
                if (connected) disconnect(link.networkName)
                if (prepared) unprepare(link.networkName)
            }
        }
        result
    }

    override fun leave() {
        val name = joined ?: return
        joined = null
        disconnect(name)
        unprepare(name)
    }

    /** Polls until the phone answers at the address it has on the new network. */
    private suspend fun reach(link: DirectLink, before: Set<Pair<String, Int>>): JoinedLink {
        while (true) {
            val host = hostOf(link, before)
            if (host != null && reachable(host, link.port)) return JoinedLink(host)
            delay(pollMillis)
        }
    }

    /**
     * The phone's address: the one [DirectLink.host] names, when the computer has an address in its subnet now; else
     * the gateway of the new network (a link opened by *Turbo receive* doesn't say).
     */
    private fun hostOf(link: DirectLink, before: Set<Pair<String, Int>>): String? =
        (addresses() - before).firstOrNull { (address, prefix) ->
            link.host.isBlank() || inSubnet(address, link.host, prefix)
        }?.let { (address, _) -> link.host.ifBlank { guessGateway(address) } }

    /** The IPv4 addresses of the computer's network interfaces that are up, with their prefix lengths. */
    private fun addresses(): Set<Pair<String, Int>> = interfaces()
        .filter { it.isUp && !it.isLoopback }
        .flatMap { nic -> nic.addresses.filter { (address, _) -> address is Inet4Address } }
        .map { (address, prefix) -> address.hostAddress to prefix }
        .toSet()
}

/** Whether the phone answers on [host] at [port] now: a connection that opens within a second. */
internal fun tcpReachable(host: String, port: Int): Boolean = try {
    Socket().use { it.connect(InetSocketAddress(host, port), PROBE_MILLIS) }
    true
} catch (_: IOException) {
    false
}

private const val PROBE_MILLIS = 1_000
