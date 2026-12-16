# MediaSync on Android: user guide

This guide is for the Android app. It covers setting up two phones, when photos are sent, Turbo transfer, internet sync, and what to do when something doesn't work. The computer and iPhone apps are in [desktop.md](desktop.md) and [ios.md](ios.md). What MediaSync keeps and sends is in [PRIVACY.md](PRIVACY.md).

## What you need

- Two Android phones, Android 10 or newer: one to **receive** (a phone that stays at home on a charger works best) and one or more to **send**.
- The same Wi-Fi network for the first pairing, and for the usual sync.
- Photos access on the sending phone, so it can read the folders you choose.

## Setup

1. **Receiving phone:** open MediaSync and choose **This phone receives**. Then choose **Add sending device**. A QR code appears.
2. **Sending phone:** open MediaSync and choose **This phone sends**. Choose the folders to send (the presets, such as the camera folder, or your own).
3. **Pair:** on the sending phone, scan the QR code (MediaSync asks for the camera the first time; you can also paste the pairing link). On the receiving phone, confirm the pairing. Pair each sending phone once.
4. **Optional, cloud backup:** on the receiving phone, open **Cloud backup** from its home screen for the steps. The Google Photos app on that phone then backs up the *MediaSync* folder, if you turn that on in Google Photos. MediaSync never sees your Google account.

To change a phone's role later, choose **Reset MediaSync** in the ⋮ menu.

## Sync now or on a schedule

- **Schedule:** the receiving phone sets when sending phones sync, on its home screen under **Sync schedule**. The default is once a day at 03:00. The other choices are every few hours, every few days, once a week, or whenever charging. A sending phone syncs while it is charging or plugged in, and one that missed its time syncs as soon as it is plugged in.
- **Sync now:** on the sending phone, sends right away. It reaches the receiving phone while MediaSync is open on it, or during its scheduled sync.
- **Manual only:** a sending phone can be set to sync only when you tap **Sync now**.
- **Missed syncs:** if a sync didn't run, the sending phone says why, such as a low battery, no Wi-Fi, or Android pausing MediaSync.

A photo or video that was sent is never sent again, even if you later free the space on the sending phone.

## Turbo transfer

Turbo sends straight between the two phones over a direct Wi-Fi link, without the router. It is faster for a big backlog. It is started by hand on both phones, and only when you ask:

1. On the **receiving** phone, choose **Turbo receive**, then **Start**. It waits for the sending phone.
2. On the **sending** phone, choose **Start Turbo** (it also suggests Turbo when a lot is waiting).
3. Keep the two phones close together. The sending phone's battery should be charged, as Turbo uses more power.

Two things can stop Turbo from starting:

- **Permission:** the receiving phone asks to let MediaSync connect to nearby devices. Tap **Allow**. Before Android 13, this needs **Location** turned on (MediaSync doesn't use your location). On Android 13 and newer, the prompt is for nearby devices.
- **Phones without Wi-Fi Direct** can't use Turbo; everything then goes over Wi-Fi.

If Turbo can't link the phones, MediaSync sends over Wi-Fi instead and says why.

## Internet sync

Internet sync lets a sending phone reach your receiving phone when they are on different networks. It uses a small Worker in **your own free Cloudflare account**, which MediaSync sets up for you:

1. On the **receiving** phone, open **Internet sync** from its home screen and choose **Set up**.
2. MediaSync opens Cloudflare's token page. Create an API token with permission to edit Workers Scripts and Realtime (the page is pre-filled with these), then paste it into MediaSync. The token is used once to deploy the Worker and is not kept.
3. The receiving phone shows **Internet sync is on** when sending phones can reach it.

How it works in practice:

- A sending phone tries the local network first, then the internet, and uses the internet only when it can't reach the receiving phone on Wi-Fi.
- Sending over the internet on **mobile data** is off until you turn on **Use mobile data for internet sync** on the sending phone. You can also set a monthly mobile data limit there.
- If the receiving phone is asleep, a sending phone can wake it through Google's messaging service (Firebase). If that fails, the receiving phone's Internet sync screen says so and gives the reason.
- Keep MediaSync allowed to run in the background on the receiving phone. Until MediaSync is opened again after a force stop, Android doesn't deliver the wake-up.

### The relay budget

Phones connect directly whenever their networks allow it, and a direct connection costs nothing. When they can't, Cloudflare's relay carries the photos. Cloudflare allows 1,000 GB a month for free. MediaSync stops using the relay at **950 GB** by default, so it stays free. The count starts over on the first of the month.

- Your local network, Turbo and direct internet connections don't count.
- The Internet sync screen and a line on the home screen show how much is used. MediaSync warns you at 80 % of the free allowance and at 95 % of the budget, and once when the relay stops.
- When the relay has stopped, only direct connections sync over the internet until the count starts over.

## Updates

A copy installed from GitHub has *Check for updates* in *Settings*. It asks GitHub only when you tap, then *Update now* downloads the new APK, checks it, and installs it (Android asks you to allow *install unknown apps* for MediaSync the first time). A copy installed from Google Play updates through Google Play, and has no such button. MediaSync's data stays where it is.

## Troubleshooting

**The phones don't find each other on Wi-Fi.** Check that both are on the same network. Some guest, hotel and office networks keep devices apart (client isolation) or block the discovery that MediaSync uses (mDNS). On those networks, use Turbo, or internet sync. MediaSync suggests Turbo when it finds that the network keeps devices apart.

**Syncs don't start at night, or stop partway.** Many phone makers stop apps in the background to save battery, so scheduled syncs never run. Set MediaSync to **Unrestricted** in the phone's battery settings for the app, keep the phone charging overnight, and open MediaSync once after a restart. The sending phone's missed-sync message says when this is the likely cause. Each manufacturer's battery settings are explained at [dontkillmyapp.com](https://dontkillmyapp.com).

**Turbo doesn't start.** Check that **Turbo receive** is started on the receiving phone first, that the two phones are close, that nearby devices (or Location, before Android 13) is allowed, and that the sending phone is charged.

**Internet sync says sending phones can't wake this phone.** The receiving phone's Internet sync screen shows the reason. If it is about the Worker, choose **Set up** again and paste a new token.

**The relay has stopped.** That is the budget working as designed. It starts over on the first of next month, and direct connections keep working meanwhile.

**Something else went wrong.** The log records what MediaSync did, without file names or places. On either phone, open the ⋮ menu, then **Diagnostics**, and choose **Share log** or **Save to a file**. The log stays on the phone until you share it. Its size is set in **Settings** (1 MB by default). **Test the connection** in Diagnostics measures the link to the other phone, and **Test file** sends a small file to check that it arrives intact.
