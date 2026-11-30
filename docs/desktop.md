# MediaSync on a computer

The desktop app runs on macOS, Windows and Linux. It receives the photos and videos your phones send, keeps them in its own folder and copies them into a backup folder you choose, such as an external disk or a network share. A computer can also send its own photo folders: see [Sending from a computer](#sending-from-a-computer).

The installers are **not signed**: signing costs a yearly fee per platform, which this project doesn't pay. Your system warns about that the first time (see below). To make sure the file is the one the project built, check its checksum.

## Download and verify

1. Open the [latest release](https://github.com/danyk20/mediasync/releases/latest) and download the file for your system:

   | System | File |
   |---|---|
   | macOS (Apple Silicon: M1 or newer) | `MediaSync-X.Y.Z-macos-arm64.dmg` |
   | macOS (Intel) | `MediaSync-X.Y.Z-macos-x64.dmg` |
   | Windows 10/11, 64-bit | `MediaSync-X.Y.Z-windows-x64.msi` |
   | Debian, Ubuntu and similar | `MediaSync-X.Y.Z-linux-amd64.deb` |
   | Fedora, openSUSE and similar | `MediaSync-X.Y.Z-linux-x86_64.rpm` |

   Also download the checksum file for your system, `SHA256SUMS-desktop-macos-arm64`, `-macos-x64`, `-windows-x64` or `-linux-x64`.
2. Compare the file's SHA-256 with the line in the checksum file:
   - macOS and Linux: `shasum -a 256 MediaSync-*` (macOS) or `sha256sum MediaSync-*` (Linux)
   - Windows (PowerShell): `Get-FileHash .\MediaSync-*.msi -Algorithm SHA256`

   The two values must be identical. With the [GitHub CLI](https://cli.github.com/), `gh attestation verify <file> --repo danyk20/mediasync` also proves the file was built by this repository's release workflow.

## Install

### macOS

1. Open the `.dmg` and drag **MediaSync** into **Applications**.
2. Open MediaSync. macOS says it can't verify the app and doesn't open it. (On macOS 14 and older, right-click the app and choose **Open** instead.)
3. Open **System Settings → Privacy & Security**, scroll to the message about MediaSync and click **Open Anyway**, then confirm with your password. You need to do this once per version.
4. When macOS asks to allow MediaSync to find devices on your local network, choose **Allow**. Without it, phones can't reach the app. If you refused, turn it on in **System Settings → Privacy & Security → Local Network**.

On macOS, Finder's **Get Info** shows the version as 1.x.y, because macOS installers can't start at 0; the app's own Settings shows the real version.

### Windows

1. Run the `.msi`. It installs for your user only and needs no administrator rights.
2. SmartScreen says "Windows protected your PC": click **More info**, then **Run anyway**.
3. When Windows Defender Firewall asks, allow MediaSync on **private networks** (your home or office Wi-Fi). On public networks, leave it blocked.

MediaSync appears in the Start menu and on the desktop.

### Linux

```bash
sudo apt install ./MediaSync-*.deb        # Debian, Ubuntu
sudo dnf install ./MediaSync-*.rpm        # Fedora
```

MediaSync appears in the applications menu (Utility). Phones connect to it over the local network, so the firewall must let them in: TCP port 47420 (MediaSync uses another free port if that one is taken; the app then shows it) and UDP port 5353, which mDNS uses to announce the computer. Allow both from your local network only, for example:

```bash
# ufw
sudo ufw allow from 192.168.1.0/24 to any proto tcp port 47420
sudo ufw allow from 192.168.1.0/24 to any proto udp port 5353
# firewalld
sudo firewall-cmd --permanent --add-port=47420/tcp --add-service=mdns && sudo firewall-cmd --reload
```

Use your own network's address range. The identity is kept in the desktop's secret store (GNOME Keyring or KWallet through the Secret Service); without one, MediaSync keeps it in its data folder in a protected file.

## Pair a phone

1. Open MediaSync on the computer: it shows a QR code.
2. On the sending phone, open MediaSync and scan the code (it asks for the camera the first time).
3. Both must be on the same network. Photos and videos arrive on the computer once the phone starts a sync.

Pair each phone once. You can unpair a phone in the app.

## Sending from a computer

A computer can also send its photos and videos to a receiving phone or to another computer running MediaSync. A computer either receives or sends: it doesn't do both.

1. On first start choose **This computer sends**. To change it later, choose **Reset MediaSync** in the settings: the app closes and asks again.
2. Choose **Add folder…** and pick the folders to send. Everything in a folder and below it is sent, once. You can also choose which days to send.
3. Pair the computer with the receiving device, which accepts it once:
   - On the receiving phone, open MediaSync, choose **Add sending phone**, then **Share pairing link** and send the link to this computer (a message, an email or a notes app).
   - On a receiving computer, choose **Add sending device**, then **Copy link**.
   - On this computer, choose **Pair with receiving device**, then **Paste the receiver's link**. On the receiving device, tap **Allow**.

   The link works once, for 5 minutes. Both devices must be on the same network.
4. The computer syncs on the schedule the receiving device set, or when you choose **Sync now**. A timed schedule syncs at each due time while the computer is plugged in. A scheduled time the computer missed (asleep, switched off or on battery) is caught up once, as soon as it's on and plugged in again. When the last one is more than an hour overdue, the sending screen shows a missed-sync note. *Whenever charging* syncs when MediaSync starts and again after the folders have been quiet for 30 seconds, while plugged in. *Manual* syncs only when you choose **Sync now**. A computer that isn't paired never syncs by itself.
5. A photo or video that was sent isn't sent again: a sync after the first one sends nothing new, and renaming a file doesn't send it again.

## Send files once by dropping them

On a computer that sends, drag photos and videos onto the MediaSync window to send them to the paired receiver, once. Nothing is watched afterwards: a file added to a dropped folder later is not sent.

- Drop a folder to send everything in it and below it, or drop single photos and videos.
- Dropped files are sent whatever the send range and the chosen folders say. The photos and videos the receiver already has are not sent again, and other files in the drop are skipped.
- The window says how many photos and videos were queued, and how many other files were skipped.
- Dropped files wait in a queue until they are sent. The queue survives a restart, and a file still unsent after 7 days is taken off it.
- If the receiver is off, the files stay queued and go out at the next sync: the scheduled one, **Sync now**, or the next drop.
- A computer that isn't paired says so and queues nothing. While a computer receives, the window refuses drops.

## Internet sync

Paired phones can reach a receiving computer through the internet, when they share no network. It uses your own free Cloudflare account, as on a phone:

1. On the receiving computer, open **Internet sync** and paste a Cloudflare API token. The token page is linked there; the token is used once to set up the Worker and is not kept.
2. The computer is reached only while MediaSync runs and it's awake. A computer can't be woken over the internet: a sleeping or closed computer waits until it's running again.
3. Phones sending over the internet use the relay when a direct connection isn't possible, within the monthly allowance shown on the row.

## Turbo transfer (Windows and Linux)

On Windows and Linux, a computer that sends can use Turbo transfer (docs/PLAN.md §8.3) for a big backlog, as a phone does. The receiving phone opens a direct Wi-Fi group, and the computer joins it like any Wi-Fi network, then sends over it without the router. The computer never opens such a group itself, so it can't receive over Turbo. macOS doesn't have Turbo yet.

- **The computer leaves its Wi-Fi during Turbo.** It has one Wi-Fi radio, so while it's joined to the phone's group it's off its usual network. Ethernet is unaffected. When Turbo ends, the computer reconnects to the Wi-Fi it prefers, as usual.
- **Windows** uses the Wi-Fi tools that come with it (`netsh wlan`), so it needs no administrator rights. While joined, MediaSync adds a Wi-Fi profile for the phone's network, and removes it afterwards. On recent Windows 11 versions, Windows may need location services on before a program can join a Wi-Fi network. If Turbo can't join the phone's network, turn on location access under **Settings > Privacy & security > Location**. MediaSync doesn't use your location.
- **Linux** uses NetworkManager (`nmcli`), which most desktop distributions have. Without it, Turbo isn't offered.

## Backup folder

In the app's settings, **Choose folder** picks where received photos and videos are copied: a disk, or a network share you have mounted. If the folder isn't reachable, MediaSync keeps the files in its own folder and tries again every few minutes.

## Start at login

The first time a phone pairs, MediaSync starts at login, hidden in the menu bar or tray, so phones can send without you opening the app. Click the tray icon to show the window; **Quit** from the tray menu stops it. You can turn *Start at login* off in the settings, and it stays off.

A computer that sends doesn't turn *Start at login* on by itself: its syncs run while MediaSync is open. To have them run without you opening the app, turn *Start at login* on in the settings.

## Window, sidebar and menus

The window has a sidebar with the screens of this computer's role: Overview, the items for the backup folder, schedule, internet sync, settings and diagnostics on a receiving computer, and folders, waiting, sending order, settings and diagnostics on a sending computer. Pair device opens the pairing screen on both. The window opens at the size and place where you left it; if that place is no longer on a screen, it opens at the default place.

The menu bar has these shortcuts (Control instead of Command on Windows and Linux):

- Command+, opens Settings
- Command+R syncs now (sending computer)
- Command+1 to Command+7 open the sidebar items in order

## Command line

One copy of MediaSync runs per data folder. Running `MediaSync` again (from the Start menu, the Dock, or a terminal) shows the window of the running copy instead of starting a second one. The command line talks to that copy, and it does not need the window.

```text
mediasync                    Show the MediaSync window (starts MediaSync if it is not running)
mediasync --background       Start MediaSync hidden in the tray, if it is not running
mediasync status [--json]    What MediaSync is doing now
mediasync sync-now           Sending computer: start a sync now
mediasync pair <link>        Sending computer: confirm pairing with the link from a receiving computer
mediasync quit               Quit MediaSync
mediasync --help             The help
mediasync --version          The version
```

`status` prints the role, the tray's status line, the port a receiving computer listens on, the paired phones and the backup folder. `--json` prints the same facts on one line.

Exit codes: 0 done; 1 the command failed or its arguments are wrong; 2 MediaSync is not running (`status`, `sync-now`); 3 MediaSync did not answer.

A command only talks to the running copy on the same user account: the command line reads a random token that only you can read, from the data folder. A call takes about a second, as the Java program starts.

**Putting `mediasync` on your PATH**

- **macOS:** the program is `/Applications/MediaSync.app/Contents/MacOS/MediaSync`. Make a wrapper script rather than a symbolic link:

  ```bash
  printf '#!/bin/sh\nexec "/Applications/MediaSync.app/Contents/MacOS/MediaSync" "$@"\n' | sudo tee /usr/local/bin/mediasync && sudo chmod +x /usr/local/bin/mediasync
  ```

- **Linux:** the program is `/opt/mediasync/bin/MediaSync`. `sudo ln -s /opt/mediasync/bin/MediaSync /usr/local/bin/mediasync` works; if in doubt, use the same wrapper script as on macOS with that path.
- **Windows:** the installation has `mediasync.cmd` in `%LOCALAPPDATA%\MediaSync\app\resources`. The `.exe` has no console, so `mediasync.cmd` is the one that prints in a terminal. Add that folder to your user PATH in Settings → System → About → Advanced system settings → Environment Variables (`setx` cuts long PATH values, so avoid it).

**Links**

A `mediasync://pair?...` link (from a receiving computer's *Pair device* screen) opens MediaSync on the sending computer with the pairing confirmation. Nothing is paired until you confirm it in the window, even when the link came from a browser. `mediasync pair <link>` does the same. On macOS the link works once the app has been opened from its final place (the Info.plist registers the scheme then); on Windows and Linux MediaSync registers it for your user each time it starts.

## Where the data lives

| System | Folder |
|---|---|
| macOS | `~/Library/Application Support/MediaSync` |
| Windows | `%APPDATA%\MediaSync` |
| Linux | `~/.local/share/mediasync` (or under `$XDG_DATA_HOME`) |

It holds the identity (a certificate), the database, the settings, the folder for received files (`inbox`), the photos and videos dropped on the window and not sent yet (`dropped-files.txt`) and the log (`logs`). The log is the file to attach when you report a problem.

The command line uses three files there: `control.lock` (held by the running copy; no need to delete it), `control.token` (the random token of the command line, readable by you only) and `control.sock` (the socket; in the temporary folder instead when the data folder path is too long for a socket). A crashed copy leaves nothing that blocks the next start.

## Uninstall

- **macOS:** turn off *Start at login* in the app first, quit it, then drag MediaSync from Applications to the Bin.
- **Windows:** Settings → Apps → MediaSync → Uninstall.
- **Linux:** `sudo apt remove mediasync` or `sudo dnf remove mediasync`.

Uninstalling leaves the data folder above and your backup folder. Delete the data folder to remove the identity and the settings too: the phones must then be paired again.
