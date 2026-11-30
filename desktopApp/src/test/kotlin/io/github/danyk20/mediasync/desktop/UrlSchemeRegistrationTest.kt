/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.platform.desktop.CommandResult
import io.github.danyk20.mediasync.platform.desktop.CommandRunner
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** The per-user `mediasync://` registration on Windows and Linux, with fakes for `reg` and the desktop. */
class UrlSchemeRegistrationTest {
    @TempDir
    lateinit var directory: Path

    private class RecordingRegistry : RegistryRunner {
        val calls = mutableListOf<List<String>>()

        override fun run(arguments: List<String>): RegistryResult {
            calls += arguments
            return RegistryResult(0, "")
        }
    }

    private class RecordingCommands : CommandRunner {
        val calls = mutableListOf<List<String>>()

        override fun run(vararg args: String, timeoutMillis: Long, stdin: String?): CommandResult {
            calls += args.toList()
            return CommandResult(0)
        }
    }

    private val launcher = Paths.get("/Applications/Media Sync/100%/MediaSync")

    @Test
    fun `windows registers the scheme for this user with three reg adds and a quoted command`() {
        val registry = RecordingRegistry()
        WindowsUrlScheme(registry).register(Paths.get("C:\\Users\\me\\AppData\\Local\\MediaSync\\MediaSync.exe"))

        registry.calls shouldBe listOf(
            listOf("add", "HKCU\\Software\\Classes\\mediasync", "/ve", "/d", "URL:MediaSync Pairing", "/f"),
            listOf("add", "HKCU\\Software\\Classes\\mediasync", "/v", "URL Protocol", "/t", "REG_SZ", "/d", "", "/f"),
            listOf(
                "add",
                "HKCU\\Software\\Classes\\mediasync\\shell\\open\\command",
                "/ve",
                "/d",
                "\"C:\\Users\\me\\AppData\\Local\\MediaSync\\MediaSync.exe\" \"%1\"",
                "/f",
            ),
        )
    }

    @Test
    fun `windows reports a failed reg add`() {
        val failing = RegistryRunner { RegistryResult(1, "access denied") }
        val failure = runCatching { WindowsUrlScheme(failing).register(launcher) }.exceptionOrNull()
        failure.shouldBeInstanceOf<IllegalStateException>()
    }

    @Test
    fun `linux writes the desktop entry with the launcher quoted and percent-escaped`() {
        val home = directory.resolve("home")
        val commands = RecordingCommands()
        XdgUrlScheme(home.resolve(".local/share"), commands).register(launcher)

        val entry = home.resolve(".local/share/applications/mediasync-url.desktop")
        Files.readString(entry) shouldBe """[Desktop Entry]
Type=Application
Name=MediaSync pairing link
Exec="/Applications/Media Sync/100%%/MediaSync" %u
NoDisplay=true
Terminal=false
MimeType=x-scheme-handler/mediasync;
"""
        commands.calls shouldBe listOf(
            listOf("xdg-mime", "default", "mediasync-url.desktop", "x-scheme-handler/mediasync"),
            listOf("update-desktop-database", home.resolve(".local/share/applications").toString()),
        )
    }

    @Test
    fun `linux registering again keeps the same entry and calls the desktop again`() {
        val dataHome = directory.resolve("share")
        val scheme = XdgUrlScheme(dataHome, RecordingCommands())
        scheme.register(launcher)
        val entry = dataHome.resolve("applications/mediasync-url.desktop")
        val first = Files.readString(entry)
        scheme.register(launcher)
        Files.readString(entry) shouldBe first
    }

    @Test
    fun `the data folder follows XDG_DATA_HOME, else the home folder`() {
        val home = Paths.get("/home/me")
        XdgUrlScheme.dataHome(mapOf("XDG_DATA_HOME" to "/data/x"), home) shouldBe Paths.get("/data/x")
        XdgUrlScheme.dataHome(mapOf("XDG_DATA_HOME" to " "), home) shouldBe home.resolve(".local/share")
        XdgUrlScheme.dataHome(emptyMap(), home) shouldBe home.resolve(".local/share")
    }

    @Test
    fun `each operating system gets its registration, and macOS gets none (its Info plist does it)`() {
        val home = Paths.get("/home/me")
        urlSchemeFor("Mac OS X", home, emptyMap()) shouldBe NoUrlScheme
        urlSchemeFor("Windows 11", home, emptyMap()).shouldBeInstanceOf<WindowsUrlScheme>()
        urlSchemeFor("Linux", home, emptyMap()).shouldBeInstanceOf<XdgUrlScheme>()
        urlSchemeFor("Plan 9", home, emptyMap()) shouldBe NoUrlScheme
    }

    @Test
    fun `the no-op registration registers nothing`() {
        NoUrlScheme.register(launcher)
    }
}
