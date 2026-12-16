/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import java.io.File
import java.io.IOException
import java.nio.file.Path

/** What one in-app install is about: the verified download, the running app's launcher, and where helpers go. */
data class InstallRequest(val download: Path, val launcher: Path, val folder: Path, val pid: Long)

/** The result of a program run: its exit code and what it printed. */
data class Outcome(val exitCode: Int, val output: String)

/** Starts programs. A test replaces it to see the commands, without running them. Arguments are never shell text. */
interface ProcessRunner {
    /** Runs [command] to its end. */
    fun run(command: List<String>): Outcome

    /**
     * Starts [command] and returns at once: it keeps running after MediaSync quits. Its output goes to [log].
     * [extraEnvironment] is added to its environment (the update test puts a stand-in `open` first on its PATH).
     */
    fun detach(command: List<String>, log: File, extraEnvironment: Map<String, String> = emptyMap())
}

/** The system's own process runner. The app's environment marker of the jpackage launcher is left out of helpers. */
object SystemProcessRunner : ProcessRunner {
    override fun run(command: List<String>): Outcome {
        val process = ProcessBuilder(command).redirectErrorStream(true).apply { environment().remove(LAUNCHER_MARKER) }
            .start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        return Outcome(process.waitFor(), output)
    }

    override fun detach(command: List<String>, log: File, extraEnvironment: Map<String, String>) {
        ProcessBuilder(command).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.appendTo(log))
            .apply {
                environment().remove(LAUNCHER_MARKER)
                environment().putAll(extraEnvironment)
            }
            .start()
    }

    /** Set by the jpackage launcher; a helper started with it could behave like the launcher (docs/adr/0011). */
    private const val LAUNCHER_MARKER = "_JPACKAGE_LAUNCHER"
}

/** Installs a downloaded release on one kind of computer (docs/adr/0011-in-app-updates.md). */
interface DesktopInstaller {
    /** Whether this installer can update the app at [launcher] (`null` in a Gradle run: nothing is installed). */
    fun supports(launcher: Path?): Boolean

    /**
     * Checks the download and gets the update ready. Nothing is replaced yet: [Prepared.launch] starts the helper,
     * which waits for MediaSync to quit. Throws [IOException] when it can't.
     */
    fun prepare(request: InstallRequest): Prepared
}

/** The helper that installs the prepared update once MediaSync has quit. */
fun interface Prepared {
    /** Starts the helper detached. Call it right before MediaSync quits. */
    fun launch()
}

/** The update couldn't be prepared; [message] goes to the diagnostic log. */
class InstallFailed(message: String) : IOException(message)

/**
 * The `.app` folder that contains [launcher] (`/Applications/MediaSync.app`), or `null` if the launcher isn't in one.
 */
fun appBundleOf(launcher: Path): Path? = generateSequence(launcher.toAbsolutePath().parent) { it.parent }
    .firstOrNull { it.fileName?.toString()?.endsWith(".app") == true }

/** The helpers' output, in the updates folder. The next update replaces it. */
const val UPDATE_LOG = "update.log"
