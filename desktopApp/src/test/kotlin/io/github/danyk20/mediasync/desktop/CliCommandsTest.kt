/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.Test

/** The grammar of the commands added in PR 10: headless, pairing from the terminal, config, log and test file. */
class CliCommandsTest {
    private val link = "mediasync://pair?v=1&id=${"ab".repeat(
        32,
    )}&t=AAECAwQFBgcICQoLDA0ODw&a=192.168.1.2:47420&n=Laptop"

    @Test
    fun headlessIsAStartOfItsOwn() {
        CliParser.parse(listOf("--headless")) shouldBe CliCommand.Headless
        CliParser.parse(listOf("--headless")).startsApp shouldBe true
        CliParser.parse(listOf("--headless", "now")).shouldBeInstanceOf<CliCommand.Invalid>()
    }

    @Test
    fun pairShowTakesYesOnlyWhenTyped() {
        CliParser.parse(listOf("pair", "--show")) shouldBe CliCommand.PairShow(yes = false)
        CliParser.parse(listOf("pair", "--show", "--yes")) shouldBe CliCommand.PairShow(yes = true)
        CliParser.parse(listOf("pair", "--show")).startsApp shouldBe false
    }

    @Test
    fun pairWithLinkTakesYes() {
        CliParser.parse(listOf("pair", link)) shouldBe CliCommand.Pair(link, yes = false)
        CliParser.parse(listOf("pair", link, "--yes")) shouldBe CliCommand.Pair(link, yes = true)
        CliParser.parse(listOf("pair", "--yes", link)) shouldBe CliCommand.Pair(link, yes = true)
    }

    @Test
    fun pairWithoutALinkOrShowIsInvalid() {
        CliParser.parse(listOf("pair", "--yes")).shouldBeInstanceOf<CliCommand.Invalid>()
        CliParser.parse(listOf("pair", "--show", "extra")).shouldBeInstanceOf<CliCommand.Invalid>()
    }

    @Test
    fun configWordsGoToTheConfigGrammar() {
        CliParser.parse(listOf("config", "show")) shouldBe CliCommand.Config(ConfigRequest.Show)
        CliParser.parse(listOf("config", "set", "role", "receiver")) shouldBe
            CliCommand.Config(ConfigRequest.Set("role", "receiver"))
        CliParser.parse(listOf("config", "source-folders", "add", "/tmp/x")) shouldBe
            CliCommand.Config(ConfigRequest.FolderAdd("/tmp/x"))
        CliParser.parse(listOf("config")).shouldBeInstanceOf<CliCommand.Config>()
        CliParser.parse(listOf("config")).startsApp shouldBe false
    }

    @Test
    fun logTakesCountAndFollow() {
        CliParser.parse(listOf("log")) shouldBe CliCommand.Log(follow = false, count = 50)
        CliParser.parse(listOf("log", "--follow", "-n", "20")) shouldBe CliCommand.Log(follow = true, count = 20)
        CliParser.parse(listOf("log", "-n", "0")).shouldBeInstanceOf<CliCommand.Invalid>()
        CliParser.parse(listOf("log", "-n")).shouldBeInstanceOf<CliCommand.Invalid>()
        CliParser.parse(listOf("log", "--bogus")).shouldBeInstanceOf<CliCommand.Invalid>()
    }

    @Test
    fun testFileAddsRemovesAndReports() {
        CliParser.parse(listOf("test-file", "5m")) shouldBe CliCommand.TestFile(TestFileRequest.Add("5m"))
        CliParser.parse(listOf("test-file", "--remove")) shouldBe CliCommand.TestFile(TestFileRequest.Remove)
        CliParser.parse(listOf("test-file", "--result")) shouldBe CliCommand.TestFile(TestFileRequest.Result)
        CliParser.parse(listOf("test-file")).shouldBeInstanceOf<CliCommand.Invalid>()
        CliParser.parse(listOf("test-file", "--bogus")).shouldBeInstanceOf<CliCommand.Invalid>()
    }

    @Test
    fun configParserRejectsWhatItDoesNotKnow() {
        ConfigParser.parse(listOf("set", "role")).shouldBeInstanceOf<ConfigRequest.Invalid>()
        ConfigParser.parse(listOf("bogus")).shouldBeInstanceOf<ConfigRequest.Invalid>()
        ConfigParser.parse(listOf("source-folders")).shouldBeInstanceOf<ConfigRequest.Invalid>()
        ConfigParser.parse(listOf("source-folders", "remove")).shouldBeInstanceOf<ConfigRequest.Invalid>()
        ConfigParser.parse(listOf("source-folders", "list")) shouldBe ConfigRequest.FolderList
    }
}
