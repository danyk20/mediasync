# iPhone app

The iPhone app sends photos and videos to your own receiving device over your Wi-Fi network. This page describes how
sending works when the app is in the background.

## Background sending

The app asks iOS for background time to send new photos. iOS decides when that time is given, so this is best effort:
it is not a schedule, and sending may wait for hours or for days.

- **When it runs:** iOS usually gives the background time overnight, while the phone is charging, on Wi-Fi, and when
  the app has been opened recently. Opening the app once a day keeps sending regular.
- **Only while charging:** on by default, so a background run waits for the charger. It keeps a phone that is not
  plugged in from spending its battery on sending.
- **Wi-Fi only:** a run does not start on cellular data or in Low Data Mode.
- **Paused by the phone:** a run stops after the file it is sending when the phone gets hot, or when Low Power Mode is on
  and the phone is not charging. The next run picks up where it stopped.
- **Short refresh:** after a run that did not finish, iOS may also give a short background time of about 30 seconds to
  start the next part.
- **While the app is open:** a new photo or video starts a sync after two seconds of quiet, when the app is on screen
  and the other conditions above are met. Sending also starts when the app comes to the front.
- **Free Apple ID installs:** an app installed with a free Apple ID stops opening after 7 days. Apps such as AltStore
  and Sideloadly renew it while the computer that installed it is reachable. A renewal is needed before background
  sending works again.

The iPhone and the receiving device talk over your local Wi-Fi network.
