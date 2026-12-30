# Text Detector — Offline Multi-Script Android OCR App

**Text Detector** is a native Android app built with **Kotlin**, **Jetpack Compose**, **Material 3**, and **Google ML Kit Text Recognition** that scans text from photos completely on-device so you can copy, edit, or share it instantly.

## Download

Download [**TextDetector.apk**](https://github.com/mvusk/TextDetector/raw/main/TextDetector.apk) directly (`v1.3.0`, ~60 MB) and open it on your Android device to install.

## Features

- **5 Bundled Offline OCR Script Engines:**
  - **English / Latin**
  - **Chinese** (Simplified & Traditional)
  - **Japanese**
  - **Korean**
  - **Hindi / Devanagari**
- **`All Scripts` Auto Mode** — runs all 5 recognizers in parallel and merges overlapping text regions by native-script score so mixed-language screenshots scan cleanly together.
- **Script Filter Chips** — tap any individual script below the photo to re-scan immediately.
- **Take Photo & Gallery Picker** — camera capture via `FileProvider` and modern Android Photo Picker (no storage permission needed), with `ImageDecoder` support for JPEG, PNG, WebP, HEIC/HEIF, AVIF, and automatic EXIF rotation.
- **Direct Share-to-Scan** — share any photo from Gallery or Screenshots straight to **Text Detector** (`ACTION_SEND`, `image/*`).
- **Interactive Bounding-Box Highlights** — tap any highlighted block on the photo to copy just that block, toggle highlights on/off, or rotate 90° and re-scan.
- **Full Text & Per-Block Copy** — edit extracted text, switch between **Full Text** and **Blocks**, view word count, **Copy All**, or **Share**.
- **Local Scan History** — saves up to 50 recent scans on-device with one-tap copy, share, delete, and clear-all.

## Build from Source

```bash
gradle assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
