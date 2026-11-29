/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
@file:OptIn(ExperimentalForeignApi::class, ExperimentalAtomicApi::class)

package io.github.danyk20.mediasync.platform.ios

import io.github.danyk20.mediasync.sync.android.parseHostPort
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import platform.Network.nw_advertise_descriptor_create_bonjour_service
import platform.Network.nw_advertise_descriptor_set_txt_record_object
import platform.Network.nw_connection_set_queue
import platform.Network.nw_connection_start
import platform.Network.nw_connection_t
import platform.Network.nw_listener_cancel
import platform.Network.nw_listener_create_with_port
import platform.Network.nw_listener_set_advertise_descriptor
import platform.Network.nw_listener_set_new_connection_handler
import platform.Network.nw_listener_set_queue
import platform.Network.nw_listener_start
import platform.Network.nw_parameters_copy_default_protocol_stack
import platform.Network.nw_parameters_create
import platform.Network.nw_protocol_stack_set_transport_protocol
import platform.Network.nw_tcp_create_options
import platform.Network.nw_txt_record_create_dictionary
import platform.Network.nw_txt_record_set_key
import platform.darwin.dispatch_queue_create

/** The real browser against a real advertiser on the Simulator's loopback: found, TXT read, and resolved. */
class NwBonjourLoopbackTest {
    @Test
    fun findsAndResolvesAnAdvertisedService(): Unit = runBlocking {
        val queue = dispatch_queue_create("mediasync.test.listener", null)
        val parameters = nw_parameters_create()
        nw_protocol_stack_set_transport_protocol(
            nw_parameters_copy_default_protocol_stack(parameters),
            nw_tcp_create_options(),
        )
        val listener = nw_listener_create_with_port("0", parameters)
        assertNotNull(listener)
        val accepted = mutableListOf<nw_connection_t>()
        val descriptor = nw_advertise_descriptor_create_bonjour_service("MediaSyncLoopback", TYPE, null)
        val txt = nw_txt_record_create_dictionary()
        val idBytes = "test-id".encodeToByteArray().toUByteArray()
        idBytes.usePinned { nw_txt_record_set_key(txt, "id", it.addressOf(0), idBytes.size.toULong()) }
        nw_advertise_descriptor_set_txt_record_object(descriptor, txt)
        nw_listener_set_advertise_descriptor(listener, descriptor)
        nw_listener_set_queue(listener, queue)
        nw_listener_set_new_connection_handler(listener) { connection ->
            if (connection != null) {
                accepted += connection
                nw_connection_set_queue(connection, queue)
                nw_connection_start(connection)
            }
        }
        nw_listener_start(listener)

        val foundTxt = AtomicReference<Map<String, String>?>(null)
        val resolver = AtomicReference<(suspend () -> String?)?>(null)
        val handle = NwBonjourBrowser().browse(TYPE) { service, resolve ->
            if (service.name == "MediaSyncLoopback") {
                foundTxt.store(service.txt)
                resolver.store(resolve)
            }
        }
        try {
            withTimeout(20_000) { while (resolver.load() == null) delay(100) }
            assertEquals("test-id", foundTxt.load()?.get("id"))
            val address = resolver.load()!!.invoke()
            assertNotNull(address)
            assertNotNull(parseHostPort(address))
        } finally {
            handle.close()
            nw_listener_cancel(listener)
        }
    }

    private companion object {
        const val TYPE = "_mediasync._tcp"
    }
}
