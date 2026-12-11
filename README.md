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
