# iPhone app

The iPhone app sends photos and videos to your own receiving device, over your Wi-Fi network or, with internet sync, over
the internet through that device's own Cloudflare Worker. It only sends: it does not receive, and it sends nothing to any
server of ours. This page explains how to install it and how sending works in the background.

## What it sends

- Photos and videos from the Photos library. Live Photos are sent as still images.
- Only originals that are on the iPhone. A photo that exists only in iCloud is downloaded first when the iPhone has
  Wi-Fi; if it cannot be downloaded, it is left for a later run.
- To a receiving device you own: an Android phone or a computer running MediaSync. Over your Wi-Fi network, and over the
  internet when the two share no network (see [Internet sync](#internet-sync)).

## Choosing what to send

Settings > Photos to send: send everything, or only the albums you tick. *Leave out screenshots* keeps them from being
sent. *Dates to send* sends only the photos and videos taken from a first day to a last day, both days included; a day
left empty is not limited. A photo that is left out is never copied, so it does not take time or space. Changing these
choices counts again at once. Dates are shown the way the iPhone writes them.

*Send photos now* on the Home screen opens the Photos picker. The photos you choose go first and are not affected by
these choices. A photo the app cannot read (with limited access, some photos are not allowed) is not added, and the Home
screen says how many were left out.

## Requirements

- iOS 16 or later.
- A receiving device: the MediaSync Android app or the MediaSync desktop app (see [desktop.md](desktop.md)).
- For the free Apple ID install: a Mac or Windows PC with AltServer (AltStore), or a Mac with Sideloadly, or nothing
  extra after SideStore is set up.

## Download and check the file

1. Download `MediaSync-<version>-ios-unsigned.ipa` from the [latest release](https://github.com/danyk20/mediasync/releases/latest).
2. Check the SHA-256 against `SHA256SUMS-ios` on the same release page:

   ```sh
   shasum -a 256 MediaSync-<version>-ios-unsigned.ipa
   ```

3. Optionally verify the build provenance with GitHub's CLI:

   ```sh
   gh attestation verify MediaSync-<version>-ios-unsigned.ipa --repo danyk20/mediasync
   ```

The .ipa is not signed with an Apple identity. Your sideloading app signs it with your own Apple ID when it installs it.

## Install it

Free Apple IDs can sideload apps. Pick one of these; all of them sign the app with your own Apple ID.

- **AltStore** (Mac or Windows PC): install AltServer on the computer, keep the computer and the iPhone on the same Wi-Fi,
  connect the iPhone to the computer once with a cable to pair it, then open AltStore on the iPhone and install the
  .ipa from *My Apps*. A free Apple ID allows three sideloaded apps at a time.
- **SideStore** (no computer after setup): install SideStore once with a computer, then it refreshes the app on the iPhone
  itself. It needs a loopback VPN app on the iPhone, as SideStore's own guide describes. A free Apple ID allows three
  sideloaded apps at a time.
- **Sideloadly** (Mac or Windows PC, cable): open the .ipa in Sideloadly, sign in with your Apple ID, and start. Repeat it
  when the app expires.
- **Xcode** (for developers): run `xcodegen generate` in `iosApp/`, open `iosApp/MediaSync.xcodeproj`, set your team
  under *Signing & Capabilities*, and run it on the iPhone.

## Updates

*Settings* → *Updates* has *Check for updates*. It asks GitHub only when you tap. When a newer version is there, the button *Update with SideStore* (or *AltStore*) opens that app with the new `.ipa`, and it installs the new version as it installs any app. An app that isn't installed isn't offered. With neither installed, *Open the download page* opens the release page.

The first version with this feature has to be installed by hand.

## Expiry: 7 days

An app installed with a free Apple ID stops opening after 7 days. AltStore and SideStore renew it on their own while the
computer (AltStore) or the iPhone (SideStore) can reach their refresh service; Sideloadly needs you to install it again.
When the app stops opening, refresh or reinstall it the same way you installed it. Background sending stops until the
app is renewed.

## First run

1. **Photos:** allow access. *Full Access* is recommended: with limited access, only the photos you chose are sent.
2. **Local Network:** allow it. The iPhone must reach the receiving device on your Wi-Fi network.
3. **Pair:** on the receiving device, show the pairing QR code. On the iPhone, scan it in the app's pairing screen, or
   open it with the Camera app (it offers *Open in MediaSync*), or copy the link and paste it into the app. Then accept
   the iPhone on the receiving device.
4. **Background sending:** see below. Sending also starts when you open the app, if photos are waiting.

## Permissions

- **Photos:** reads the photos and videos to send. They are not changed.
- **Local Network:** finds and talks to your receiving device on your Wi-Fi network.
- **Camera:** scans the pairing QR code. Nothing is recorded or sent.
- **Background processing:** lets iOS run a sync in the background.

## Privacy

Photos go only from your iPhone to your receiving device: over your own Wi-Fi network, or, with internet sync, directly
or through the relay of the Cloudflare Worker in your own account. There is no account, no analytics and no server of
ours in between. The app does not show your photos to anyone else. See [PRIVACY.md](PRIVACY.md) for what the Worker keeps.

## Troubleshooting

- **No receiving device found:** check that both devices are on the same Wi-Fi network and that Local Network is on in
  *Settings > MediaSync*.
- **"Unable to verify app" or the app will not open:** in *Settings > General > VPN & Device Management*, trust the
  Apple ID you signed in with.
- **The app stops opening after a week:** it has expired. Refresh or reinstall it (see *Expiry*).
- **Photos are not sent:** check Photos access in *Settings > MediaSync* and that the iPhone has Wi-Fi.

## Internet sync

When the iPhone and the receiving device share no Wi-Fi network, the iPhone can still send over the internet, through the
receiving device's rendezvous Worker (Cloudflare, bring your own account). It works like Android's internet sync:

- **What works:** the iPhone connects out to the receiving device with a WebRTC data channel. The Worker only passes
  small signed and sealed signals along, and relays the data when a direct path cannot be made. The app shows *Sending
  over the internet* while it does.
- **Only when set up:** the receiving device must have set up internet sync (its Worker). The iPhone learns the Worker
  when it is paired. Until then, sending stays on the local network.
- **Wi-Fi first:** over Wi-Fi that is not limited, or wired. The same rule as the local network.
- **Mobile data is off by default.** *Settings > Use mobile data for internet sync* turns it on. Mobile data may cost
  money, so it is only used after you switch this on.
- **The iPhone never receives:** it only sends. It needs no push notification and no background connection of its own.
  A receiving device must be reachable: an Android phone is woken through Google's messaging, and a computer must be
  running MediaSync.
- **Overnight sync stays best effort:** the iPhone can keep a connection open only while the app runs or during the
  short background time iOS gives it (see *Background sending*). A connection is cut when that time ends, and the next
  run starts over.
- **Speed and the relay:** a direct path is used when the networks allow it. Through the relay the data takes longer,
  and the relayed bytes are reported to the receiving device's Worker, as on the other platforms.

**Testing.** The automated coverage is the golden test vectors of the Worker protocol (shared by the Kotlin and Swift
tests), the Swift unit tests of the app's internet code (in the `MediaSyncTests` target), the Kotlin tests of the
iPhone's internet link, and the JVM end-to-end test of the same protocol between two desktop-side peers. The
end-to-end run from the simulator against a locally started `wrangler dev` Worker is **skipped: not automated yet** (too
heavy for now). Checking the internet path on real devices (an iPhone on mobile data to an Android phone and to a
computer, through the Cloudflare Worker) is a manual step.

## Background sending

The app asks iOS for background time to send new photos. iOS decides when that time is given, so this is best effort:
it is not a schedule, and sending may wait for hours or for days.

- **When it runs:** iOS usually gives the background time overnight, while the phone is charging, on Wi-Fi, and when
  the app has been opened recently. Opening the app once a day keeps sending regular.
- **Only while charging:** on by default, so a background run waits for the charger. It keeps a phone that is not
  plugged in from spending its battery on sending.
- **Wi-Fi only:** a background run does not start on cellular data or in Low Data Mode, unless you turn on mobile data
  for internet sync (see [Internet sync](#internet-sync)).
- **Paused by the phone:** a run stops after the file it is sending when the phone gets hot, or when Low Power Mode is on
  and the phone is not charging. The next run picks up where it stopped.
- **Short refresh:** after a run that did not finish, iOS may also give a short background time of about 30 seconds to
  start the next part.
- **While the app is open:** a new photo or video starts a sync after two seconds of quiet, when the app is on screen
  and the other conditions above are met. Sending also starts when the app comes to the front.
- **Manual sync only:** in Settings, off at first. On, the app runs no background sync, none when it opens and none
  when the photo library changes. Sync now still sends, and so does Try again.
- **Free Apple ID installs:** an app installed with a free Apple ID stops opening after 7 days. Apps such as AltStore
  and Sideloadly renew it while the computer that installed it is reachable. A renewal is needed before background
  sending works again.

The iPhone and the receiving device talk over your local Wi-Fi network, or over the internet with internet sync.
