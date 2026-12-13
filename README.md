# QR Barcode Scanner (Android)

A QR code, barcode and fiducial-tag (ArUco / AprilTag) scanner for Android, written in Kotlin with Jetpack Compose, CameraX, ML Kit (on-device) and OpenCV.

## Features

- **Camera scanning with two modes**, switched with the button in the top-right corner (the last mode you used is remembered):
  - **Fast**: closes the camera as soon as a code is found and shows a result screen with the type, date, format, content, actions (Open / Share / Copy / Call / Add contact / Connect to Wi-Fi…), and a regenerated image of the code.
  - **VR (augmented reality)**: draws a live box around every code in view. The value is shown above the box (left-aligned, cut off with "…" when too long) and the encoding type below it. **Tap** a code to open its URL, or copy it if it isn't a URL. **Long-press** always copies.
    - Every unique code seen goes into the **Found** tray. Tap or swipe up the **^** handle at the bottom to open it. From the tray you can open, copy, **Copy all**, **Save all** to history, or **Clear**.
    - **Fiducial tags** (AprilTag 36h11/25h9/16h5, ArUco 4x4/5x5/6x6/original) are detected too. The app estimates each tag's pose and draws a 3D axis on it: X in red, Y in green, Z in blue.
- **Scan Image**: decode codes from a photo in your gallery.
- **History** and **Favorites**: grouped by day, with search, type filter, notes, CSV export and delete.
- **Create**: QR codes (clipboard, URL, text, contact, email, SMS, geo, phone, calendar, Wi-Fi), barcodes (EAN, UPC, Code 128/39/93, Codabar, ITF, Data Matrix, Aztec, PDF417) and ArUco/AprilTag markers.
- **My QR**: a vCard QR of your own contact details, with import from Contacts.
- **Settings**: beep, vibrate, auto-copy, auto-open URLs, history options, fiducial families, 3D axes, and theme.

## Getting the APK

Every push runs the **Build APK** GitHub Actions workflow (`.github/workflows/android.yml`). To get the APK:

1. Open the repository's **Actions** tab and select the latest run.
2. Download the **qr-barcode-scanner-apk** artifact (a zip file).
3. Unzip it and install `app-release.apk` on your phone. You need to allow "install unknown apps" for your browser or file manager.

Builds are signed with the debug key in `keystore/`, which is checked in on purpose. This lets each new build install over the previous one. Don't use this key for a Play Store release.

## Building locally

You need JDK 17 and the Android SDK (platform 35).

```
./gradlew assembleRelease   # app/build/outputs/apk/release/app-release.apk
./gradlew assembleDebug
```

---

# Soundboard (Android)

A second app in this repository (`soundboard/`): a fast, customizable soundboard written in Kotlin with Jetpack Compose. It installs as a separate app called **Soundboard**.

## Features

- **114 built-in sounds** in five groups, plus an empty one for your own:
  - *Classics*: air horn, ba-dum-tss, sad trombone, applause, crickets, drum roll, punch, glass smash…
  - *Announcer*: voice lines like "Ready?", "Go!", "Game over", "You win!", "Fire in the hole!"
  - *Game*: lasers, power-ups, zaps, explosions, sci-fi sounds
  - *Jingles*: short sax, 8-bit, steel drum, strings and brass stingers
  - *Drums*: kick, snare, hi-hats, clap, toms, cowbell, 808
  - *My sounds*: starts empty, for your recordings

  The voice lines, jingles, game and impact sounds are by [Kenney](https://kenney.nl) (CC0, public domain). `soundboard/tools/import_kenney.py` copies them from GitHub ports of Kenney's packs. The rest are synthesized by `soundboard/tools/make_sounds.py`.
- **Full-screen pads**: square pads take the whole screen; when they all fit, they grow as big as possible and are centered. The app always opens on **Favorites**.
- **Side tray**: swipe right (or tap the handle on the left edge) for everything else: switching groups, search, record, add files, rearrange, manage groups, restore built-ins and settings.
- **Low-latency mixer**: any number of sounds play at once through one audio stream, with a limiter so stacked sounds don't distort. Multi-touch works, so you can finger-drum. An optional **Play on touch** mode starts each sound the moment your finger lands.
- **Record** your own sounds with a live waveform. Silence at the start and end is cut off automatically.
- **Sample phone audio** (Android 10+): switch the recorder to *Phone audio* to capture what other apps play (videos, games, music), not the microphone. Android shows its "start recording or casting" prompt; only the sound is kept. Apps can block this (many streaming apps do), and calls and notifications are never included.
- **Add audio files** (MP3, M4A/AAC, OGG, Opus, FLAC, WAV…), or **share** audio from any other app to *Add to Soundboard*.
- **Edit any pad**: name, emoji icon, color, **trim** with a draggable waveform (and *Cut silence*), volume up to 200%, **speed & pitch** (0.5×–2×, with *Deep* / *Chipmunk* presets), **loop**, and what a second tap does (*Layer* / *Restart* / *Stop*).
- **Groups**: create, rename, reorder and delete them, and move pads between them.
- **Rearrange mode**: long-press and drag pads into a new order.
- **Search** across all groups, a **random sound** button, **Stop all**, and a master volume slider.
- Long-press a pad to **share** it as a WAV file (trim applied), duplicate it, favorite it or delete it.
- **Backup / restore** everything (groups, pads, recordings) to a single .zip file.
- Settings: theme (system / light / dark, wallpaper colors), pads per row, emoji-only pads, one-sound-at-a-time mode, lowering other apps' music while a sound plays, vibration, keep screen on. Sounds stop when headphones are unplugged.

## Getting the APK

The **Build APK** workflow builds it on every push, in its own `soundboard` job:

- Download `soundboard.apk` from the **soundboard-latest** release, or
- download the **soundboard-apk** artifact from the run in the **Actions** tab.

It's signed with the same checked-in debug key as the scanner, so new builds install over old ones.

## Building locally

```
./gradlew :soundboard:assembleRelease   # soundboard/build/outputs/apk/release/soundboard-release.apk
```
