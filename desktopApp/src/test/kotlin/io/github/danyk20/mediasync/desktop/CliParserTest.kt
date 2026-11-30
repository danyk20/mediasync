/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Test

/** Every command line form, and that a pairing link is only a link when it parses. */
class CliParserTest {
    private fun parse(vararg arguments: String) = CliParser.parse(arguments.toList())

    @Test
    fun `no arguments shows the window`() {
        parse() shouldBe CliCommand.Show()
    }

    @Test
    fun `background and show`() {
        parse("--background") shouldBe CliCommand.Show(hidden = true)
        parse("show") shouldBe CliCommand.Show()
        parse("show", "--background") shouldBe CliCommand.Invalid("Unknown option: --background")
    }

    @Test
    fun `status with and without json`() {
        parse("status") shouldBe CliCommand.Status(json = false)
        parse("status", "--json") shouldBe CliCommand.Status(json = true)
        parse("status", "--json", "--json") shouldBe CliCommand.Status(json = true)
        parse("status", "--loud") shouldBe CliCommand.Invalid("Unknown option: --loud")
    }

    @Test
    fun `sync-now and quit take no options`() {
        parse("sync-now") shouldBe CliCommand.SyncNow
        parse("quit") shouldBe CliCommand.Quit
        parse("quit", "now") shouldBe CliCommand.Invalid("Unknown option: now")
    }

    @Test
    fun `pair takes one valid link`() {
        parse("pair", SAMPLE_LINK) shouldBe CliCommand.Pair(SAMPLE_LINK)
        parse("pair") shouldBe CliCommand.Invalid("pair needs a link: mediasync pair mediasync://pair?...")
        parse("pair", "not-a-link") shouldBe CliCommand.Invalid(CliParser.NOT_A_LINK)
        parse("pair", SAMPLE_LINK, "extra") shouldBe CliCommand.Invalid("Unknown option: extra")
    }

    @Test
    fun `a bare link is what a browser passes when a link is clicked`() {
        parse(SAMPLE_LINK) shouldBe CliCommand.Pair(SAMPLE_LINK)
        parse("mediasync://pair?v=9") shouldBe CliCommand.Invalid(CliParser.NOT_A_LINK)
    }

    @Test
    fun `help and version`() {
        parse("--help") shouldBe CliCommand.Help
        parse("-h") shouldBe CliCommand.Help
        parse("help") shouldBe CliCommand.Help
        parse("--version") shouldBe CliCommand.Version
        parse("-V") shouldBe CliCommand.Version
    }

    @Test
    fun `an unknown command says how to ask for help`() {
        parse("frobnicate") shouldBe CliCommand.Invalid("Unknown command: frobnicate. Try mediasync --help")
    }

    @Test
    fun `a process serial number from macOS is not a command`() {
        parse("-psn_0_12345") shouldBe CliCommand.Show()
        parse("-psn_0_12345", "--background") shouldBe CliCommand.Show(hidden = true)
    }

    @Test
    fun `only the commands that start the app start it when none runs`() {
        CliCommand.Show().startsApp shouldBe true
        CliCommand.Pair(SAMPLE_LINK).startsApp shouldBe true
        CliCommand.Status().startsApp shouldBe false
        CliCommand.SyncNow.startsApp shouldBe false
        CliCommand.Quit.startsApp shouldBe false
        CliCommand.Help.startsApp shouldBe false
    }

    @Test
    fun `the help names every command and the exit codes`() {
        for (word in listOf("status", "sync-now", "pair", "quit", "--background", "--version", "Exit codes")) {
            HELP_TEXT shouldContain word
        }
    }

    private companion object {
        /** A well-formed pairing link: 64 hex characters of device id, a 16-byte token. */
        val SAMPLE_LINK = "mediasync://pair?v=1&id=${"ab".repeat(
            32,
        )}&t=AAECAwQFBgcICQoLDA0ODw&a=192.168.1.2:47420&n=Laptop"
    }
}
