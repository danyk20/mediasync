/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.desktop

/**
 * The WLAN profile that makes Windows join a WPA2 network with a passphrase by itself, as `netsh wlan add profile`
 * reads it. The profile is manual: Windows joins it only when asked, and forgets it when it's deleted. It holds the
 * passphrase, so it's written to a file only for as long as `netsh` needs it.
 */
fun wlanProfileXml(ssid: String, passphrase: String): String {
    val name = xmlEscape(ssid)
    val hex = ssid.toByteArray(Charsets.UTF_8).joinToString("") { "%02X".format(it.toInt() and BYTE_MASK) }
    return """
        <?xml version="1.0"?>
        <WLANProfile xmlns="http://www.microsoft.com/networking/WLAN/profile/v1">
          <name>$name</name>
          <SSIDConfig>
            <SSID>
              <hex>$hex</hex>
              <name>$name</name>
            </SSID>
          </SSIDConfig>
          <connectionType>ESS</connectionType>
          <connectionMode>manual</connectionMode>
          <MSM>
            <security>
              <authEncryption>
                <authentication>WPA2PSK</authentication>
                <encryption>AES</encryption>
                <useOneX>false</useOneX>
              </authEncryption>
              <sharedKey>
                <keyType>passPhrase</keyType>
                <protected>false</protected>
                <keyMaterial>${xmlEscape(passphrase)}</keyMaterial>
              </sharedKey>
            </security>
          </MSM>
        </WLANProfile>
    """.trimIndent()
}

private fun xmlEscape(text: String): String = text
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")
    .replace("'", "&apos;")

/** Whether [address] is in the subnet of [other] with [prefix] bits; false for anything that isn't IPv4. */
fun inSubnet(address: String, other: String, prefix: Int): Boolean {
    val a = ipv4Value(address) ?: return false
    val b = ipv4Value(other) ?: return false
    val mask = if (prefix <= 0) 0 else -1 shl (IPV4_BITS - prefix)
    return (a and mask) == (b and mask)
}

/**
 * The gateway of [address]'s network, which a Wi-Fi Direct group owner is for its clients (`192.168.49.1` for a client
 * at `192.168.49.7`): for a link whose owner's address isn't known.
 */
fun guessGateway(address: String): String = address.substringBeforeLast('.') + ".1"

private fun ipv4Value(text: String): Int? {
    val octets = text.split('.').map { part -> part.toIntOrNull()?.takeIf { it in 0..BYTE_MASK } ?: return null }
    if (octets.size != IPV4_PARTS) return null
    return octets.fold(0) { value, octet -> (value shl BYTE_BITS) or octet }
}

private const val BYTE_MASK = 0xFF
private const val BYTE_BITS = 8
private const val IPV4_PARTS = 4
private const val IPV4_BITS = 32
