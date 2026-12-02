/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.core.datastore.SettingsRepository
import io.github.danyk20.mediasync.core.model.DeviceRole
import io.github.danyk20.mediasync.core.model.PhotoDetails
import io.github.danyk20.mediasync.core.model.SendingOrder
import io.github.danyk20.mediasync.core.model.SyncSchedule
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlinx.coroutines.flow.first

/** What a `config` request answers: lines for the output, or a rejection (exit 1). */
sealed interface ConfigResult {
    data class Done(val lines: List<String>) : ConfigResult

    data class Rejected(val message: String) : ConfigResult
}

/**
 * The settings `mediasync config` reads and sets. The running copy and the offline path use the same class, so the
 * values, their spellings and their rules are one thing. Keys are kebab-case; values are matched ignoring case.
 */
class DesktopConfig(
    private val settings: SettingsRepository,
    private val folders: DesktopFolders,
    private val startAtLogin: DesktopStartAtLogin,
) {
    suspend fun run(request: ConfigRequest): ConfigResult = when (request) {
        ConfigRequest.Show -> ConfigResult.Done(show())
        is ConfigRequest.Set -> set(request.key, request.value)
        ConfigRequest.FolderList -> folderList()
        is ConfigRequest.FolderAdd -> addFolder(request.path)
        is ConfigRequest.FolderRemove -> removeFolder(request.path)
        is ConfigRequest.Invalid -> ConfigResult.Rejected(request.message)
    }

    /** Every setting that applies to the role, one `key: value` line each; `source-folders:` lists the folders. */
    private suspend fun show(): List<String> {
        val role = settings.role.first()
        return buildList {
            add("role: ${roleWord(role)}")
            add("start-at-login: ${onOff(startAtLogin.state().on)}")
            if (role == DeviceRole.CONSUMER) {
                add("backup-folder: ${settings.backupFolder.first() ?: NONE}")
                add("schedule: ${settings.syncSchedule.first().encode()}")
            }
            if (role == DeviceRole.PRODUCER) {
                add("photo-details: ${spelling(settings.photoDetails.first())}")
                add("sending-order: ${spelling(settings.sendingOrder.first())}")
                add("manual-only: ${onOff(settings.manualSyncOnly.first())}")
                add("source-folders:")
                folders.chosen().map { it.toString() }.sorted().forEach { add("  $it") }
            }
        }
    }

    private suspend fun set(key: String, value: String): ConfigResult = when (key) {
        ROLE -> setRole(value.trim())
        BACKUP_FOLDER -> setBackupFolder(value.trim())
        SCHEDULE -> setSchedule(value.trim())
        START_AT_LOGIN -> setStartAtLogin(value.trim())
        PHOTO_DETAILS -> setPhotoDetails(value.trim())
        SENDING_ORDER -> setSendingOrder(value.trim())
        MANUAL_ONLY -> setManualOnly(value.trim())
        SOURCE_FOLDERS -> ConfigResult.Rejected("Use: mediasync config source-folders list|add <path>|remove <path>")
        else -> ConfigResult.Rejected("Unknown setting: $key. Settings: ${KEYS.joinToString()}")
    }

    private suspend fun setRole(value: String): ConfigResult {
        val wanted = when (value.lowercase()) {
            SENDER -> DeviceRole.PRODUCER
            RECEIVER -> DeviceRole.CONSUMER
            else -> return ConfigResult.Rejected("role is sender or receiver")
        }
        val current = settings.role.first()
        return when (current) {
            null -> {
                settings.setRole(wanted)
                ConfigResult.Done(listOf("Role: ${roleWord(wanted)}"))
            }

            wanted -> ConfigResult.Done(listOf("Role: ${roleWord(wanted)} (already)"))

            else -> ConfigResult.Rejected(
                "The role is already ${roleWord(current)}. Changing it needs a reset: " +
                    "Reset MediaSync in the app.",
            )
        }
    }

    @Suppress("ReturnCount")
    private suspend fun setBackupFolder(value: String): ConfigResult {
        needs(DeviceRole.CONSUMER, BACKUP_FOLDER)?.let { return it }
        if (value.equals(NONE, ignoreCase = true)) {
            settings.setBackupFolder(null)
            return ConfigResult.Done(listOf("Backup folder: none"))
        }
        val folder = normalized(value)
        if (!Files.isDirectory(folder)) return ConfigResult.Rejected("Not a folder: $value")
        if (!Files.isWritable(folder)) return ConfigResult.Rejected("Can't write to $folder")
        settings.setBackupFolder(folder.toString())
        return ConfigResult.Done(listOf("Backup folder: $folder"))
    }

    private suspend fun setSchedule(value: String): ConfigResult {
        needs(DeviceRole.CONSUMER, SCHEDULE)?.let { return it }
        val schedule = listOf(value, value.lowercase(), value.uppercase())
            .firstNotNullOfOrNull(SyncSchedule::decode)
            ?: return ConfigResult.Rejected(SCHEDULE_FORMATS)
        settings.setSyncSchedule(schedule)
        return ConfigResult.Done(listOf("Schedule: ${schedule.encode()}"))
    }

    private suspend fun setStartAtLogin(value: String): ConfigResult {
        val on = when (value.lowercase()) {
            ON -> true
            OFF -> false
            else -> return ConfigResult.Rejected("start-at-login is on or off")
        }
        val state = startAtLogin.set(on)
        if (!state.canChange) return ConfigResult.Rejected("Not installed: nothing to start")
        return ConfigResult.Done(listOf("Start at login: ${onOff(state.on)}"))
    }

    private suspend fun setPhotoDetails(value: String): ConfigResult {
        needs(DeviceRole.PRODUCER, PHOTO_DETAILS)?.let { return it }
        val details = PhotoDetails.entries.firstOrNull { spelling(it) == value.lowercase() }
            ?: return ConfigResult.Rejected(
                "photo-details is one of: ${PhotoDetails.entries.joinToString {
                    spelling(it)
                }}",
            )
        settings.setPhotoDetails(details)
        return ConfigResult.Done(listOf("Photo details: ${spelling(details)}"))
    }

    private suspend fun setSendingOrder(value: String): ConfigResult {
        needs(DeviceRole.PRODUCER, SENDING_ORDER)?.let { return it }
        val order = SendingOrder.entries.firstOrNull { spelling(it) == value.lowercase() }
            ?: return ConfigResult.Rejected(
                "sending-order is one of: ${SendingOrder.entries.joinToString {
                    spelling(it)
                }}",
            )
        settings.setSendingOrder(order)
        return ConfigResult.Done(listOf("Sending order: ${spelling(order)}"))
    }

    private suspend fun setManualOnly(value: String): ConfigResult {
        needs(DeviceRole.PRODUCER, MANUAL_ONLY)?.let { return it }
        val on = when (value.lowercase()) {
            ON -> true
            OFF -> false
            else -> return ConfigResult.Rejected("manual-only is on or off")
        }
        settings.setManualSyncOnly(on)
        return ConfigResult.Done(listOf("Manual sync only: ${onOff(on)}"))
    }

    private suspend fun folderList(): ConfigResult {
        needs(DeviceRole.PRODUCER, SOURCE_FOLDERS)?.let { return it }
        return ConfigResult.Done(folders.chosen().map { it.toString() }.sorted())
    }

    @Suppress("ReturnCount")
    private suspend fun addFolder(value: String): ConfigResult {
        needs(DeviceRole.PRODUCER, SOURCE_FOLDERS)?.let { return it }
        val folder = normalized(value)
        if (!Files.isDirectory(folder)) return ConfigResult.Rejected("Not a folder: $value")
        if (folder in folders.chosen()) return ConfigResult.Done(listOf("Already sending from $folder"))
        folders.add(folder)
        return ConfigResult.Done(listOf("Sending from $folder"))
    }

    private suspend fun removeFolder(value: String): ConfigResult {
        needs(DeviceRole.PRODUCER, SOURCE_FOLDERS)?.let { return it }
        val folder = normalized(value)
        if (folder !in folders.chosen()) return ConfigResult.Rejected("Not in the list: $folder")
        folders.remove(folder)
        return ConfigResult.Done(listOf("Removed $folder"))
    }

    /** A rejection when this computer is not [role] (the setting belongs to that role), else `null`. */
    private suspend fun needs(role: DeviceRole, key: String): ConfigResult.Rejected? {
        val current = settings.role.first()
        if (current == role) return null
        val word = roleWord(role)
        val hint = if (current == null) "Choose the role first: mediasync config set role ${roleKey(role)}" else ""
        return ConfigResult.Rejected("$key is for a $word computer. $hint".trim())
    }

    private fun normalized(value: String): Path = Paths.get(value).toAbsolutePath().normalize()

    companion object {
        const val ROLE = "role"
        const val BACKUP_FOLDER = "backup-folder"
        const val SCHEDULE = "schedule"
        const val START_AT_LOGIN = "start-at-login"
        const val PHOTO_DETAILS = "photo-details"
        const val SENDING_ORDER = "sending-order"
        const val MANUAL_ONLY = "manual-only"
        const val SOURCE_FOLDERS = "source-folders"
        private const val SENDER = "sender"
        private const val RECEIVER = "receiver"
        private const val NONE = "none"
        private const val ON = "on"
        private const val OFF = "off"
        private const val NOT_CHOSEN = "none"
        private val KEYS =
            listOf(ROLE, BACKUP_FOLDER, SCHEDULE, START_AT_LOGIN, PHOTO_DETAILS, SENDING_ORDER, MANUAL_ONLY)
        private const val SCHEDULE_FORMATS =
            "schedule is daily@03:00, hours:2|4|6|12@03:00, days:2|3@03:00, weekly:MONDAY@03:00, charging or manual"

        /** The word for a role, as `config show` and the messages write it. */
        fun roleWord(role: DeviceRole?): String = when (role) {
            DeviceRole.PRODUCER -> "sender"
            DeviceRole.CONSUMER -> "receiver"
            null -> NOT_CHOSEN
        }

        private fun roleKey(role: DeviceRole): String = roleWord(role)

        private fun onOff(on: Boolean) = if (on) ON else OFF

        /** A setting's value as the command line writes and accepts it: `newest-first`, `keep-all`. */
        private fun spelling(value: Enum<*>): String = value.name.lowercase().replace('_', '-')
    }
}
