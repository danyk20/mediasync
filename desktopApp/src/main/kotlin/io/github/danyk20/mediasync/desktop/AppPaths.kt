/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import java.nio.file.Path
import java.nio.file.Paths

/**
 * Where the desktop app keeps everything it owns: the identity, the database, the settings, the inbox and the log.
 *
 * With the environment variable [OVERRIDE] (or the system property of the same name) set, everything lives in that
 * folder and the identity's password goes in a file instead of the operating system's credential store: tests and
 * checks never touch the real folders or the keychain.
 *
 * [loopback]: tests only, the computer's local network includes 127.0.0.1 (see `DesktopLocalNetwork`).
 * Never set by the app.
 */
class AppPaths(val root: Path, val isolated: Boolean = false, val loopback: Boolean = false) {
    /** The PKCS#12 identity file and, without a credential store, its password. */
    val identity: Path = root.resolve("identity")
    val database: Path = root.resolve("mediasync.db")
    val settings: Path = root.resolve("settings.preferences_pb")

    /** The last sync, as the sending computer's home screen shows it. */
    val lastSync: Path = root.resolve("last-sync.properties")

    /** Received files wait here until a backup connector has copied them (docs/adr M8: the inbox). */
    val inbox: Path = root.resolve("inbox")

    /** The photos and videos dropped on the window that are not sent yet (docs/desktop.md). */
    val dropped: Path = root.resolve("dropped-files.txt")
    val logs: Path = root.resolve("logs")

    /** The window's place and size, so it opens where the user left it (see `WindowPlacementStore`). */
    val windowState: Path = root.resolve("window.properties")

    /** The test file waiting to be sent, and the last one checked: a few values (see `PersistentTestFiles`). */
    val testFile: Path = root.resolve("test-file.properties")

    /** Test files being received: written here while they're checked, then deleted; never in the inbox. */
    val testFiles: Path = root.resolve("test-files")

    /** The installer of an in-app update, and its helper scripts and log (docs/adr/0011-in-app-updates.md). */
    val updates: Path = root.resolve("updates")

    /** Held by the one running copy for this folder (see `InstanceLock`). */
    val controlLock: Path = root.resolve("control.lock")

    /** The random token every command line request must send; readable by this user only (see `ControlServer`). */
    val controlToken: Path = root.resolve("control.token")

    /** The socket the command line talks to: in this folder, or in the temporary folder for a long path. */
    val controlSocket: Path get() = ControlPaths.socketFor(root)

    companion object {
        const val OVERRIDE = "MEDIASYNC_DATA_DIR"
        private const val FOLDER = "MediaSync"
        private const val LINUX_FOLDER = "mediasync"

        /** The folder of the operating system's convention, or the [OVERRIDE]. */
        fun resolve(
            environment: Map<String, String> = System.getenv(),
            properties: (String) -> String? = System::getProperty,
        ): AppPaths {
            val override = (properties(OVERRIDE) ?: environment[OVERRIDE])?.takeIf { it.isNotBlank() }
            if (override != null) return AppPaths(Paths.get(override).toAbsolutePath(), isolated = true)
            val os = properties("os.name").orEmpty().lowercase()
            val home = properties("user.home").orEmpty()
            val root = when {
                "mac" in os || "darwin" in os -> Paths.get(home, "Library", "Application Support", FOLDER)

                "win" in os -> Paths.get(
                    environment["APPDATA"] ?: Paths.get(home, "AppData", "Roaming").toString(),
                    FOLDER,
                )

                else -> Paths.get(
                    environment["XDG_DATA_HOME"]?.takeIf { it.isNotBlank() }
                        ?: Paths.get(home, ".local", "share").toString(),
                    LINUX_FOLDER,
                )
            }
            return AppPaths(root)
        }
    }
}
