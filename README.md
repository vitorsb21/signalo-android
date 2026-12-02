<p align="center">
  <img src="docs/icon.png" width="128" alt="Signalo icon">
</p>

<h1 align="center">Signalo for Android</h1>

<p align="center">A live Wi‑Fi meter for your phone: see how strong your signal is right now, how far your router reaches, which rooms get the best Wi‑Fi, and whether your neighbors are crowding your channel.</p>

<p align="center">
  <a href="https://signaloapp.pages.dev">Website</a> · <a href="../../releases/latest">Download the APK</a> · <a href="https://ko-fi.com/vitorsb">Buy me a coffee ☕</a> · <a href="https://github.com/vitorsb21/signalo">Signalo for Mac</a>
</p>

<p align="center">
  <img src="docs/live.png" width="230" alt="Live tab">
  <img src="docs/range.png" width="230" alt="Range tab">
</p>
<p align="center">
  <img src="docs/neighbors.png" width="230" alt="Neighbors tab">
  <img src="docs/rooms.png" width="230" alt="Rooms tab">
</p>

<p align="center"><sub>Screenshots in Portuguese. The app is in English and Brazilian Portuguese and follows your phone's language.</sub></p>

## Features

**Live**

- **Signal gauge:** signal strength in percent and dBm, updated every second, with a plain‑language rating (Excellent, Good, Fair, Weak, Very weak).
- **Wi‑Fi details:** link speed between your phone and the router, Wi‑Fi type (Wi‑Fi 4, 5, 6, 7), band (2.4, 5 or 6 GHz) and channel.
- **Connection:** how fast the router and the internet answer. If the internet is slow but the router is fast, the problem is your provider, not your Wi‑Fi.
- **Speed test** (download and upload), only when you tap it, with a **history** of your past tests.
- **Signal chart** of the last 5 minutes.

**Range**

- **How far you are from the router**, estimated from signal strength, in meters or feet.
- **A range map** with the router in the middle and rings showing how far excellent, good, weak and edge signal reach.
- **Find the signal by sound:** turn on the beep and walk around. The stronger the signal, the faster and higher it beeps, like a metal detector.
- **Calibration:** stand about 1 m (3 ft) from your router, tap once, and Signalo learns how strong your router really is.

**Neighbors**

- Counts the Wi‑Fi networks around you and shows them on a radar, in red if they share your channel.
- Tells you in plain words whether you need to do anything, and if a better channel is free, which one, with the steps to change it on your router.

**Rooms**

- Walk to each room, tap **Save this spot**, and Signalo keeps that room's signal.
- See every room on a radar around your router and in a list from best to worst.

**Home screen widget**

- A small 2×1 widget with your signal strength and rating. Tap it to open Signalo.

Distances are estimates. Walls, doors and furniture weaken the signal, so a spot behind a wall will look farther away than it is.

## Privacy

- Android only shows your Wi‑Fi network's name, and the networks around you, to apps with **Location** permission, so Signalo asks for it. It never reads or stores where you are, and it never shows or stores your neighbors' network names. If you don't allow it, everything else still works.
- Distance is estimated from signal strength only. No GPS.
- Everything stays on your phone. No account, no ads, no tracking, nothing is shared or uploaded.
- The only internet use: a small check to `1.1.1.1` to time your connection, and the speed test (Cloudflare's speed servers), which runs only when you tap it.

## Requirements

- Android 8 or later, with Wi‑Fi.

## Install

1. On your phone, download `Signalo.apk` from the [latest release](../../releases/latest).
2. Open it. Android will ask you to allow installing apps from your browser (or Files app): allow it once.
3. Tap **Install**, then open Signalo and tap **Continue** on the privacy screen.

Signalo isn't on the Play Store yet, so Play Protect may show a warning the first time. That's normal for apps installed outside the store.

## Build from source

You need JDK 17 and the Android command-line tools.

```bash
./gradlew assembleDebug
```

The APK ends up in `app/build/outputs/apk/debug/`. Release builds are signed with a key that isn't in this repository.

## License

[GPL-3.0](LICENSE). Made by [Vitor](https://github.com/vitorsb21).
