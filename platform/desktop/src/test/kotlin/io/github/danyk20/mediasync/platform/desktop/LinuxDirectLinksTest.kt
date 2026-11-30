/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.desktop

import io.github.danyk20.mediasync.sync.android.TurboAvailability
import io.github.danyk20.mediasync.sync.engine.DirectLink
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import java.net.InetAddress
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test

class LinuxDirectLinksTest {

    private class Nic(address: String) : LocalInterface {
        override val name = "wlp2s0"
        override val displayName = "wlp2s0"
        override val isUp = true
        override val isLoopback = false
        override val isPointToPoint = false
        override val isVirtual = false
        override val addresses = listOf(InetAddress.getByName(address) to 24)
    }

    /** Records each command; [answer] gives its result, and may change what the computer's interfaces are. */
    private class FakeRunner(
        private val listing: CommandResult = CommandResult(0, "eth0:ethernet\nwlp2s0:wifi\nlo:loopback\n"),
        private val answer: (List<String>) -> Int = { 0 },
    ) : CommandRunner {
        val calls = mutableListOf<List<String>>()
        val inputs = mutableListOf<String?>()

        override fun run(vararg args: String, timeoutMillis: Long, stdin: String?): CommandResult {
            calls += args.toList()
            inputs += stdin
            return if (args[1] == "-t") listing else CommandResult(answer(args.toList()))
        }
    }

    private val link = DirectLink("DIRECT-ab-MediaSync", PASSPHRASE, "192.168.49.1", 40123)

    @Test
    fun `Turbo is available where NetworkManager lists a Wi-Fi device, and not without one`() {
        LinuxDirectLinks(FakeRunner(), { emptyList() }, { _, _ -> true }).availability() shouldBe
            TurboAvailability.AVAILABLE
        LinuxDirectLinks(
            FakeRunner(CommandResult(0, "eth0:ethernet\n")),
            { emptyList() },
            { _, _ -> true },
        ).availability() shouldBe TurboAvailability.UNSUPPORTED
        LinuxDirectLinks(
            FakeRunner(CommandResult(CommandResult.NOT_RUN)),
            { emptyList() },
            { _, _ -> true },
        ).availability() shouldBe TurboAvailability.UNSUPPORTED
    }

    @Test
    fun `joining connects the Wi-Fi device to the phone's network and reaches the phone at its address`() =
        runBlocking<Unit> {
            var nics: List<LocalInterface> = listOf(Nic("192.168.1.20"))
            val runner = FakeRunner { command ->
                if (command.contains("connect")) nics = listOf(Nic("192.168.49.7"))
                0
            }
            val probed = mutableListOf<String>()
            val links = LinuxDirectLinks(runner, { nics }, { host, _ ->
                probed += host
                true
            }, pollMillis = 1)

            links.join(link, timeoutMillis = 2_000)?.host shouldBe "192.168.49.1"

            probed shouldBe listOf("192.168.49.1")
            runner.calls.last() shouldBe listOf(
                "nmcli", "--ask", "--wait", "30", "device", "wifi", "connect", "DIRECT-ab-MediaSync",
                "ifname", "wlp2s0",
            )
            runner.calls.flatten().none { it.contains(PASSPHRASE) } shouldBe true
            runner.inputs.last() shouldBe "$PASSPHRASE\n"
        }

    @Test
    fun `a failed connect deletes the connection it made, and does not take the Wi-Fi down`() = runBlocking<Unit> {
        val runner = FakeRunner { command -> if (command.contains("connect")) 4 else 0 }
        val links = LinuxDirectLinks(runner, { listOf(Nic("192.168.1.20")) }, { _, _ -> true }, pollMillis = 1)

        links.join(link, timeoutMillis = 2_000).shouldBeNull()

        runner.calls.filterNot { it[1] == "-t" }.map { it.take(3) } shouldBe listOf(
            listOf("nmcli", "--ask", "--wait"),
            listOf("nmcli", "connection", "delete"),
        )
    }

    @Test
    fun `a phone that never answers is left, and its connection deleted`() = runBlocking<Unit> {
        val runner = FakeRunner()
        val links = LinuxDirectLinks(runner, { listOf(Nic("192.168.1.20")) }, { _, _ -> true }, pollMillis = 5)

        links.join(link, timeoutMillis = 100).shouldBeNull()

        runner.calls.takeLast(2) shouldBe listOf(
            listOf("nmcli", "connection", "down", "id", "DIRECT-ab-MediaSync"),
            listOf("nmcli", "connection", "delete", "id", "DIRECT-ab-MediaSync"),
        )
    }

    @Test
    fun `leaving deletes the connection once, and the passphrase is never logged`() = runBlocking<Unit> {
        val logged = mutableListOf<String>()
        var nics: List<LocalInterface> = listOf(Nic("192.168.1.20"))
        val runner = FakeRunner { command ->
            if (command.contains("connect")) nics = listOf(Nic("192.168.49.7"))
            0
        }
        val links = LinuxDirectLinks(runner, { nics }, { _, _ -> true }, pollMillis = 1, log = logged::add)
        links.join(link, timeoutMillis = 2_000).shouldNotBeNull()
        runner.calls.clear()

        links.leave()
        links.leave()

        runner.calls shouldBe listOf(
            listOf("nmcli", "connection", "down", "id", "DIRECT-ab-MediaSync"),
            listOf("nmcli", "connection", "delete", "id", "DIRECT-ab-MediaSync"),
        )
        logged.forEach { it shouldNotContain PASSPHRASE }
    }

    @Test
    fun `without a Wi-Fi device, nothing is connected`() = runBlocking<Unit> {
        val runner = FakeRunner(CommandResult(0, "eth0:ethernet\n"))
        val links = LinuxDirectLinks(runner, { listOf(Nic("192.168.1.20")) }, { _, _ -> true }, pollMillis = 1)

        links.join(link, timeoutMillis = 2_000).shouldBeNull()

        runner.calls.none { it.contains("connect") } shouldBe true
    }

    private companion object {
        const val PASSPHRASE = "correct-horse-battery-staple-9"
    }
}
