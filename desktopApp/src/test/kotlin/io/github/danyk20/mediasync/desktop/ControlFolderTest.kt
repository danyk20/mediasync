/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.kotest.matchers.shouldBe
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** The private folder of the command line: created 0700, and only accepted when it is a real, owner-only folder. */
class ControlFolderTest {
    @TempDir
    lateinit var directory: Path

    private val owned: Path by lazy { Files.createDirectory(directory.resolve("data")) }

    @Test
    fun `a missing folder is made owner-only`() {
        val folder = directory.resolve("fresh")
        ControlFolder.prepare(folder, owned) shouldBe true
        Files.getPosixFilePermissions(folder, LinkOption.NOFOLLOW_LINKS) shouldBe
            PosixFilePermissions.fromString("rwx------")
    }

    @Test
    fun `an existing folder with the wrong mode is refused and not repaired`() {
        val folder = Files.createDirectory(directory.resolve("open"))
        Files.setPosixFilePermissions(folder, PosixFilePermissions.fromString("rwxr-xr-x"))

        ControlFolder.prepare(folder, owned) shouldBe false
        ControlFolder.isPrivate(folder, owned) shouldBe false
        Files.getPosixFilePermissions(folder) shouldBe PosixFilePermissions.fromString("rwxr-xr-x")
    }

    @Test
    fun `a symbolic link is refused, even one that points at an owner-only folder`() {
        val target = Files.createDirectory(directory.resolve("target"))
        Files.setPosixFilePermissions(target, PosixFilePermissions.fromString("rwx------"))
        val link = Files.createSymbolicLink(directory.resolve("link"), target)

        ControlFolder.prepare(link, owned) shouldBe false
        ControlFolder.isPrivate(link, owned) shouldBe false
    }

    @Test
    fun `an existing owner-only folder of this user is accepted`() {
        val folder = Files.createDirectory(directory.resolve("mine"))
        Files.setPosixFilePermissions(folder, PosixFilePermissions.fromString("rwx------"))

        ControlFolder.isPrivate(folder, owned) shouldBe true
        ControlFolder.prepare(folder, owned) shouldBe true
    }

    @Test
    fun `the fallback folder name carries the user, sanitized, and the data folder`() {
        val root = Path.of("/Users/me/MediaSync")
        ControlPaths.fallbackFolderName(root, "dan/../kosc").startsWith("mediasync-dankosc-") shouldBe true
        ControlPaths.fallbackFolderName(root, "dan kosc").startsWith("mediasync-dankosc-") shouldBe true
        ControlPaths.fallbackFolderName(root, "").startsWith("mediasync-user-") shouldBe true
    }

    @Test
    fun `on Linux the session runtime folder is preferred to the shared temporary folder`() {
        ControlPaths.defaultTempDir("Linux", "/run/user/1000") shouldBe Path.of("/run/user/1000")
        ControlPaths.defaultTempDir("Linux", null) shouldBe Path.of("/tmp")
        ControlPaths.defaultTempDir("Mac OS X", "/run/user/1000") shouldBe Path.of("/tmp")
    }
}
