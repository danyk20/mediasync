/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.kotest.matchers.shouldBe
import java.io.File
import java.nio.file.Files
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/**
 * Runs the real mac-update.sh on temporary folders. A dead PID means "MediaSync has quit"; `open` is a stand-in on PATH
 * that writes down what it was asked to open. Paths with spaces and quotes go in as arguments, as the app passes them.
 */
class MacUpdateScriptTest {
    @TempDir
    lateinit var folder: File

    private lateinit var script: File
    private lateinit var openLog: File
    private lateinit var bin: File

    @BeforeEach
    fun setUp() {
        assumeTrue(!System.getProperty("os.name").startsWith("Windows"))
        script = File(folder, "mac-update.sh")
        script.writeBytes(
            MacUpdateScriptTest::class.java.getResourceAsStream("/update/mac-update.sh")!!.use { it.readBytes() },
        )
        bin = File(folder, "bin").apply { mkdirs() }
        openLog = File(folder, "open.log")
        File(bin, "open").apply {
            writeText("#!/bin/sh\necho \"\$1\" >> \"${openLog.absolutePath}\"\n")
            setExecutable(true)
        }
    }

    /** `Apps/My "Media" Sync.app`, with a marker file saying which version it is. */
    private fun installed(version: String): File = File(folder, "Apps/My \"Media\" Sync.app").apply {
        mkdirs()
        File(this, "version").writeText(version)
    }

    private fun staging(): File = File(folder, "Apps/.MediaSync-update")

    private fun deadPid(): Long = ProcessBuilder("/bin/sh", "-c", "exit 0").start().also { it.waitFor() }.pid()

    private fun run(vararg arguments: String): Int {
        val process = ProcessBuilder(listOf("/bin/sh", script.absolutePath) + arguments)
            .redirectErrorStream(true)
            .redirectOutput(File(folder, "script.log"))
            .apply { environment()["PATH"] = "${bin.absolutePath}:${System.getenv("PATH")}" }
            .start()
        return process.waitFor()
    }

    @Test
    fun theNewAppReplacesTheOldOneAndIsOpened() {
        val app = installed("old")
        staging().mkdirs()
        val new = File(staging(), "MediaSync.app").apply {
            mkdirs()
            File(this, "version").writeText("new")
        }

        run(deadPid().toString(), app.absolutePath, new.absolutePath, staging().absolutePath) shouldBe 0

        File(app, "version").readText() shouldBe "new"
        staging().exists() shouldBe false
        openLog.readText().trim() shouldBe app.absolutePath
    }

    @Test
    fun anAppThatCannotBeSwappedInComesBackAndIsOpened() {
        val app = installed("old")
        staging().mkdirs()
        val missing = File(staging(), "MediaSync.app")

        run(deadPid().toString(), app.absolutePath, missing.absolutePath, staging().absolutePath) shouldBe 0

        File(app, "version").readText() shouldBe "old"
        openLog.readText().trim() shouldBe app.absolutePath
    }

    @Test
    fun aLiveMediaSyncIsWaitedFor() {
        val app = installed("old")
        staging().mkdirs()
        val new = File(staging(), "MediaSync.app").apply {
            mkdirs()
            File(this, "version").writeText("new")
        }
        val quitting = ProcessBuilder("/bin/sh", "-c", "sleep 1").start()

        run(quitting.pid().toString(), app.absolutePath, new.absolutePath, staging().absolutePath) shouldBe 0

        quitting.isAlive shouldBe false
        File(app, "version").readText() shouldBe "new"
    }

    @Test
    fun theTemporaryFilesAreRemovedAfterTheSwap() {
        val app = installed("old")
        staging().mkdirs()
        File(staging(), "MediaSync.app").mkdirs()
        Files.isDirectory(staging().toPath()) shouldBe true

        val new = File(staging(), "MediaSync.app")
        run(deadPid().toString(), app.absolutePath, new.absolutePath, staging().absolutePath)

        staging().exists() shouldBe false
    }
}
