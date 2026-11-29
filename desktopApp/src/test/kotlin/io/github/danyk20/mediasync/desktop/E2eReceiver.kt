/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.core.model.DeviceRole
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlin.io.path.readBytes
import kotlin.system.exitProcess
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The receiving side of the iPhone end-to-end test (scripts/ios-e2e.sh): a computer that listens on loopback, shows
 * its pairing link in `<workdir>/link.txt`, accepts the iPhone's pairing, and waits until [expectedFiles] photos have
 * been received. Then it writes `<workdir>/done.txt` (each received file with its SHA-256) and exits 0; at the timeout
 * it exits 1.
 *
 * Usage: `E2eReceiver <workdir> <expectedFiles> <timeoutSeconds>`, run by `:desktopApp:runE2eReceiver`.
 */
fun main(args: Array<String>) {
    require(args.size == 3) { "Usage: E2eReceiver <workdir> <expectedFiles> <timeoutSeconds>" }
    val workdir = Path.of(args[0]).toAbsolutePath()
    val expectedFiles = args[1].toInt()
    val timeoutSeconds = args[2].toLong()
    Files.createDirectories(workdir)
    exitProcess(runReceiver(workdir, expectedFiles, timeoutSeconds))
}

/** Runs the receiver and returns its exit code: 0 when every expected file arrived, 1 at the timeout. */
private fun runReceiver(workdir: Path, expectedFiles: Int, timeoutSeconds: Long): Int {
    val graphs = TestGraphs()
    try {
        val graph = graphs.create(workdir, loopback = true)
        return runBlocking {
            graph.settings.setRole(DeviceRole.CONSUMER)
            graph.receiver.hold("e2e")
            val listening = withTimeoutOrNull(LISTEN_TIMEOUT_MILLIS) { graph.receiver.state.first { it.listening } }
            if (listening == null) {
                println("ERROR the receiver did not start listening")
                return@runBlocking 1
            }
            val link = graph.receiver.openPairing()?.toString()
            if (link == null) {
                println("ERROR no pairing link")
                return@runBlocking 1
            }
            writeAtomically(workdir.resolve("link.txt"), link)
            println("LINK ready")

            val deadline = System.currentTimeMillis() + timeoutSeconds * MILLIS_PER_SECOND
            var lastCount = -1
            while (System.currentTimeMillis() < deadline) {
                // The iPhone's pairing waits for the user's yes here: the test accepts it.
                graph.receiver.pendingApproval.first()?.accept()
                val count = graph.database.receivedItemDao().observeCount().first()
                if (count != lastCount) {
                    println("RECEIVED $count")
                    lastCount = count
                }
                if (count >= expectedFiles) {
                    writeAtomically(workdir.resolve("done.txt"), inboxListing(graph.paths.inbox))
                    println("DONE $count")
                    return@runBlocking 0
                }
                delay(POLL_MILLIS)
            }
            println("TIMEOUT after $timeoutSeconds s with $lastCount of $expectedFiles")
            1
        }
    } finally {
        graphs.shutDown()
    }
}

/** Each file in the inbox as `<sha256>  <path inside the inbox>`, one per line, sorted. */
private fun inboxListing(inbox: Path): String = Files.walk(inbox).use { walk ->
    walk.filter { Files.isRegularFile(it) }
        .toList()
        .map { file ->
            val digest = MessageDigest.getInstance("SHA-256").digest(file.readBytes())
            "${digest.joinToString("") { "%02x".format(it) }}  ${inbox.relativize(file)}"
        }
        .sorted()
        .joinToString("\n", postfix = "\n")
}

/** Writes [text] to a temporary file and renames it, so a reader never sees half of it. */
private fun writeAtomically(target: Path, text: String) {
    val temporary = target.resolveSibling("${target.fileName}.tmp")
    Files.writeString(temporary, text)
    Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
}

private const val LISTEN_TIMEOUT_MILLIS = 60_000L
private const val MILLIS_PER_SECOND = 1_000L
private const val POLL_MILLIS = 500L
