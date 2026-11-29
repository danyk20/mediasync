/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios

import platform.UIKit.UIPasteboard

/** The clipboard of UIKit: the text the user copied, read from and written to the general pasteboard. */
object UIKitClipboard : ClipboardReader {
    override fun text(): String? = UIPasteboard.generalPasteboard.string

    override fun copy(text: String) {
        UIPasteboard.generalPasteboard.string = text
    }
}
