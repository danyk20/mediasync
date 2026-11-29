/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
@file:OptIn(ExperimentalForeignApi::class)

package io.github.danyk20.mediasync.sync.android

import io.github.danyk20.mediasync.core.model.DeviceId
import io.github.danyk20.mediasync.sync.engine.LocalDevice
import io.github.danyk20.mediasync.sync.engine.PairingClient
import io.github.danyk20.mediasync.sync.engine.PairingDecision
import io.github.danyk20.mediasync.transport.lan.apple.AppleIdentityProvider
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toKString
import okio.ByteString
import okio.ByteString.Companion.decodeHex
import okio.FileSystem
import okio.IOException
import okio.Path.Companion.toPath
import okio.buffer
import platform.posix.getenv

/**
 * [NetworkLanLinks] against the JVM InteropServer (transport/lan-testing) that Gradle starts for this module. The
 * pairing case runs the producer's engine code (PairingClient) against the real JVM consumer session (`enginePort`).
 * Each case records `PASS <name>` in the results file when it passes; CI reads the file.
 */
class NetworkLanLinksTest {
    private val links = NetworkLanLinks(AppleIdentityProvider.forThisApp())

    @Test
    fun connectsToTheServerWhenItsIdIsExpected() {
        val server = interopInfo() ?: return
        links.connect(HostPort("127.0.0.1", server.port), server.pin, CONNECT_MILLIS).close()
        recordPass("connectsToTheServerWhenItsIdIsExpected")
    }

    @Test
    fun aWrongExpectedIdFailsWithAnIOException() {
        val server = interopInfo() ?: return
        assertFailsWith<IOException> {
            links.connect(HostPort("127.0.0.1", server.port), DeviceId.of(ByteArray(32) { 1 }), CONNECT_MILLIS)
        }
        recordPass("aWrongExpectedIdFailsWithAnIOException")
    }

    @Test
    fun aDirectLinkRouteIsRefused() {
        val server = interopInfo() ?: return
        assertFailsWith<IllegalArgumentException> {
            links.connect(HostPort("127.0.0.1", server.port), server.pin, CONNECT_MILLIS, via = object : LinkRoute {})
        }
        recordPass("aDirectLinkRouteIsRefused")
    }

    @Test
    fun pairingOverNetworkLanLinksIsAcceptedAndStoresThePin() {
        val server = interopInfo() ?: return
        val connection = links.connect(HostPort("127.0.0.1", server.enginePort), server.pin, CONNECT_MILLIS)
        val outcome = try {
            PairingClient(LocalDevice("iPhone interop", "interop")).pair(connection, server.token)
        } finally {
            connection.close()
        }
        assertEquals(PairingDecision.ACCEPTED, outcome.decision)
        assertEquals(server.pin, outcome.consumer?.id)
        recordPass("pairingOverNetworkLanLinksIsAcceptedAndStoresThePin")
    }
}

private const val CONNECT_MILLIS = 5_000

/** What the InteropServer wrote to `<INTEROP_DIR>/server.properties`. */
private class InteropInfo(val port: Int, val enginePort: Int, val pin: DeviceId, val token: ByteString)

/** The server's details, or `null` (after printing why) when the test was started without Gradle. */
private fun interopInfo(): InteropInfo? {
    val dir = getenv("INTEROP_DIR")?.toKString() ?: run {
        println(SKIP_REASON)
        return null
    }
    val text = FileSystem.SYSTEM.read("$dir/server.properties".toPath()) { readUtf8() }
    val properties = text.lines()
        .filter { '=' in it }
        .associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
    return InteropInfo(
        port = properties.getValue("port").toInt(),
        enginePort = properties.getValue("enginePort").toInt(),
        pin = DeviceId(properties.getValue("pin")),
        token = properties.getValue("token").decodeHex(),
    )
}

/** Appends `PASS <test>` to `<INTEROP_DIR>/interop-result.txt`. Nothing without the directory. */
private fun recordPass(test: String) {
    val dir = getenv("INTEROP_DIR")?.toKString() ?: return
    val sink = FileSystem.SYSTEM.appendingSink("$dir/interop-result.txt".toPath()).buffer()
    try {
        sink.writeUtf8("PASS $test\n")
    } finally {
        sink.close()
    }
}

private const val SKIP_REASON = "SKIPPED: INTEROP_DIR is not set; run this test through Gradle " +
    "(:sync:runtime:iosSimulatorArm64Test starts the JVM InteropServer)"
