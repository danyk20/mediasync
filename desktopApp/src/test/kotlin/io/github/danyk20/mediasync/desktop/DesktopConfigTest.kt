/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.core.model.DeviceRole
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermission
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** `mediasync config` on temporary graphs: each key for its role, the bad values, and show read back into set. */
class DesktopConfigTest {
    @TempDir
    lateinit var directory: Path

    private val graphs = TestGraphs()
    private var counter = 0

    @AfterEach
    fun shutDownGraphs() = graphs.shutDown()

    /** A computer with [role] on its own data folder: one graph per folder, as the app has one per data folder. */
    private fun config(role: DeviceRole?): DesktopConfig {
        val graph = graphs.create(directory.resolve("data-${counter++}"))
        runBlocking { role?.let { graph.settings.setRole(it) } }
        return DesktopConfig(graph.settings, graph.folders, graph.startAtLogin)
    }

    private fun run(config: DesktopConfig, request: ConfigRequest): ConfigResult = runBlocking { config.run(request) }

    private fun set(config: DesktopConfig, key: String, value: String) = run(config, ConfigRequest.Set(key, value))

    private fun shown(config: DesktopConfig): List<String> =
        (run(config, ConfigRequest.Show) as ConfigResult.Done).lines

    @Test
    fun theRoleIsSetOnceAndAgainOnlyTheSameWay() {
        val config = config(role = null)
        set(config, "role", "sender").shouldBeInstanceOf<ConfigResult.Done>()
        set(config, "role", "SENDER").shouldBeInstanceOf<ConfigResult.Done>()
        set(config, "role", "receiver").shouldBeInstanceOf<ConfigResult.Rejected>()
        set(config, "role", "robot").shouldBeInstanceOf<ConfigResult.Rejected>()
    }

    @Test
    fun aReceiverSetsItsScheduleAndBackupFolder() {
        val config = config(DeviceRole.CONSUMER)
        set(config, "schedule", "daily@03:00") shouldBe ConfigResult.Done(listOf("Schedule: daily@03:00"))
        set(config, "schedule", "hours:6@03:00").shouldBeInstanceOf<ConfigResult.Done>()
        set(config, "schedule", "charging").shouldBeInstanceOf<ConfigResult.Done>()
        set(config, "schedule", "daily@25:00").shouldBeInstanceOf<ConfigResult.Rejected>()
        set(config, "schedule", "hours:5@03:00").shouldBeInstanceOf<ConfigResult.Rejected>()

        val folder = Files.createDirectories(directory.resolve("backup"))
        set(config, "backup-folder", folder.toString()).shouldBeInstanceOf<ConfigResult.Done>()
        shown(config) shouldContain "backup-folder: $folder"
        set(config, "backup-folder", "none").shouldBeInstanceOf<ConfigResult.Done>()
        shown(config) shouldContain "backup-folder: none"
        set(config, "backup-folder", directory.resolve("missing").toString())
            .shouldBeInstanceOf<ConfigResult.Rejected>()
    }

    @Test
    fun aBackupFolderThatCannotBeWrittenIsRefused() {
        val config = config(DeviceRole.CONSUMER)
        val locked = Files.createDirectories(directory.resolve("locked"))
        val readOnly = setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_EXECUTE)
        val writable =
            setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE)
        Files.setPosixFilePermissions(locked, readOnly)
        try {
            // Where the process can write anyway (for example as root), the permissions say nothing: nothing to test.
            if (Files.isWritable(locked)) return
            val rejected = set(config, "backup-folder", locked.toString()) as ConfigResult.Rejected
            rejected.message shouldContain "Can't write to"
        } finally {
            Files.setPosixFilePermissions(locked, writable)
        }
    }

    @Test
    fun aSenderSetsItsPhotoDetailsAndSendingOrder() {
        val config = config(DeviceRole.PRODUCER)
        set(config, "photo-details", "remove-location").shouldBeInstanceOf<ConfigResult.Done>()
        shown(config) shouldContain "photo-details: remove-location"
        set(config, "photo-details", "remove-everything").shouldBeInstanceOf<ConfigResult.Rejected>()
        set(config, "sending-order", "automatic").shouldBeInstanceOf<ConfigResult.Done>()
        shown(config) shouldContain "sending-order: automatic"
    }

    @Test
    fun aSenderTurnsManualSyncOnlyOnAndOff() {
        val config = config(DeviceRole.PRODUCER)
        shown(config) shouldContain "manual-only: off"
        set(config, "manual-only", "on").shouldBeInstanceOf<ConfigResult.Done>()
        shown(config) shouldContain "manual-only: on"
        set(config, "manual-only", "maybe").shouldBeInstanceOf<ConfigResult.Rejected>()
        set(config, "manual-only", "off").shouldBeInstanceOf<ConfigResult.Done>()
        shown(config) shouldContain "manual-only: off"
    }

    @Test
    fun aSettingForTheOtherRoleIsRefusedWithTheRoleNeeded() {
        val receiver = config(DeviceRole.CONSUMER)
        val rejected = set(receiver, "photo-details", "keep-all") as ConfigResult.Rejected
        rejected.message shouldContain "for a sender computer"
        val sender = config(DeviceRole.PRODUCER)
        (set(sender, "schedule", "manual") as ConfigResult.Rejected).message shouldContain "for a receiver computer"
    }

    @Test
    fun withoutARoleTheRoleSettingsAskForOne() {
        val config = config(role = null)
        val rejected = set(config, "schedule", "manual") as ConfigResult.Rejected
        rejected.message shouldContain "Choose the role first"
    }

    @Test
    fun unknownKeysAndStartAtLoginWithoutAnInstalledCopyAreRefused() {
        val config = config(DeviceRole.CONSUMER)
        set(config, "colour", "blue").shouldBeInstanceOf<ConfigResult.Rejected>()
        set(config, "start-at-login", "maybe").shouldBeInstanceOf<ConfigResult.Rejected>()
        // Tests are not an installed copy: nothing is there to start at login.
        (set(config, "start-at-login", "on") as ConfigResult.Rejected).message shouldBe
            "Not installed: nothing to start"
    }

    @Test
    fun sourceFoldersAddListAndRemove() {
        val config = config(DeviceRole.PRODUCER)
        val photos = Files.createDirectories(directory.resolve("photos"))
        run(config, ConfigRequest.FolderAdd(photos.toString())).shouldBeInstanceOf<ConfigResult.Done>()
        run(config, ConfigRequest.FolderAdd(photos.toString())) shouldBe
            ConfigResult.Done(listOf("Already sending from $photos"))
        (run(config, ConfigRequest.FolderList) as ConfigResult.Done).lines shouldContain photos.toString()
        shown(config) shouldContain "source-folders:"

        run(config, ConfigRequest.FolderRemove(photos.toString())).shouldBeInstanceOf<ConfigResult.Done>()
        (run(config, ConfigRequest.FolderList) as ConfigResult.Done).lines.isEmpty() shouldBe true
        (run(config, ConfigRequest.FolderRemove(photos.toString())) as ConfigResult.Rejected).message shouldContain
            "Not in the list"
    }

    @Test
    fun aFolderThatIsNotThereCannotBeAdded() {
        val config = config(DeviceRole.PRODUCER)
        val missing = directory.resolve("missing").toString()
        (run(config, ConfigRequest.FolderAdd(missing)) as ConfigResult.Rejected).message shouldContain "Not a folder"
    }

    @Test
    fun whatShowPrintsCanBeSetAgainWithoutChange() {
        val config = config(DeviceRole.PRODUCER)
        val photos = Files.createDirectories(directory.resolve("photos"))
        run(config, ConfigRequest.FolderAdd(photos.toString()))
        set(config, "photo-details", "remove-all")
        set(config, "sending-order", "automatic")
        val before = shown(config)
        before shouldContain "role: sender"
        // Each `key: value` line of show is a setting `set` takes; the folder list and start-at-login are not re-set.
        before.filter { it.contains(": ") && !it.startsWith(" ") && !it.startsWith("start-at-login") }
            .forEach { line ->
                val (key, value) = line.split(": ", limit = 2)
                set(config, key, value).shouldBeInstanceOf<ConfigResult.Done>()
            }
        shown(config) shouldBe before
    }
}
