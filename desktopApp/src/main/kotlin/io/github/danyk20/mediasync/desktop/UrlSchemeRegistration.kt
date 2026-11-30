/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.platform.desktop.CommandRunner
import io.github.danyk20.mediasync.platform.desktop.ProcessCommandRunner
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/**
 * Makes `mediasync://` links open this app. macOS does it through the app's Info.plist (build.gradle.kts);
 * Windows and Linux need an entry per user, written here at each start. [register] is idempotent.
 */
interface UrlSchemeRegistration {
    /** Points the scheme at [launcher], the program that starts this app. */
    fun register(launcher: Path)
}

/** Nothing to register: macOS (the Info.plist does it), and copies that must not touch the real entries. */
object NoUrlScheme : UrlSchemeRegistration {
    override fun register(launcher: Path) = Unit
}

/** Windows: `HKCU\Software\Classes\mediasync`, set through `reg` (no administrator rights needed). */
class WindowsUrlScheme(private val registry: RegistryRunner = RegExe()) : UrlSchemeRegistration {
    override fun register(launcher: Path) {
        // The launcher starts with the link as its only argument: `"<launcher>" "%1"`.
        val command = "\"$launcher\" \"%1\""
        listOf(
            listOf("add", ROOT, "/ve", "/d", "URL:MediaSync Pairing", "/f"),
            listOf("add", ROOT, "/v", "URL Protocol", "/t", "REG_SZ", "/d", "", "/f"),
            listOf("add", "$ROOT\\shell\\open\\command", "/ve", "/d", command, "/f"),
        ).forEach { arguments ->
            val result = registry.run(arguments)
            check(result.exitCode == 0) { "reg add failed: ${result.output.trim()}" }
        }
    }

    companion object {
        const val ROOT = "HKCU\\Software\\Classes\\mediasync"
    }
}

/**
 * Linux and the other desktops that follow XDG: a desktop entry in `applications` under [dataHome] (`~/.local/share`),
 * made the default handler of the scheme with `xdg-mime`.
 */
class XdgUrlScheme(private val dataHome: Path, private val commands: CommandRunner) : UrlSchemeRegistration {
    override fun register(launcher: Path) {
        val folder = dataHome.resolve("applications")
        val file = folder.resolve(ENTRY_FILE)
        val text = entry(launcher)
        if (!Files.isRegularFile(file) || Files.readString(file) != text) {
            Files.createDirectories(folder)
            Files.writeString(file, text)
        }
        // Either command may be missing on this desktop: the entry alone is then what is there.
        commands.run("xdg-mime", "default", ENTRY_FILE, MIME_TYPE)
        commands.run("update-desktop-database", folder.toString())
    }

    /** The desktop entry for [launcher]; `%u` is the link the desktop passes. */
    internal fun entry(launcher: Path): String = """[Desktop Entry]
Type=Application
Name=MediaSync pairing link
Exec=${XdgLoginItem.quote(launcher.toString())} %u
NoDisplay=true
Terminal=false
MimeType=$MIME_TYPE;
"""

    companion object {
        const val ENTRY_FILE = "mediasync-url.desktop"
        const val MIME_TYPE = "x-scheme-handler/mediasync"

        /** `$XDG_DATA_HOME`, or `~/.local/share` without it. */
        fun dataHome(environment: Map<String, String>, home: Path): Path =
            environment["XDG_DATA_HOME"]?.takeIf { it.isNotBlank() }?.let { Paths.get(it) }
                ?: home.resolve(".local").resolve("share")
    }
}

/** The registration of the operating system named by [os] (`os.name`), under [home]. */
fun urlSchemeFor(
    os: String,
    home: Path,
    environment: Map<String, String> = System.getenv(),
    registry: RegistryRunner = RegExe(),
    commands: CommandRunner = ProcessCommandRunner(),
): UrlSchemeRegistration {
    val name = os.lowercase()
    return when {
        "win" in name -> WindowsUrlScheme(registry)

        "linux" in name || "nix" in name || "bsd" in name ->
            XdgUrlScheme(XdgUrlScheme.dataHome(environment, home), commands)

        else -> NoUrlScheme
    }
}
