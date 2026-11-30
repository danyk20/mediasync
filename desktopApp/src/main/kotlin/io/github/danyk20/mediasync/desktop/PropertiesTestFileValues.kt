/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.sync.android.TestFileValues
import io.github.danyk20.mediasync.sync.android.TestFileValuesEditor
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.Properties

/**
 * The test file's few values on the computer, in [file] ([AppPaths.testFile]), rewritten whole on each change. A file
 * that cannot be read counts as nothing stored; a change that cannot be written is kept in memory until the app quits.
 */
class PropertiesTestFileValues(private val file: Path) : TestFileValues {
    private var properties: Properties = read()

    @Synchronized
    override fun getLong(key: String, default: Long): Long = properties.getProperty(key)?.toLongOrNull() ?: default

    @Synchronized
    override fun getString(key: String): String? = properties.getProperty(key)

    @Synchronized
    override fun edit(change: TestFileValuesEditor.() -> Unit) {
        val next = Properties().apply { putAll(properties) }
        Editor(next).change()
        try {
            write(next)
        } catch (_: IOException) {
            // Kept in memory: the next change writes the file again.
        }
        properties = next
    }

    private fun read(): Properties = runCatching {
        Properties().apply { if (Files.isRegularFile(file)) Files.newBufferedReader(file).use(::load) }
    }.getOrDefault(Properties())

    private fun write(properties: Properties) {
        Files.createDirectories(file.parent)
        val temporary = Files.createTempFile(file.parent, file.fileName.toString(), ".tmp")
        try {
            Files.newBufferedWriter(temporary).use { properties.store(it, null) }
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    private class Editor(private val properties: Properties) : TestFileValuesEditor {
        override fun putLong(key: String, value: Long) {
            properties.setProperty(key, value.toString())
        }

        override fun putString(key: String, value: String) {
            properties.setProperty(key, value)
        }

        override fun remove(key: String) {
            properties.remove(key)
        }
    }
}
