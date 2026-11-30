/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.feature.pairing

/**
 * [text] as a QR code drawn in characters, for a terminal (`mediasync pair --show`). Two modules per character row
 * with half blocks, and the code's quiet zone included. Drawn inverted (dark modules are blanks), which is what
 * shows the code clearly on a dark terminal background.
 */
fun qrAsText(text: String): String {
    val matrix = QrCodes.encode(text)
    return buildString {
        for (y in 0 until matrix.height step 2) {
            for (x in 0 until matrix.width) {
                val topLight = !matrix[x, y]
                // Below the last row the code is light (the quiet zone), so an odd height still lines up.
                val bottomLight = y + 1 >= matrix.height || !matrix[x, y + 1]
                append(
                    when {
                        topLight && bottomLight -> FULL_BLOCK
                        topLight -> UPPER_HALF
                        bottomLight -> LOWER_HALF
                        else -> ' '
                    },
                )
            }
            append('\n')
        }
    }
}

private const val FULL_BLOCK = '█'
private const val UPPER_HALF = '▀'
private const val LOWER_HALF = '▄'
