/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios

/** The iPhone app's user-visible text. English only (docs/PLAN.md, M10). */
object Strings {
    const val APP_NAME = "MediaSync"
    const val BACK = "Back"
    const val CANCEL = "Cancel"
    const val TRY_AGAIN = "Try again"

    const val PAIRING_TITLE = "Pair with a receiver"
    const val PAIRING_INSTRUCTIONS =
        "On the receiving device, open MediaSync and show its pairing code. Scan it with the camera, or copy the " +
            "link it shows and tap Paste."
    const val SCAN_CODE = "Scan the code"
    const val SCAN_HINT = "Point the camera at the QR code on the receiving device."
    const val SCAN_TYPE_INSTEAD = "Paste the link instead"
    const val CAMERA_DENIED =
        "MediaSync cannot use the camera. Allow the camera for MediaSync in Settings, or paste the link instead."
    const val NO_CAMERA = "This device has no camera. Paste the link instead."
    const val PAIRING_PASTE = "Paste"
    const val PAIRING_CHECK_LINK = "Check link"
    const val PAIRING_LINK_LABEL = "Pairing link"
    const val PAIRING_NOT_A_CODE =
        "That is not a MediaSync pairing link. Copy the whole link from the receiving device."
    const val PAIRING_CONFIRM_ACTION = "Pair"
    const val PAIRING_CONFIRM_BODY =
        "Pair only with a receiving device you own. After pairing, this iPhone sends its new photos and videos to it."
    const val PAIRING_IN_PROGRESS_BODY = "Accept the pairing on the receiving device."
    const val PAIRING_PAIRED_BODY = "New photos and videos are sent to it when this iPhone reaches it on Wi-Fi."
    const val PAIRING_FAILED_TITLE = "Pairing did not work"
    const val PAIRING_DECLINED = "The receiving device declined the pairing."
    const val PAIRING_EXPIRED = "This pairing code has expired. Show a new code on the receiving device."
    const val PAIRING_NO_ANSWER = "The receiving device did not answer in time."
    const val PAIRING_UNREACHABLE =
        "The receiving device was not found. Check that both devices are on the same Wi-Fi and MediaSync is open there."
    const val PAIRING_CONNECTION_LOST = "The connection dropped while pairing."
    const val PAIRING_INCOMPATIBLE = "The receiving device runs a MediaSync version that does not match this app."

    /** The title of the pairing confirmation for the receiving device called [name]. */
    fun pairWith(name: String): String = "Pair with $name?"

    /** The title while pairing with the receiving device called [name]. */
    fun pairingWith(name: String): String = "Pairing with $name"

    /** The title once paired with the receiving device called [name]. */
    fun pairedWith(name: String): String = "Paired with $name"
}
