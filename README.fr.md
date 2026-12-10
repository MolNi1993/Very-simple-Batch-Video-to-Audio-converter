# Video → Audio

Un convertisseur par lot hors ligne pour Android : il extrait le son des vidéos (et réencode des fichiers
audio) et l’enregistre sous forme de véritables fichiers MP3 ou AAC – entièrement sur votre appareil.

**Autres langues :** [English](README.md) · [Deutsch](README.de.md) · [Русский](README.ru.md) · [中文](README.zh.md) · [हिन्दी](README.hi.md)

| Écran principal | Conversion en cours | Paramètres | Premier démarrage |
|---|---|---|---|
| <img src="docs/screenshots/fr_1_main.png" width="200"> | <img src="docs/screenshots/fr_2_progress.png" width="200"> | <img src="docs/screenshots/fr_3_settings.png" width="200"> | <img src="docs/screenshots/fr_4_language.png" width="200"> |

## Fonctionnalités

- **Conversion par lot :** sélectionnez de nombreuses vidéos ou fichiers audio à la fois (MP4, MKV, AVI, MOV, WebM, MP3, AAC/M4A, FLAC, OGG …).
- **Véritable encodage MP3** avec l’encodeur LAME (128, 192, 256 ou 320 kbit/s) ou **AAC** (plus compact, compatible M4A).
- **Couper** selon une heure de début et de fin, et **découper** en parties d’un nombre de minutes au choix.
- **N’importe quel dossier de destination** via le sélecteur de fichiers d’Android ; les fichiers existants ne sont jamais écrasés.
- **Barre de progression** avec pourcentage, temps écoulé et temps restant estimé.
- **Continue en arrière-plan** en tant que service de premier plan avec notification de progression
  (Android 15 et versions ultérieures limitent ce type de travail en arrière-plan à environ 6 heures par jour).
- **11 langues :** English, Deutsch, 中文 (普通话), हिन्दी, Español, Français, العربية, বাংলা, Português, Русский, اردو.
  La langue se choisit au premier démarrage et peut être modifiée plus tard dans les paramètres.
- **Journal de débogage détaillé** au format .txt (un par utilisation) : toujours actif pendant les 24 premières
  heures après l’installation, ensuite seulement pendant la première minute après chaque démarrage. Dans les
  paramètres, vous pouvez l’activer immédiatement ou régler la durée après chaque démarrage (en minutes ou en
  permanence). Affichage et enregistrement depuis le menu.
- Boutons **Réinitialiser** et **Quitter**.
- **Respect de la vie privée :** pas d’autorisation Internet, pas d’accès global au stockage, aucun pistage.

## Configuration requise

- Android 7.0 (API 24) ou plus récent
- Appareil ARM64 (`arm64-v8a`) – c’est le cas de presque tous les smartphones Android actuels

## Installation

Téléchargez l’APK depuis la page [Releases](../../releases) et ouvrez-le sur votre téléphone.
Il peut être nécessaire d’autoriser l’installation depuis cette source.

## Compiler depuis les sources

Prérequis : JDK 17, Android SDK 35, NDK 27.2.12479018, CMake 3.22.1.

```bash
./gradlew assembleRelease
```

Sans fichier `keystore.properties`, l’APK de release est signé avec votre clé de débogage locale.
Pour utiliser votre propre clé, créez `keystore.properties` dans le dossier du projet :

```properties
storeFile=chemin/vers/votre.jks
storePassword=…
keyAlias=…
keyPassword=…
```

Tests : `./gradlew testReleaseUnitTest` · Captures d’écran : `./gradlew testReleaseUnitTest -Pscreenshots=true`

## Fonctionnement

Chaque fichier sélectionné est copié dans le cache privé de l’application. `MediaCodec` d’Android décode la
première piste audio ; l’audio PCM est ensuite encodé avec LAME (MP3) ou l’encodeur AAC d’Android. Le résultat
est écrit dans le dossier choisi via le Storage Access Framework, puis tous les fichiers temporaires sont supprimés.

## Licence

GPL-3.0 – voir [LICENSE](LICENSE). Composants tiers (LAME, wrapper AndroidLame) : voir
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
