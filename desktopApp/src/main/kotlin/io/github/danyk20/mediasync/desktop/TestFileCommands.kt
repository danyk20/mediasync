/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.core.model.DeviceRole
import io.github.danyk20.mediasync.core.model.TestFileSize
import io.github.danyk20.mediasync.sync.engine.TestFileOutcome
import java.util.Locale
import kotlinx.coroutines.flow.first

/** `mediasync test-file`: the test file of a sending computer, as the window's Diagnostics takes it. */
class TestFileCommands(private val graph: DesktopGraph) {
    suspend fun run(request: TestFileRequest, output: ControlOutput): Int {
        if (graph.settings.role.first() != DeviceRole.PRODUCER) {
            output.err(ONLY_SENDER)
            return CliExit.FAILED
        }
        return when (request) {
            is TestFileRequest.Add -> add(request.size, output)
            TestFileRequest.Remove -> remove(output)
            TestFileRequest.Result -> result(output)
        }
    }

    private fun add(size: String, output: ControlOutput): Int {
        val bytes = ByteSizeParser.parse(size)
        if (bytes == null) {
            output.err("Not a size: $size. Use 10 (MB), 10k, 5m or 1g")
            return CliExit.FAILED
        }
        if (bytes < TestFileSize.MIN_BYTES || bytes > TestFileSize.MAX_BYTES) {
            output.err(
                "A test file is ${megabytes(TestFileSize.MIN_BYTES)} MB to ${megabytes(TestFileSize.MAX_BYTES)} MB",
            )
            return CliExit.FAILED
        }
        graph.testFiles.add(bytes)
        output.out(
            "Test file of ${megabytes(bytes)} MB added; it goes first in the next sync (mediasync sync-now)",
        )
        return CliExit.OK
    }

    private fun remove(output: ControlOutput): Int {
        val waiting = graph.testFiles.state.value.waiting
        graph.testFiles.remove()
        output.out(if (waiting == null) "No test file was waiting" else "The waiting test file is removed")
        return CliExit.OK
    }

    private fun result(output: ControlOutput): Int {
        val state = graph.testFiles.state.value
        state.waiting?.let { output.out("Waiting to be sent: ${megabytes(it.size)} MB") }
        state.problem?.let { output.out("Not sent yet: ${it.name.lowercase().replace('_', ' ')}") }
        state.last?.let { output.out(describe(it)) }
        if (state.waiting == null && state.last == null) output.out("No test file yet")
        return CliExit.OK
    }

    private fun describe(outcome: TestFileOutcome): String = String.format(
        Locale.ROOT,
        "Last test file: %s, %.2f MB in %.1f s (%.1f MB/s) over %s",
        outcome.status.name.lowercase().replace('_', ' '),
        megabytes(outcome.bytes),
        outcome.micros / MICROS_PER_SECOND,
        outcome.megabytesPerSecond,
        outcome.path.name.lowercase(),
    )

    private fun megabytes(bytes: Long): String = String.format(Locale.ROOT, "%.2f", bytes / BYTES_PER_MB)

    private companion object {
        const val ONLY_SENDER = "Only a sending computer takes a test file"
        const val BYTES_PER_MB = 1024.0 * 1024.0
        const val MICROS_PER_SECOND = 1_000_000.0
    }
}
