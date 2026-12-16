/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.model

import io.github.danyk20.mediasync.core.model.Release
import io.github.danyk20.mediasync.core.model.isNewer
import io.github.danyk20.mediasync.core.model.parseRelease
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The iPhone app's update check (docs/adr/0011-in-app-updates.md). iOS can't install an app itself: the newer unsigned
 * .ipa goes to a sideloading app, which signs and installs it. Asked for only when the user taps *Check for updates*.
 */
sealed interface UpdateState {
    data object Idle : UpdateState

    data object Checking : UpdateState

    data object Latest : UpdateState

    data object Failed : UpdateState

    /**
     * A newer release. [ipaUrl] is its trusted unsigned .ipa, or `null` when the release has none. [sideloaders] are
     * the installed apps that can install it; none means the screen links the download page only.
     */
    data class Newer(val release: Release, val ipaUrl: String?, val sideloaders: List<Sideloader>) : UpdateState
}

/** A sideloading app that installs an .ipa from a link, through its own URL scheme (`sidestore://install?url=…`). */
enum class Sideloader(val label: String, val scheme: String) {
    SIDESTORE("SideStore", "sidestore"),
    ALTSTORE("AltStore", "altstore"),
    ;

    /** The link that makes this app download and install [ipaUrl]: the address is percent-encoded. */
    fun installLink(ipaUrl: String): String = "$scheme://install?url=${percentEncode(ipaUrl)}"
}

/**
 * Checks GitHub for a newer iPhone app. [fetchLatest] gives GitHub's answer to the latest release (`null` if it isn't
 * there), [canOpen] tells which sideloading apps are installed. Nothing is checked on its own.
 */
class UpdateModel(
    private val scope: CoroutineScope,
    private val installed: String,
    private val fetchLatest: suspend () -> String?,
    private val canOpen: (String) -> Boolean,
) {
    private val state = MutableStateFlow<UpdateState>(UpdateState.Idle)

    /** Where the check stands. */
    val update: StateFlow<UpdateState> = state.asStateFlow()

    /** Asks GitHub for the latest release; a check already running is not started again. */
    fun check() {
        if (state.value == UpdateState.Checking) return
        state.value = UpdateState.Checking
        scope.launch { state.value = latestState(fetchLatest(), installed, canOpen) }
    }
}

/** What a check found in GitHub's [answer] (`null` if GitHub didn't answer) for an app at version [installed]. */
internal fun latestState(answer: String?, installed: String, canOpen: (String) -> Boolean): UpdateState {
    val release = answer?.let(::parseRelease) ?: return UpdateState.Failed
    if (!isNewer(release.version, installed)) return UpdateState.Latest
    val ipa = release.assets.firstOrNull { it.name.endsWith(IPA_SUFFIX) && it.isTrusted }
    val sideloaders = Sideloader.entries.filter { canOpen("${it.scheme}://") }
    return UpdateState.Newer(release, ipa?.url, sideloaders)
}

/** The .ipa of a release: `MediaSync-0.5.0-ios-unsigned.ipa`. */
private const val IPA_SUFFIX = "-ios-unsigned.ipa"
private const val HEX_DIGITS = "0123456789ABCDEF"
private const val UNRESERVED = "-._~"

/** [text] as a URL component: every byte but the letters, digits and `-._~` as `%XX`, UTF-8 first. */
internal fun percentEncode(text: String): String = buildString {
    for (byte in text.encodeToByteArray()) {
        val code = byte.toInt() and BYTE_MASK
        val char = code.toChar()
        if (code < ASCII_LIMIT && (char.isLetterOrDigit() || char in UNRESERVED)) {
            append(char)
        } else {
            append('%').append(HEX_DIGITS[code shr NIBBLE_BITS]).append(HEX_DIGITS[code and NIBBLE_MASK])
        }
    }
}

private const val ASCII_LIMIT = 128
private const val NIBBLE_BITS = 4
private const val NIBBLE_MASK = 0xf
private const val BYTE_MASK = 0xff
