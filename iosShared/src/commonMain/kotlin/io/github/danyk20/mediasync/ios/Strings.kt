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
        "MediaSync can't use the camera. Allow the camera for MediaSync in Settings, or paste the link instead."
    const val NO_CAMERA = "This device has no camera. Paste the link instead."
    const val PAIRING_PASTE = "Paste"
    const val PAIRING_CHECK_LINK = "Check link"
    const val PAIRING_LINK_LABEL = "Pairing link"
    const val PAIRING_NOT_A_CODE =
        "That isn't a MediaSync pairing link. Copy the whole link from the receiving device."
    const val PAIRING_CONFIRM_ACTION = "Pair"
    const val PAIRING_CONFIRM_BODY =
        "Pair only with a receiving device you own. After pairing, this iPhone sends its new photos and videos to it."
    const val PAIRING_IN_PROGRESS_BODY = "Choose Allow on the receiving device."
    const val PAIRING_PAIRED_BODY =
        "New photos and videos are sent to it when this iPhone reaches it, on Wi-Fi or over the internet."
    const val PAIRING_FAILED_TITLE = "Pairing didn't work"
    const val PAIRING_DECLINED = "The receiving device declined the pairing."
    const val PAIRING_EXPIRED = "This pairing code has expired. Show a new code on the receiving device."
    const val PAIRING_NO_ANSWER = "The receiving device didn't answer in time."
    const val PAIRING_UNREACHABLE =
        "The receiving device wasn't found. Check that both devices are on the same network and MediaSync is " +
            "open there."
    const val PAIRING_CONNECTION_LOST = "The connection dropped while pairing."
    const val NO_MEDIA_ACCESS_BODY = "No access to photos. Allow MediaSync to read them in Settings, then sync again."
    const val PAIRING_INCOMPATIBLE = "The receiving device runs a MediaSync version that doesn't match this app."

    const val NAV_HOME = "Home"
    const val NAV_SETTINGS = "Settings"
    const val HOME_TITLE = "MediaSync"
    const val NOT_PAIRED_TITLE = "Not paired yet"
    const val NOT_PAIRED_BODY = "Pair with a receiving device first. Nothing is sent until you do."
    const val PAIR_NOW = "Pair with a receiver"
    const val NEEDS_PHOTOS_TITLE = "Allow access to your photos"
    const val NEEDS_PHOTOS_BODY =
        "MediaSync sends the photos and videos you choose. It needs access to your library to find them."
    const val ALLOW_ACCESS = "Allow access"
    const val DENIED_TITLE = "Photo access is off"
    const val DENIED_BODY = "Turn on photo access for MediaSync in Settings to send your photos and videos."
    const val OPEN_SETTINGS = "Open Settings"
    const val LIMITED_TITLE = "Only some photos are sent"
    const val LIMITED_BODY = "Only the photos you allowed are sent. Choose more to send them too."
    const val CHOOSE_PHOTOS = "Choose photos"
    const val WAITING_WIFI_TITLE = "Waiting for Wi-Fi"
    const val WAITING_WIFI_BODY =
        "Sending waits for Wi-Fi that isn't in Low Data Mode. Connect to one and sending continues."
    const val CONNECTING_TITLE = "Connecting"
    const val CONNECTING_BODY = "Reaching the receiving device. No file has moved yet."
    const val SENDING_TITLE = "Sending"
    const val DONE_TITLE = "Everything is sent"
    const val READY_TITLE = "Ready"
    const val READY_BODY =
        "New photos and videos are sent when this iPhone reaches the receiving device, on Wi-Fi or over the internet."
    const val FAILED_TITLE = "The last sync didn't finish"
    const val STALLED_TITLE = "The last try didn't get through"
    const val STALLED_LATER = "MediaSync tries again later."
    const val SYNC_NOW = "Sync now"
    const val STOP = "Stop"
    const val NOT_PAIRED_FAILED = "No receiving device is paired."
    const val CONNECTION_DROPPED_KEPT = "The connection dropped. What was sent is kept; the rest goes next time."
    const val NOT_ALLOWED_BODY = "The receiving device no longer knows this iPhone. Pair again."
    const val TURBO_UNREACHABLE_BODY = "The receiving device isn't on this Wi-Fi, and its Turbo receive is off."
    const val TURBO_NOT_SET_UP_BODY = "Turbo isn't set up yet. One sync over Wi-Fi sets it up."
    const val PROBLEM_NO_WIFI = "Wi-Fi wasn't usable."
    const val PROBLEM_CONNECTION = "The connection dropped."
    const val PROBLEM_HOT = "This iPhone was too hot to keep sending."
    const val PROBLEM_LOW_BATTERY = "The battery was too low to keep sending."
    const val PROBLEM_UNREACHABLE = "The receiving device wasn't found on this network."
    const val HELD_BACK_NOTE = "held back by the photo details setting"
    const val LEFT_OUT_NOTE = "left out by you"
    const val ICLOUD_ONLY_NOTE = "only in iCloud, not sent"
    const val WAITING_FOR_SPACE_NOTE = "didn't fit on the receiving device last time"

    /** "1 item" or "3 items". */
    fun items(count: Int): String = if (count == 1) "1 item" else "$count items"

    /** "1 photo" or "3 photos". */
    fun photos(count: Int): String = if (count == 1) "1 photo" else "$count photos"

    /** A sync's progress: "2 of 5 items, 1.0 MB of 4.0 MB". */
    fun sendingProgress(done: Int, total: Int, bytesDone: Long, bytesTotal: Long): String =
        "$done of $total items, ${formatBytes(bytesDone)} of ${formatBytes(bytesTotal)}"

    /** The time left of a sync, for [seconds]: "30 seconds left", or "about 3 min left" from a minute on. */
    fun timeLeft(seconds: Int): String =
        if (seconds < SECONDS_PER_MINUTE) "$seconds seconds left" else "about ${seconds / SECONDS_PER_MINUTE} min left"

    /** "Last sync 3 h ago." */
    fun lastSyncAgo(ago: String): String = "Last sync $ago."

    /** "3 items waiting to send, 12 MB." */
    fun waitingToSend(count: String, size: String): String = "$count waiting to send, $size."

    const val LOCAL_NETWORK_TITLE = "Find receivers on this Wi-Fi"
    const val LOCAL_NETWORK_BODY =
        "iOS asks permission to find devices on your local network. Ask now, so the question does not come up during " +
            "a sync."
    const val FIND_RECEIVERS = "Find receivers"
    const val FIND_SEARCHING = "Looking for receivers..."
    const val FIND_FOUND = "A receiving device answered. Sending can reach it."
    const val FIND_NOT_FOUND =
        "No receiving device answered. Check that MediaSync is open on it and on this Wi-Fi, and that Local Network " +
            "is allowed for MediaSync in Settings."

    const val SETTINGS_TITLE = "Settings"
    const val RECEIVER_SECTION = "Receiver"
    const val RECEIVER_NAME_ROW = "Name"
    const val NOT_PAIRED_ROW = "Not paired"
    const val FORGET_RECEIVER = "Forget receiver"
    const val FORGET_BODY =
        "This iPhone stops sending to it until you pair again. What was already sent stays recorded."
    const val FORGET_ACTION = "Forget"
    const val PHOTO_DETAILS_SECTION = "Photo details"
    const val PHOTO_KEEP = "Keep all details"
    const val PHOTO_KEEP_BODY = "Everything is sent as it is."
    const val PHOTO_REMOVE_LOCATION = "Remove location"
    const val PHOTO_REMOVE_LOCATION_BODY =
        "Places are removed: GPS, place names and video location. Everything else stays."
    const val PHOTO_REMOVE_ALL = "Remove all details"
    const val PHOTO_REMOVE_ALL_BODY =
        "Location, camera, phone, captions, album and favorite are removed. The date, orientation and colours stay. " +
            "Motion Photos and Ultra HDR photos arrive as ordinary photos. RAW photos aren't sent."
    const val SENDING_ORDER_SECTION = "Sending order"
    const val ORDER_AUTOMATIC = "Automatic"
    const val ORDER_AUTOMATIC_BODY = "The newest first. Over the internet, photos before videos, so more arrive sooner."
    const val ORDER_NEWEST = "Newest first"
    const val ORDER_NEWEST_BODY = "What you took last arrives first."
    const val ORDER_OLDEST = "Oldest first"
    const val ORDER_OLDEST_BODY = "From the oldest photos and videos on."
    const val DEVICE_NAME_SECTION = "Device name"
    const val DEVICE_NAME_LABEL = "Name shown to the receiving device"
    const val DEVICE_NAME_SAVE = "Save name"
    const val DEVICE_NAME_HINT = "Leave it empty to use the default name."
    const val MANUAL_ONLY = "Manual sync only"
    const val MANUAL_ONLY_DESCRIPTION = "Sends only when you tap Sync now. No background or automatic syncs."
    const val SYNC_ON_OPEN = "Sync when the app opens"
    const val SYNC_ON_OPEN_BODY = "Start a sync each time MediaSync opens, if photos are waiting."
    const val BACKGROUND_CHARGING = "Only while charging"
    const val BACKGROUND_CHARGING_BODY = "Send in the background only when the iPhone is plugged in."
    const val MOBILE_DATA_SYNC = "Use mobile data for internet sync"
    const val MOBILE_DATA_SYNC_BODY =
        "Also send over the internet on mobile data. Off at first: mobile data may cost money."
    const val SENDING_INTERNET_TITLE = "Sending over the internet"
    const val ABOUT_SECTION = "About"
    const val VERSION_ROW = "Version"
    const val DIAGNOSTICS_SECTION = "Diagnostics"
    const val DIAGNOSTICS_BODY = "The log of recent steps, to help find what went wrong."
    const val COPY_DIAGNOSTICS = "Copy diagnostics"
    const val DIAGNOSTICS_COPIED = "Copied. Paste it into a message to the developer."

    /** The title of the confirmation before forgetting the receiving device called [name]. */
    fun forgetTitle(name: String): String = "Forget $name?"

    /** The title of the pairing confirmation for the receiving device called [name]. */
    fun pairWith(name: String): String = "Pair with $name?"

    private const val SECONDS_PER_MINUTE = 60

    /** The title while pairing with the receiving device called [name]. */
    fun pairingWith(name: String): String = "Pairing with $name"

    /** The title once paired with the receiving device called [name]. */
    fun pairedWith(name: String): String = "Paired with $name"
}
