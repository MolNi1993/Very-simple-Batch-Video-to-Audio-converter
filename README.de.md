# Video → Audio

Ein Offline-Stapelkonverter für Android: Er holt den Ton aus Videos (und kodiert Audiodateien neu)
und speichert ihn als echte MP3- oder AAC-Datei – vollständig auf dem Gerät.

**Andere Sprachen:** [English](README.md) · [Français](README.fr.md) · [Русский](README.ru.md) · [中文](README.zh.md) · [हिन्दी](README.hi.md)

| Hauptbildschirm | Konvertierung läuft | Einstellungen | Erster Start |
|---|---|---|---|
| <img src="docs/screenshots/de_1_main.png" width="200"> | <img src="docs/screenshots/de_2_progress.png" width="200"> | <img src="docs/screenshots/de_3_settings.png" width="200"> | <img src="docs/screenshots/de_4_language.png" width="200"> |

## Funktionen

- **Stapelkonvertierung:** viele Videos oder Audiodateien auf einmal auswählen (MP4, MKV, AVI, MOV, WebM, MP3, AAC/M4A, FLAC, OGG …).
- **Echte MP3-Kodierung** mit dem LAME-Encoder (128, 192, 256 oder 320 kbit/s) oder **AAC** (kleiner, M4A-kompatibel).
- **Schneiden** auf Start- und Endzeit und **Aufteilen** in Teile beliebiger Minutenlänge.
- **Beliebiger Zielordner** über die System-Dateiauswahl von Android; vorhandene Dateien werden nie überschrieben.
- **Fortschrittsleiste** mit Prozent, vergangener Zeit und geschätzter Restzeit.
- **Arbeitet im Hintergrund weiter** als Vordergrunddienst mit Fortschrittsbenachrichtigung
  (Android 15 und neuer begrenzt diese Art von Hintergrundarbeit auf etwa 6 Stunden pro Tag).
- **11 Sprachen:** English, Deutsch, 中文 (普通话), हिन्दी, Español, Français, العربية, বাংলা, Português, Русский, اردو.
  Die Sprache wird beim ersten Start gewählt und lässt sich später in den Einstellungen ändern.
- **Ausführliches Debug-Protokoll** als .txt-Datei (eine pro Nutzung): in den ersten 24 Stunden nach der
  Installation immer aktiv, danach nur in der ersten Minute nach jedem Start. In den Einstellungen lässt es
  sich sofort einschalten oder der Zeitraum nach jedem Start festlegen (Minuten bis dauerhaft). Anzeigen oder Speichern über das Menü.
- Schaltflächen **Zurücksetzen** und **Beenden**.
- **Datenschutz von Grund auf:** keine Internetberechtigung, keine pauschale Speicherberechtigung, kein Tracking.

## Voraussetzungen

- Android 7.0 (API 24) oder neuer
- ARM64-Gerät (`arm64-v8a`) – das sind fast alle aktuellen Android-Smartphones

## Installation

Die APK von der Seite [Releases](../../releases) herunterladen und auf dem Smartphone öffnen.
Eventuell muss die Installation aus dieser Quelle erlaubt werden.

## Aus dem Quellcode bauen

Voraussetzungen: JDK 17, Android SDK 35, NDK 27.2.12479018, CMake 3.22.1.

```bash
./gradlew assembleRelease
```

Ohne Datei `keystore.properties` wird die Release-APK mit dem lokalen Debug-Schlüssel signiert.
Für einen eigenen Schlüssel `keystore.properties` im Projektordner anlegen:

```properties
storeFile=pfad/zu/ihrem.jks
storePassword=…
keyAlias=…
keyPassword=…
```

Tests: `./gradlew testReleaseUnitTest` · Bildschirmfotos: `./gradlew testReleaseUnitTest -Pscreenshots=true`

## Funktionsweise

Jede ausgewählte Datei wird in den privaten Cache der App kopiert. Androids `MediaCodec` dekodiert die
erste Audiospur; das PCM-Audio wird anschließend mit LAME (MP3) oder dem AAC-Encoder von Android kodiert.
Das Ergebnis wird über das Storage Access Framework in den gewählten Ordner geschrieben, alle temporären
Dateien werden gelöscht.

## Lizenz

GPL-3.0 – siehe [LICENSE](LICENSE). Fremdkomponenten (LAME, AndroidLame-Wrapper): siehe
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
