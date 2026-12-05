/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * Pairing keys can't be restored from a backup, so the database, shared preferences and settings DataStore
 * must be excluded too. Otherwise a restored phone looks paired while every peer rejects it.
 */
class BackupRulesTest {

    @Test
    fun `data extraction rules exclude the pairing state from cloud backup and device transfer`() {
        val root = parse("src/main/res/xml/data_extraction_rules.xml")
        assertExcludes(root, "cloud-backup")
        assertExcludes(root, "device-transfer")
    }

    @Test
    fun `full backup rules exclude the pairing state`() {
        val root = parse("src/main/res/xml/backup_rules.xml")
        assertExcludes(root, "full-backup-content")
    }

    private fun parse(path: String): Element = DocumentBuilderFactory.newInstance()
        .newDocumentBuilder()
        .parse(File(path))
        .documentElement

    private fun assertExcludes(root: Element, section: String) {
        val element = if (root.tagName == section) {
            root
        } else {
            val found = root.getElementsByTagName(section)
            assertEquals("expected one <$section> section", 1, found.length)
            found.item(0) as Element
        }
        val excludes = element.getElementsByTagName("exclude")
        val pairs = (0 until excludes.length).map { i ->
            val exclude = excludes.item(i) as Element
            exclude.getAttribute("domain") to exclude.getAttribute("path")
        }
        for (expected in listOf("database" to ".", "sharedpref" to ".", "file" to "datastore/")) {
            assertTrue("<$section> must exclude domain=${expected.first} path=${expected.second}", expected in pairs)
        }
    }
}
