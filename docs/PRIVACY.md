# MediaSync privacy policy

*Effective 5 December 2026. Changes to this policy are listed in this file's history on GitHub.*

MediaSync copies photos and videos from your phones and computers to another device of yours, and nowhere else. It runs on Android, on macOS, Windows and Linux computers, and on iPhones. It is open source: everything below can be checked in the code at <https://github.com/danyk20/mediasync>.

## The short version

- Your photos and videos go **directly from the sending device to your receiving device**, end-to-end encrypted. The developer never receives them, and no server can read them.
- MediaSync has **no accounts, no ads and no analytics**.
- Optional features use services you choose: your own Cloudflare account for syncing over the internet, Google's Firebase to wake an Android receiving phone, and the Google Photos app if you back up there.

## What stays on your devices

- **Your photos and videos, with all their details:** dates, places, camera information, album and file names. They are kept on the sending device and copied to the receiving device you paired, as they are, unless you choose in *Photo details* to remove the place or all details before sending.
- **Pairing keys.** Each device creates its own keys: Android's Keystore on phones, the Keychain on iPhones, and the operating system's credential store on computers (or a protected file where there is none). Paired devices exchange their public keys through a QR code or a pairing link. They encrypt and authenticate every transfer.
- **Settings and the record of what was sent and received.**
- **On a computer:** the received photos and videos in MediaSync's own folder, until they are copied to the backup folder you chose (a disk or a network share). Nothing is copied anywhere else.
- **Test files.** A test file you add in *Diagnostics* is made of random bytes, not your photos. The receiving phone keeps it only until it has checked it, in MediaSync's own storage, then deletes it; it never reaches its gallery or a backup.
- **The diagnostic log.** It records what MediaSync did, without file names or places. It leaves the device only if you share it yourself, for example to report a problem. It keeps 1 MB of the newest entries, or the size you choose in *Settings*.

## How your photos travel

- **On the same Wi-Fi, or with Turbo transfer (a direct Wi-Fi link):** directly between the two devices, over an encrypted connection that only they can open. Turbo is available between Android phones, and from Windows and Linux computers.
- **Over the internet (optional):** directly between the devices when the networks allow it (WebRTC). Otherwise, through Cloudflare's relay (TURN), which forwards encrypted data it can't read. An iPhone uses mobile data for this only if you turn that on.

  The devices find each other through a small server, a Cloudflare Worker, that the receiving device sets up **in your own Cloudflare account**. The developer has no access to it. It keeps only what it needs to introduce your devices:
  - their public keys;
  - the receiving phone's Firebase messaging token, to wake it (Android only);
  - messages between the devices while they're being delivered, sealed with a key only the two devices have;
  - this month's relay usage.

  The token you paste to set it up is used once and not stored. [Cloudflare's privacy policy](https://www.cloudflare.com/privacypolicy/) applies to your Cloudflare account.

## Waking the receiving phone (optional, with internet sync)

When a sending device can't reach an Android receiving phone over the internet, it asks for it to be woken up. MediaSync uses Google's **Firebase Cloud Messaging** for this, and only on an Android receiving phone with internet sync turned on. Computers and iPhones are never woken this way.

- **On the receiving phone:** Firebase gives the app a messaging token, tied to the app's installation on the phone. MediaSync gives it to your own Worker.
- **The wake relay:** Firebase messages can only be sent with the app's own Firebase key, so your Worker passes wake requests to a small relay run by the developer. The relay forwards the request to Firebase, with the token and a pair identifier. That identifier is a hash of the two devices' identifiers, not their names or addresses.
  - It stores and logs nothing.
  - To limit how often a phone can be woken, the relay's rate limiter keeps a one-way hash of the token for about a minute.
- **The message itself** says only "wake up". It carries no photos, names or places.

Firebase Analytics is switched off. [Google's privacy policy](https://policies.google.com/privacy) and the [Firebase privacy information](https://firebase.google.com/support/privacy) apply to Firebase.

## Backing up to Google Photos (optional)

MediaSync doesn't upload anything to Google Photos. It keeps received files in the *MediaSync* folder, and **the Google Photos app on that phone** backs them up if you turn that on in Google Photos. [Google's privacy policy](https://policies.google.com/privacy) applies.

## Checking for updates (copies from GitHub only)

A copy of MediaSync installed from GitHub can't be updated by Google Play. Its *Settings* screen has a *Check for updates* button that asks GitHub which release is the latest. The desktop app has the same button. MediaSync checks only when you tap the button, and sends nothing but that request; GitHub sees the device's IP address, as with any web request.

When you tap *Update now*, MediaSync downloads that release's file from GitHub (the Android APK, the desktop installer), checks it against the SHA-256 that GitHub publishes for it, and installs it. The iPhone app hands its file to SideStore or AltStore on your phone, which downloads it there. Nothing is sent but these requests, and the file itself is fetched from GitHub's download servers.

[GitHub's privacy statement](https://docs.github.com/site-policy/privacy-policies/github-general-privacy-statement) applies. Copies installed from Google Play don't have the button and never contact GitHub. The iPhone app contacts GitHub only when you tap *Check for updates*.

## Computers and iPhones

- **Computers** (macOS, Windows, Linux): the same data flow as on phones. Photos and videos stay on the computer, or go from a sending computer or phone straight to the receiving device. A receiving computer copies them to the backup folder you chose. *Start at login* is off until you turn it on. The command line (`mediasync` in a terminal) talks only to the copy of MediaSync running under your own user account. Computers are not woken over the internet: a computer receives only while MediaSync runs.
- **iPhones:** the iPhone app only sends. It reads the photos and videos in your Photos library (originals, which iCloud downloads when needed), and sends them to your own receiving device, over your Wi-Fi network or, with internet sync, through your own Worker. It doesn't upload anything to a server of ours, has no account and no analytics, and doesn't use Firebase or push notifications. Its diagnostic log stays on the iPhone until you copy it, to send with a report.
- **Installing the iPhone app:** the file is unsigned. Your sideloading tool (AltStore, SideStore or Sideloadly) signs it with your own Apple ID, which is the only Apple account involved.

## Permissions

| Permission | Why |
|---|---|
| Photos and videos | The sending phone reads the folders you choose; the receiving phone stores what it receives. |
| Location in photos | To send photos with their place, as taken. Without it, Android removes places before MediaSync reads them. |
| Camera | To scan the pairing QR code. Nothing is recorded. |
| Nearby devices (Android 13+), or location on Android 10 to 12 | Turbo transfer only: to find the other phone over Wi-Fi Direct. Not used for location. |
| Notifications | Transfer progress, problems and relay allowance warnings. |
| Network, Wi-Fi, running in the background | To transfer while the screen is off or at the scheduled time. |

On the iPhone the app asks for Photos (to read the photos and videos to send; *Full Access* is recommended), Local Network (to reach your receiving device on your Wi-Fi), Camera (to scan the pairing code; nothing is recorded) and background processing (to send while the phone is charging). On computers, the operating system asks whether MediaSync may find devices on the local network (macOS), and Windows and Linux firewalls may need the same. Turbo on Windows may ask for location services before a program can join a Wi-Fi network; MediaSync doesn't use your location.

## Children

MediaSync isn't directed at children.

## Contact

Questions about this policy: open an issue at <https://github.com/danyk20/mediasync/issues>.
