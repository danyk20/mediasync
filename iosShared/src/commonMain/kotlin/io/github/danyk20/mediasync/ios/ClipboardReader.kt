/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios

/** Reads the clipboard's text. A small interface, so the screens need no UIKit to be shown or tested. */
interface ClipboardReader {
    /** The text on the clipboard, or `null` when there is none. */
    fun text(): String?
}
