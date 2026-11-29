/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios

import okio.FileSystem
import okio.Path.Companion.toPath

private const val CURRENT_LOG = "diagnostics.log"
private val NUMBERED_LOG = Regex("""diagnostics\.(\d+)\.log""")

/**
 * The diagnostic log kept in [directory] (the rolling files of `FileDiagnosticLog`), as one text, oldest entries first:
 * the numbered files in order, then the current one. Empty when there is no log yet.
 */
fun readDiagnostics(directory: String): String {
    val fileSystem = FileSystem.SYSTEM
    val folder = directory.toPath()
    val names = fileSystem.listOrNull(folder).orEmpty().map { it.name }
    val numbered = names
        .mapNotNull { name -> NUMBERED_LOG.matchEntire(name)?.let { match -> match.groupValues[1].toLong() to name } }
        .sortedBy { it.first }
        .map { it.second }
    return (numbered + CURRENT_LOG).joinToString("") { name ->
        val file = folder / name
        if (fileSystem.exists(file)) fileSystem.read(file) { readUtf8() } else ""
    }
}
