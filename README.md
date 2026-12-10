<div align="center">
    <img src="./art/icon.svg" width="128" height="128" alt="KiTune icon"/>
    <h1>KiTune</h1>
    <p>Music streaming for Android, using YouTube Music</p>
</div>

KiTune is my fork of [ViTune](https://github.com/bartoostveen/ViTune), which is itself a continuation of [ViMusic](https://github.com/vfsfitvnm/ViMusic). I keep it going and add the things I want.

<p align="center">
  <img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="30%" />
  <img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="30%" />
  <img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="30%" />
</p>

## What it does

- Plays songs and videos from YouTube Music, also in the background
- Caches songs for offline playback, and plays the music already on your phone
- Synced and word-synced lyrics
- Local playlists, with optional sync through Piped
- Imports playlists from YouTube
- Shows what you're listening to on Discord
- Sleep timer, audio normalization and Android Auto

## Install

Grab an APK from the [releases](https://github.com/YeahAkis/KiTune/releases). For a phone you want `arm64-v8a`. If you're not sure, `universal` works everywhere.

### Coming from ViTune

KiTune installs as a separate app. In ViTune, go to Settings > Database > Backup. Install KiTune, restore that file from the same place, and once everything is there you can uninstall ViTune. Cached songs and settings don't carry over.

## How playback works

KiTune asks YouTube directly for the audio. If that fails it tries NewPipe Extractor, and then yt-dlp. You can change which one goes first in the settings, and update yt-dlp from inside the app when YouTube changes something.

## Building

You need JDK 25, the Android SDK with NDK `29.0.14206865` and CMake `4.1.2`, and Python 3.14 for the yt-dlp part.

```sh
./gradlew :app:assembleDebug
```

The APKs end up in `app/build/outputs/apk/debug/`.

## Credits

- [vfsfitvnm](https://github.com/vfsfitvnm) for ViMusic
- [25huizengek1](https://github.com/25huizengek1) and [bartoostveen](https://github.com/bartoostveen) for ViTune
- [ionicons](https://github.com/ionic-team/ionicons) for the in-app icons

Licensed under the [GPL-3.0](./LICENSE).

## Disclaimer

This project is not affiliated with or endorsed by YouTube or Google. Trademarks belong to their owners.
