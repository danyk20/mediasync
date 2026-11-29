/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
@file:OptIn(ExperimentalForeignApi::class, ExperimentalAtomicApi::class)

package io.github.danyk20.mediasync.platform.ios

import io.github.danyk20.mediasync.sync.android.HostPort
import io.github.danyk20.mediasync.sync.android.parseHostPort
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.toKString
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import okio.Closeable
import okio.IOException
import platform.Network.nw_browse_descriptor_create_bonjour_service
import platform.Network.nw_browse_descriptor_set_include_txt_record
import platform.Network.nw_browse_result_copy_endpoint
import platform.Network.nw_browse_result_copy_txt_record_object
import platform.Network.nw_browse_result_t
import platform.Network.nw_browser_cancel
import platform.Network.nw_browser_create
import platform.Network.nw_browser_set_browse_results_changed_handler
import platform.Network.nw_browser_set_queue
import platform.Network.nw_browser_start
import platform.Network.nw_browser_t
import platform.Network.nw_connection_cancel
import platform.Network.nw_connection_copy_current_path
import platform.Network.nw_connection_create
import platform.Network.nw_connection_set_queue
import platform.Network.nw_connection_set_state_changed_handler
import platform.Network.nw_connection_start
import platform.Network.nw_connection_state_cancelled
import platform.Network.nw_connection_state_failed
import platform.Network.nw_connection_state_ready
import platform.Network.nw_connection_state_waiting
import platform.Network.nw_connection_t
import platform.Network.nw_endpoint_copy_address_string
import platform.Network.nw_endpoint_get_bonjour_service_name
import platform.Network.nw_endpoint_get_port
import platform.Network.nw_endpoint_t
import platform.Network.nw_ip_options_set_version
import platform.Network.nw_ip_version_4
import platform.Network.nw_parameters_copy_default_protocol_stack
import platform.Network.nw_parameters_create
import platform.Network.nw_parameters_t
import platform.Network.nw_path_copy_effective_remote_endpoint
import platform.Network.nw_protocol_stack_copy_internet_protocol
import platform.Network.nw_protocol_stack_set_transport_protocol
import platform.Network.nw_tcp_create_options
import platform.Network.nw_txt_record_apply
import platform.Network.nw_txt_record_find_key_empty_value
import platform.Network.nw_txt_record_find_key_non_empty_value
import platform.darwin.dispatch_queue_create
import platform.darwin.dispatch_queue_t
import platform.posix.free

/**
 * The [BonjourBrowser] over Network.framework: an `nw_browser` for Bonjour services of one type, with their TXT
 * records, and a short-lived `nw_connection` per service to learn its address. Results arrive on a private serial
 * queue. Resolving prefers IPv4, because the receiver's address is written into the sync link as `ip:port`.
 */
class NwBonjourBrowser : BonjourBrowser {
    override fun browse(type: String, found: (BonjourService, resolve: suspend () -> String?) -> Unit): Closeable {
        val queue = dispatch_queue_create(QUEUE_LABEL, null) ?: throw IOException("dispatch_queue_create failed")
        val descriptor = nw_browse_descriptor_create_bonjour_service(type, null)
            ?: throw IOException("nw_browse_descriptor_create_bonjour_service failed")
        nw_browse_descriptor_set_include_txt_record(descriptor, true)
        val browser = nw_browser_create(descriptor, null) ?: throw IOException("nw_browser_create failed")
        nw_browser_set_queue(browser, queue)
        nw_browser_set_browse_results_changed_handler(browser) { _, result, _ ->
            if (result != null) report(result, queue, found)
        }
        nw_browser_start(browser)
        return BrowseHandle(browser)
    }

    private fun report(
        result: nw_browse_result_t,
        queue: dispatch_queue_t,
        found: (BonjourService, resolve: suspend () -> String?) -> Unit,
    ) {
        val endpoint = nw_browse_result_copy_endpoint(result) ?: return
        val name = nw_endpoint_get_bonjour_service_name(endpoint)?.toKString().orEmpty()
        found(BonjourService(name, txtOf(result))) { resolve(endpoint, queue) }
    }

    /** The TXT key/value pairs of a result. A key without a value maps to an empty string. */
    private fun txtOf(result: nw_browse_result_t): Map<String, String> {
        val record = nw_browse_result_copy_txt_record_object(result) ?: return emptyMap()
        val pairs = linkedMapOf<String, String>()
        nw_txt_record_apply(record) { key, found, value, length ->
            if (key != null) {
                pairs[key.toKString()] = when (found) {
                    nw_txt_record_find_key_non_empty_value ->
                        value?.reinterpret<ByteVar>()?.readBytes(length.toInt())?.decodeToString().orEmpty()

                    nw_txt_record_find_key_empty_value -> ""

                    else -> ""
                }
            }
            true
        }
        return pairs
    }

    /**
     * The `ip:port` of [endpoint], or `null`. Opens a plain TCP connection (no TLS), IPv4 only, and cancels it as soon
     * as the answer is known. `waiting` and `failed` both count as unreachable: a waiting connection never finishes.
     */
    private suspend fun resolve(endpoint: nw_endpoint_t, queue: dispatch_queue_t): String? {
        val answer = CompletableDeferred<String?>()
        val connection = nw_connection_create(endpoint, ipv4Parameters()) ?: return null
        nw_connection_set_queue(connection, queue)
        nw_connection_set_state_changed_handler(connection) { state, _ ->
            when (state) {
                nw_connection_state_ready -> answer.complete(addressOf(connection))

                nw_connection_state_waiting, nw_connection_state_failed, nw_connection_state_cancelled ->
                    answer.complete(null)

                else -> Unit
            }
        }
        nw_connection_start(connection)
        try {
            return withTimeoutOrNull(RESOLVE_MILLIS) { answer.await() }
        } finally {
            nw_connection_cancel(connection)
        }
    }

    /**
     * Plain TCP, IPv4 only. Built from `nw_parameters_create` plus a TCP option, not `nw_parameters_create_secure_tcp`
     * with `NW_PARAMETERS_DISABLE_PROTOCOL`: that constant is a block global the Kotlin binding does not pass on
     * correctly, and every connection made with it fails with "internal error".
     */
    private fun ipv4Parameters(): nw_parameters_t {
        val parameters = nw_parameters_create() ?: throw IOException("nw_parameters_create failed")
        val stack = nw_parameters_copy_default_protocol_stack(parameters)
        nw_protocol_stack_set_transport_protocol(stack, nw_tcp_create_options())
        val ip = nw_protocol_stack_copy_internet_protocol(stack)
        nw_ip_options_set_version(ip, nw_ip_version_4)
        return parameters
    }

    /** The remote address and port of a ready connection, in the `host:port` form [parseHostPort] reads. */
    private fun addressOf(connection: nw_connection_t): String? {
        val path = nw_connection_copy_current_path(connection) ?: return null
        val endpoint = nw_path_copy_effective_remote_endpoint(path) ?: return null
        val raw = nw_endpoint_copy_address_string(endpoint) ?: return null
        // A scoped link-local address (`fe80::1%en0`) is not a dialable literal: its scope is dropped.
        val host = try {
            raw.toKString().substringBefore('%')
        } finally {
            free(raw)
        }
        val port = nw_endpoint_get_port(endpoint).toInt()
        return HostPort(host, port).toString().takeIf { parseHostPort(it) != null }
    }

    /** Cancels the browser once, from any thread. */
    private class BrowseHandle(private val browser: nw_browser_t) : Closeable {
        private val cancelled = AtomicBoolean(false)

        override fun close() {
            if (cancelled.compareAndSet(expectedValue = false, newValue = true)) nw_browser_cancel(browser)
        }
    }

    private companion object {
        const val QUEUE_LABEL = "mediasync.bonjour"
        const val RESOLVE_MILLIS = 5_000L
    }
}
