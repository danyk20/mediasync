/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.core.model.DeviceRole
import kotlinx.coroutines.flow.first

/** What `mediasync status` reports: the facts, before they are printed as text or as one line of JSON. */
data class StatusFacts(
    val version: String,
    val role: DeviceRole?,
    /** The tray's status line, e.g. "Last sync: today 14:02 · 12 received". */
    val status: String,
    /** A receiving computer: whether it listens for phones; `null` for a sending one. */
    val listening: Boolean?,
    val port: Int?,
    /** The paired devices' names: the sending phones of a receiving computer, or the receiving one of a sender. */
    val partners: List<String>,
    val backupFolder: String?,
    val waitingForKeychain: Boolean,
) {
    fun lines(): List<String> = buildList {
        add("MediaSync $version")
        add("Role: ${roleWord()}")
        add("Status: $status")
        if (waitingForKeychain) add(WAITING_LINE)
        if (role == DeviceRole.CONSUMER) {
            add(if (listening == true && port != null) "Listening on port $port" else "Not listening yet")
            add("Paired devices: ${partners.size}")
        }
        if (role == DeviceRole.PRODUCER) {
            add(if (partners.isEmpty()) "Paired with: nobody yet" else "Paired with: ${partners.joinToString()}")
        }
        backupFolder?.let { add("Backup folder: $it") }
    }

    /** One line of JSON, with the same facts under stable names (`null` where a fact does not apply). */
    fun json(): String = listOf(
        "version" to jsonString(version),
        "role" to (role?.let { jsonString(if (it == DeviceRole.CONSUMER) "receiver" else "sender") } ?: "null"),
        "status" to jsonString(status),
        "listening" to (listening?.toString() ?: "null"),
        "port" to (port?.toString() ?: "null"),
        "paired" to partners.size.toString(),
        "backupFolder" to (backupFolder?.let(::jsonString) ?: "null"),
        "waitingForKeychain" to waitingForKeychain.toString(),
    ).joinToString(separator = ",", prefix = "{", postfix = "}") { (key, value) -> "\"$key\":$value" }

    private fun roleWord(): String = when (role) {
        DeviceRole.PRODUCER -> "sending"
        DeviceRole.CONSUMER -> "receiving"
        null -> "not chosen yet"
    }

    private companion object {
        const val WAITING_LINE = "Waiting for the keychain to unlock"
    }
}

/** The facts of this computer, read from the running app's graph. */
internal suspend fun DesktopGraph.statusFacts(): StatusFacts {
    val role = settings.role.first()
    val receiverState = receiver.state.value
    val waiting = (receiving.state.value ?: sending.state.value) == StartState.WAITING_FOR_KEYCHAIN
    val partners = when (role) {
        DeviceRole.PRODUCER -> listOfNotNull(peerStore.consumer()?.name)
        DeviceRole.CONSUMER -> peerStore.producers().map { it.name }
        null -> emptyList()
    }
    return StatusFacts(
        version = AppVersion.current,
        role = role,
        status = trayStatusFlow(role == DeviceRole.PRODUCER).first().englishText(),
        listening = if (role == DeviceRole.CONSUMER) receiverState.listening else null,
        port = if (role == DeviceRole.CONSUMER) receiverState.port else null,
        partners = partners,
        backupFolder = if (role == DeviceRole.CONSUMER) settings.backupFolder.first() else null,
        waitingForKeychain = waiting,
    )
}

/** [text] as a JSON string literal: quotes, backslashes and control characters escaped; other text as it is. */
internal fun jsonString(text: String): String = buildString {
    append('"')
    text.forEach { c ->
        when {
            c == '"' -> append("\\\"")
            c == '\\' -> append("\\\\")
            c == '\n' -> append("\\n")
            c == '\r' -> append("\\r")
            c == '\t' -> append("\\t")
            c < ' ' -> append("\\u%04x".format(c.code))
            else -> append(c)
        }
    }
    append('"')
}
