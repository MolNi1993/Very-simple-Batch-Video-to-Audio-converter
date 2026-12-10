# Video → Audio

An offline batch converter for Android: it takes the sound out of videos (and re-encodes audio
files) and saves it as real MP3 or AAC files – entirely on your device.

**Read this in:** [Deutsch](README.de.md) · [Français](README.fr.md) · [Русский](README.ru.md) · [中文](README.zh.md) · [हिन्दी](README.hi.md)

| Main screen | Conversion running | Settings | First start |
|---|---|---|---|
| <img src="docs/screenshots/en_1_main.png" width="200"> | <img src="docs/screenshots/en_2_progress.png" width="200"> | <img src="docs/screenshots/en_3_settings.png" width="200"> | <img src="docs/screenshots/en_4_language.png" width="200"> |

## Features

- **Batch conversion:** select many videos or audio files at once (MP4, MKV, AVI, MOV, WebM, MP3, AAC/M4A, FLAC, OGG …).
- **Real MP3 encoding** with the LAME encoder (128, 192, 256 or 320 kbit/s) or **AAC** (smaller, M4A-compatible).
- **Trim** to a start and end time and **split** into parts of any number of minutes.
- **Any destination folder** via Android's system file picker; existing files are never overwritten.
- **Progress bar** with percentage, elapsed time and estimated remaining time.
- **Keeps working in the background** as a foreground service with a progress notification
  (Android 15 and newer limit this kind of background work to about 6 hours per day).
- **11 languages:** English, Deutsch, 中文 (普通话), हिन्दी, Español, Français, العربية, বাংলা, Português, Русский, اردو.
  You choose the language on first start and can change it later in the settings.
- **Detailed debug log** as a .txt file (one per use): always active during the first 24 hours after
  installation, afterwards only during the first minute after each start. In the settings you can switch
  it on instantly or set the logging period after each start (minutes up to permanently). View or save it from the menu.
- **Reset** and **Exit** buttons.
- **Private by design:** no internet permission, no broad storage permission, no tracking.

## Requirements

- Android 7.0 (API 24) or newer
- ARM64 device (`arm64-v8a`) – this covers almost all current Android phones

## Installation

Download the APK from the [Releases](../../releases) page and open it on your phone.
You may need to allow installing apps from this source.

## Building from source

Requirements: JDK 17, Android SDK 35, NDK 27.2.12479018, CMake 3.22.1.

```bash
./gradlew assembleRelease
```

Without a `keystore.properties` file the release APK is signed with your local debug key.
To use your own key, create `keystore.properties` in the project folder:

```properties
storeFile=path/to/your.jks
storePassword=…
keyAlias=…
keyPassword=…
```

Tests: `./gradlew testReleaseUnitTest` · Screenshots: `./gradlew testReleaseUnitTest -Pscreenshots=true`

## How it works

Each selected file is copied into the app's private cache. Android's `MediaCodec` decodes the first
audio track; the PCM audio is then encoded with LAME (MP3) or Android's AAC encoder. The result is
written to the chosen folder through the Storage Access Framework, and all temporary files are deleted.

## License

GPL-3.0 – see [LICENSE](LICENSE). Third-party components (LAME, AndroidLame wrapper): see
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
