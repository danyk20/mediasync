/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
@file:OptIn(ExperimentalForeignApi::class)

package io.github.danyk20.mediasync.sync.android

import io.github.danyk20.mediasync.sync.android.shim.ms_is_local_wifi_ipv4
import kotlinx.cinterop.ExperimentalForeignApi

/**
 * Whether the IPv4 literal [host] is on the subnet of an up, non-loopback Wi-Fi or Ethernet interface (`en*`) of this
 * phone: a receiver on the same Wi-Fi. IPv6 is not checked yet: it answers false.
 */
internal fun isOnLocalWifi(host: String): Boolean {
    val octets = ipv4Octets(host) ?: return false
    // The address as the kernel stores s_addr: its first octet is the lowest byte on a little-endian phone.
    val address = octets.foldIndexed(0u) { index, sum, octet -> sum or (octet.toUInt() shl (BYTE_BITS * index)) }
    return ms_is_local_wifi_ipv4(address) != 0
}

/** The four octets of an IPv4 literal, or `null` for anything else (IPv6, a name). */
private fun ipv4Octets(host: String): List<Int>? =
    if (':' in host || parseHostPort("$host:1") == null) null else host.split('.').map(String::toInt)

private const val BYTE_BITS = 8
