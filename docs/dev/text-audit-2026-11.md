# Text audit, 2026-11: device-neutral wording

The app now pairs phones, iPhones and computers. The *other* device is the "sending device" or the "receiving device". Wording about *this* device stays as it is (`deviceText(phone, computer)` picks it). In texts shown on a computer, "tap" becomes "choose" (or "click"), and "same Wi-Fi" becomes "same network" where the other side may be on Ethernet.

Each entry below gives the new English text. Keys marked † are shared and also shown on desktop. Where a phone key and its `_computer` key end up with the same text, delete the `_computer` key (and its translations) and the `deviceText` call that uses it. Every changed key that already has translations must be updated in all 9 locales (cs, de, es, fr, it, pt-rBR, ru, sk, uk).

## feature/pairing
- pairing_consumer_title: Add sending device
- pairing_consumer_instructions: On the phone, iPhone or computer that will send photos, open MediaSync and scan this code. A computer without a camera: share the pairing link to it and paste it there.
- pairing_consumer_validity: The code and the link work once, for 5 minutes. Both devices need to be on the same network.
- pairing_share_chooser: Send the pairing link to the device that will send photos
- pairing_no_network_title_computer (new key, used on a computer in place of pairing_no_network_title): Connect to a network
- pairing_producer_title: Pair with receiving device
- pairing_producer_instructions: On the receiving device, open MediaSync, choose Add sending device, and point this camera at the code.
- pairing_waiting_for_approval †: Choose Allow on %1$s to finish pairing.
- pairing_confirm_body: Only continue if %1$s is your own receiving device: this phone will send its photos and videos to it.
- pairing_problem_declined: The receiving device didn't allow this phone.
- pairing_problem_expired: (keep the first sentence) …Show a new one on the receiving device.
- pairing_problem_no_answer and pairing_problem_no_answer_computer: Nobody chose Allow on the receiving device in time.
- pairing_problem_unreachable: Couldn't reach the receiving device. Check that both devices are on the same network.
- pairing_problem_incompatible: The devices run different MediaSync versions. Update the app on both.

## feature/onboarding
- onboarding_subtitle †: Move photos and videos from your phones and computers to one place, quickly and privately.
- onboarding_role_producer_description: Sends its photos and videos to your receiving device.
- onboarding_role_consumer_description: Collects photos and videos from your other phones and computers. Google Photos on it can back them up.
- onboarding_how_receive: Choose one device to receive. A phone that stays at home on a charger, such as an older Pixel, or a computer that stays on, works best.
- onboarding_how_pair: Pair each sending device with it once, by scanning a code or pasting a link.
- onboarding_how_sync: (keep the structure) …every night while the devices charge or are plugged in, or right away with Sync now. They go straight from device to device, encrypted, with no account.
- onboarding_computer_consumer_description: …from your phones and other computers and copies them to a folder you choose.

## feature/consumer
- consumer_status_ready_body: No sending devices yet. Add one to start.
- consumer_status_waiting_body: "Your sending phones" → "Your sending devices" (keep the rest).
- consumer_add_producer: Add sending device
- consumer_producers_heading: Sending devices
- consumer_received_count, quantity "one" (and the same in `_computer`): "They're" → "It's" (e.g. "…so far. It's saved in DCIM/MediaSync, where Google Photos backs it up.").
- consumer_internet_row_off †: Off: sending devices sync on this network only
- consumer_internet_row_on †: On: sending devices away from this network sync through your Worker
- consumer_internet_intro †: Lets sending devices sync when they're away from this network. They find this device through a small service, a Worker, in your own free Cloudflare account.
- consumer_internet_costs †: "Phones that can connect directly" → "Devices that can connect directly"; "encrypted between the phones" → "encrypted between the devices".
- consumer_internet_status_reachable †: Internet sync is on: sending devices can reach this device now
- consumer_cloudflare_progress_checking: Checking that sending devices can wake this phone…
- consumer_cloudflare_wake_ups_failing: "sending phones" → "sending devices".
- consumer_cloudflare_done_no_relay †: "so phones that can't" → "so devices that can't".
- consumer_cloudflare_done_no_relay_sign_in †: "phones" → "devices" (keep the product name exactly as it is today).
- consumer_relay_used_up †: Sending devices that can't connect directly wait until %1$s, or sync on the local network.
- consumer_relay_free_paths †: Your local network, Turbo and direct internet connections don't count.
- consumer_schedule_intro: Your sending devices sync with this phone at these times while they're charging or plugged in. One that isn't then syncs as soon as it's plugged in.
- consumer_schedule_intro_computer: Your sending devices sync with this computer at these times while they're charging or plugged in. One that isn't then syncs as soon as it's plugged in.
- consumer_schedule_while_charging_description: Sending devices sync as soon as they're charging or plugged in and have new photos. This phone listens while it's charging.
- consumer_schedule_while_charging_description_computer: Sending devices sync as soon as they're charging or plugged in and have new photos. This computer receives whenever MediaSync is running.
- consumer_schedule_window_hint: "until your phones are done" → "until your sending devices are done".
- consumer_schedule_open_hint and its `_computer` key: "your phones can sync" → "your sending devices can sync".
- consumer_schedule_manual †: Only when you start Sync now
- consumer_schedule_while_charging †: Whenever charging or plugged in
- consumer_turbo_title: A sending device asked for Turbo transfer
- consumer_turbo_body / consumer_turbo_location_off: "the two phones" → "the two devices"; "on the sending phone" → "on the sending device".
- consumer_turbo_open_body: The sending device is joining a direct Wi-Fi link to this phone. Keep the two close together.
- consumer_turbo_receive_body: For a sending device away from this Wi-Fi: links the two directly. Start here, then Start Turbo there.
- consumer_turbo_receive_waiting_title: Waiting for a sending device
- consumer_turbo_receive_waiting_body: On the sending device, choose Start Turbo. Keep the two close together.
- consumer_turbo_screen_body: "a sending phone" → "a sending device".
- consumer_wake_ups_failing_title: Sending devices can't wake this phone

## feature/producer
- producer_status_not_paired_body: On your receiving device, open MediaSync and choose Add sending device. Then scan the code it shows.
- producer_pair: Pair with receiving device
- producer_status_connecting_body: Both devices need to be on the same network, with MediaSync open.
- producer_failure_unreachable: "both phones are on the same Wi-Fi" → "both devices are on the same network".
- producer_failure_incompatible: "both phones" → "both devices".
- producer_receiving_phone_title: Receiving device
- producer_unpair_body, producer_order_videos_first_description, producer_range_backup_note, producer_folders_intro: "receiving phone" → "receiving device".
- producer_order_note and producer_order_note_computer: The receiving device sorts everything by date anyway. (Keep any other sentence in the key.)
- producer_turbo_body †, producer_turbo_setting_up_body †, producer_turbo_problem_no_link †, producer_failure_turbo_not_set_up †, producer_relay_videos_body †: "phones" → "devices".
- producer_turbo_looking_body †, producer_failure_turbo_unreachable †: "tap Turbo receive" → "choose Turbo receive"; "phones" → "devices".
- producer_turbo_computer_wifi: This computer leaves its Wi-Fi during Turbo. Ethernet is unaffected.
- producer_status_pending_body (plural) †: "Tap Sync now" → "Choose Sync now".
- producer_waiting_to_sync_hint †: add a `_computer` key with "Touch and hold" → "Click and hold", and use it through `deviceText`.
- producer_waiting_left_out_hint_computer: "Touch and hold" → "Click and hold".
- producer_keep_open_hint (and `_computer`): Sync now reaches %1$s while MediaSync is open or running on it, or during its scheduled sync. Keep one key and delete the `_computer` one.

## feature/diagnostics
- diagnostics_link_test_failed †: "on the same Wi-Fi" → "on the same network".
- settings_reset_intro: "paired phones" → "paired devices".
- settings_login_intro: "so your phones can always send to this computer" → "so your sending devices can always reach this computer".

## core/designsystem
- reset_body: "its paired phones" → "its paired devices".
- schedule_manual †: Only when you start Sync now
- schedule_while_charging †: Whenever charging or plugged in
- speed_chart_hint †: "Tap the line" → "Tap or click the line".

## sync/android (notifications)
- relay_nearly_used_up_text, relay_used_up_text: "Phones/phones that can" → "Devices/devices that can".
- relay_high_title: "80 %" → "80%" (English only).

## feature/share
- share_receiving_phone: your receiving device

## Desktop hardcoded texts (desktopApp)
- MediaSyncTray.kt TRAY_TOOLTIP: MediaSync: receives photos and videos
- TRAY_SENDING_TOOLTIP: MediaSync: sends your photo folders
- TRAY_WAITING_TOOLTIP and Main.kt WAITING_TEXT: name the OS store. macOS: "Waiting for the Keychain to unlock…"; Windows: "Waiting for Windows Credential Manager…"; Linux: "Waiting for the system keyring to unlock…". Use "…", not "...". Update the WindowContentTest expectation.

## iPhone (iosApp/project.yml, iosShared/.../ios/Strings.kt)
- NSPhotoLibraryUsageDescription: MediaSync reads your photos and videos to send them to your own receiving device, encrypted.
- NSLocalNetworkUsageDescription: MediaSync finds and talks to your receiving device on this Wi-Fi network.
- PAIRING_IN_PROGRESS_BODY: Choose Allow on the receiving device.
- PAIRING_PAIRED_BODY, READY_BODY: "…when this iPhone reaches it on Wi-Fi." → "…when this iPhone reaches it, on Wi-Fi or over the internet."
- PAIRING_UNREACHABLE, PROBLEM_UNREACHABLE: "same Wi-Fi" → "same network".
- WAITING_WIFI_BODY: Sending waits for Wi-Fi that isn't in Low Data Mode. Connect to one and sending continues.
- STALLED_LATER: MediaSync tries again later.
- PROBLEM_HOT: This iPhone was too hot to keep sending.
- In the rest of Strings.kt, use contractions (didn't, can't, isn't) to match Android.
