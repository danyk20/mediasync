/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.desktop

import io.github.danyk20.mediasync.sync.android.TurboAvailability
import io.github.danyk20.mediasync.sync.engine.DirectLink
import io.github.danyk20.mediasync.sync.engine.LinkKind
import io.github.danyk20.mediasync.sync.engine.TurboAnswer
import io.github.danyk20.mediasync.sync.engine.TurboUnavailable
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.net.InetAddress
import java.nio.file.Files
import java.nio.file.Paths
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test

class WindowsDirectLinksTest {

    private class Nic(address: String, prefix: Int = 24) : LocalInterface {
        override val name = "Wi-Fi"
        override val displayName = "Wi-Fi"
        override val isUp = true
        override val isLoopback = false
        override val isPointToPoint = false
        override val isVirtual = false
        override val addresses = listOf(InetAddress.getByName(address) to prefix)
    }

    /** Records each command; [answer] gives its exit code, and may change what the computer's interfaces are. */
    private class FakeRunner(private val answer: (List<String>) -> Int = { 0 }) : CommandRunner {
        val calls = mutableListOf<List<String>>()

        override fun run(vararg args: String, timeoutMillis: Long, stdin: String?): CommandResult {
            calls += args.toList()
            return CommandResult(answer(args.toList()))
        }
    }

    private val link = DirectLink("DIRECT-ab-MediaSync", PASSPHRASE, "192.168.49.1", 40123)

    @Test
    fun `the profile names the network by its SSID in hex and holds the passphrase, escaped`() {
        val xml = wlanProfileXml("A&B é", "pass<word>")

        xml shouldContain "<name>A&amp;B é</name>"
        xml shouldContain "<hex>41264220C3A9</hex>"
        xml shouldContain "<keyMaterial>pass&lt;word&gt;</keyMaterial>"
        xml shouldContain "<connectionMode>manual</connectionMode>"
        xml shouldContain "<authentication>WPA2PSK</authentication>"
    }

    @Test
    fun `a subnet and a guessed gateway are worked out from an IPv4 address`() {
        inSubnet("192.168.49.7", "192.168.49.1", 24) shouldBe true
        inSubnet("192.168.50.7", "192.168.49.1", 24) shouldBe false
        inSubnet("not an address", "192.168.49.1", 24) shouldBe false
        guessGateway("192.168.49.7") shouldBe "192.168.49.1"
    }

    @Test
    fun `joining adds the profile, connects, and reaches the phone at its address`() = runBlocking<Unit> {
        var nics: List<LocalInterface> = listOf(Nic("192.168.1.20"))
        val runner = FakeRunner { command ->
            if (command[2] == "connect") nics = listOf(Nic("192.168.49.7"))
            0
        }
        val probed = mutableListOf<String>()
        val links = WindowsDirectLinks(runner, { nics }, { host, _ ->
            probed += host
            true
        }, pollMillis = 1)

        val joined = links.join(link, timeoutMillis = 2_000)

        joined.shouldNotBeNull().host shouldBe "192.168.49.1"
        probed shouldBe listOf("192.168.49.1")
        runner.calls.map { it.drop(1).take(2) } shouldBe listOf(
            listOf("wlan", "show"),
            listOf("wlan", "add"),
            listOf("wlan", "connect"),
        )
        runner.calls.last().take(4) shouldBe listOf("netsh", "wlan", "connect", "name=DIRECT-ab-MediaSync")
    }

    @Test
    fun `the profile file is deleted once netsh has read it, and the passphrase never reaches a command or a log`() =
        runBlocking {
            val logged = mutableListOf<String>()
            val files = mutableListOf<String>()
            var nics: List<LocalInterface> = listOf(Nic("192.168.1.20"))
            val runner = FakeRunner { command ->
                if (command[2] == "add") {
                    val file = command.first { it.startsWith("filename=") }.removePrefix("filename=")
                    files += file
                    String(Files.readAllBytes(Paths.get(file)), Charsets.UTF_8) shouldContain PASSPHRASE
                }
                if (command[2] == "connect") nics = listOf(Nic("192.168.49.7"))
                0
            }
            val links = WindowsDirectLinks(runner, { nics }, { _, _ -> true }, pollMillis = 1, log = logged::add)

            links.join(link, timeoutMillis = 2_000)

            files.forEach { Files.exists(java.nio.file.Paths.get(it)) shouldBe false }
            runner.calls.flatten().forEach { it shouldNotContain PASSPHRASE }
            logged.forEach { it shouldNotContain PASSPHRASE }
        }

    @Test
    fun `a link opened by Turbo receive, which names no host, is reached at the gateway of the new network`() =
        runBlocking<Unit> {
            var nics: List<LocalInterface> = listOf(Nic("192.168.1.20"))
            val runner = FakeRunner { command ->
                if (command[2] == "connect") nics = listOf(Nic("192.168.49.7"))
                0
            }
            val probed = mutableListOf<String>()
            val links = WindowsDirectLinks(runner, { nics }, { host, _ ->
                probed += host
                true
            }, pollMillis = 1)

            links.join(link.copy(host = ""), timeoutMillis = 2_000)?.host shouldBe "192.168.49.1"
            probed shouldBe listOf("192.168.49.1")
        }

    @Test
    fun `a profile that cannot be added leaves nothing connected and nothing to delete`() = runBlocking<Unit> {
        val runner = FakeRunner { command -> if (command[2] == "add") 1 else 0 }
        val links = WindowsDirectLinks(runner, { listOf(Nic("192.168.1.20")) }, { _, _ -> true }, pollMillis = 1)

        links.join(link, timeoutMillis = 2_000).shouldBeNull()

        runner.calls.map { it.drop(1).take(2) } shouldBe listOf(
            listOf("wlan", "show"),
            listOf("wlan", "add"),
        )
    }

    @Test
    fun `when the phone doesn't show up in time, the computer leaves the network it joined`() = runBlocking<Unit> {
        val runner = FakeRunner()
        val links = WindowsDirectLinks(runner, { listOf(Nic("192.168.1.20")) }, { _, _ -> true }, pollMillis = 5)

        links.join(link, timeoutMillis = 100).shouldBeNull()

        runner.calls.map { it.drop(1).take(2) }.takeLast(2) shouldBe listOf(
            listOf("wlan", "disconnect"),
            listOf("wlan", "delete"),
        )
    }

    @Test
    fun `leaving removes the network once, and a second leave does nothing`() = runBlocking<Unit> {
        var nics: List<LocalInterface> = listOf(Nic("192.168.1.20"))
        val runner = FakeRunner { command ->
            if (command[2] == "connect") nics = listOf(Nic("192.168.49.7"))
            0
        }
        val links = WindowsDirectLinks(runner, { nics }, { _, _ -> true }, pollMillis = 1)
        links.join(link, timeoutMillis = 2_000).shouldNotBeNull()
        runner.calls.clear()

        links.leave()
        links.leave()

        runner.calls shouldBe listOf(
            listOf("netsh", "wlan", "disconnect"),
            listOf("netsh", "wlan", "delete", "profile", "name=DIRECT-ab-MediaSync"),
        )
    }

    @Test
    fun `without a WLAN adapter, Turbo is unsupported and nothing is joined`() = runBlocking<Unit> {
        val runner = FakeRunner { command -> if (command[2] == "show") 1 else 0 }
        val links = WindowsDirectLinks(runner, { listOf(Nic("192.168.1.20")) }, { _, _ -> true }, pollMillis = 1)

        links.availability() shouldBe TurboAvailability.UNSUPPORTED
        links.join(link, timeoutMillis = 2_000).shouldBeNull()
        runner.calls.map { it[2] }.distinct() shouldBe listOf("show")
    }

    @Test
    fun `a computer never opens a link, and has no Wi-Fi Aware`() {
        val links = WindowsDirectLinks(FakeRunner(), { emptyList() }, { _, _ -> true })

        links.open(port = 1, credentials = "a" to "b", kind = LinkKind.WIFI_DIRECT).shouldBeUnsupported()
        links.awareAvailable() shouldBe false
        links.leave()
    }

    private fun TurboAnswer.shouldBeUnsupported() {
        (this as TurboAnswer.Unavailable).reason shouldBe TurboUnavailable.UNSUPPORTED
    }

    private companion object {
        const val PASSPHRASE = "correct-horse-battery-staple-9"
    }
}
