# Void for Android

A native Android version of [Void](https://github.com/mephistoggz/void-music) (formerly Nocturne),
the macOS music player by Burak Sarıkaya. Written in Kotlin with Jetpack Compose; nothing is shared
with the Swift code, but the data model, the YouTube Music parsing and the feature set follow it.

[Download the Android APK](https://github.com/mephistoggz/void-mobile/releases/latest/download/Void.apk) · [macOS app](https://github.com/mephistoggz/void-music)

[Türkçe](README.tr.md)

## Screenshots

<p align="center">
  <img src="screenshots/home.png" width="19%" alt="Void for Android: home screen with the adaptive theme">
  <img src="screenshots/player.png" width="19%" alt="Void for Android: now playing">
  <img src="screenshots/playlist.png" width="19%" alt="Void for Android: a playlist">
  <img src="screenshots/library.png" width="19%" alt="Void for Android: library">
  <img src="screenshots/themes.png" width="19%" alt="Void for Android: choosing a theme on first launch">
</p>
<p align="center">
  <img src="screenshots/equalizer.png" width="19%" alt="Void for Android: equalizer">
  <img src="screenshots/sound.png" width="19%" alt="Void for Android: sound settings">
  <img src="screenshots/sleep.png" width="19%" alt="Void for Android: sleep timer">
  <img src="screenshots/crop.png" width="19%" alt="Void for Android: cropping a playlist cover">
</p>

## What it does

- Search without an API key (songs, playlists, artists, albums), Explore and Charts.
- Plays the audio of YouTube tracks directly, in the background and with the screen off, with
  notification, lock-screen and headset controls.
- Downloads songs and whole playlists for offline listening.
- Local library: playlists, favourites, history, audio files from the phone.
- Optional YouTube Music sign-in: your playlists and liked songs sync both ways.
- Synced lyrics from LRCLIB, light and dark, Turkish and English.
- Two themes: Normal (black and white, like the icon) and Adaptive, which slowly takes its colours from the cover of the song that is playing.
- Playlists from the phone and from the account in one list that can be dragged into any order; songs inside a playlist can be dragged too.
- A picture of your own as a playlist's cover (kept on the phone).
- When signed in, a playlist made in the app is made on YouTube Music too, and deleting one removes it there after a warning.
- Sleep timer (15 to 90 minutes or the end of the song) that fades the music out before it stops.
- Five-band equalizer with presets, volume normalization and a crossfade of up to 12 seconds between songs.
- A home-screen widget, a favourite button in the notification and on the lock screen, Android Auto (browse, search, resume) and Bluetooth or headset buttons.
- A square crop with drag and pinch when you pick a playlist cover.
- Checks `version.json` in this repository for a newer release and offers the download.

It is distributed as an APK only. Taking audio straight from YouTube is against YouTube's terms,
so it cannot go on Google Play, and it can stop working when YouTube changes something; updating
NewPipeExtractor in `app/build.gradle.kts` is the usual fix.

## Building

Needs JDK 21 and the Android SDK (platform 35, build-tools 35). Point `local.properties` at the
SDK with `sdk.dir=...`, then:

    ./gradlew :app:assembleRelease          # app/build/outputs/apk/release/app-release.apk
    ./gradlew :app:testDebugUnitTest        # parser, download, audio and service tests
    ./gradlew :app:testDebugUnitTest -Plive # also calls the real services
    ./gradlew :app:testDebugUnitTest -Pshots --tests '*ScreensTest*'   # screenshots in app/build/shots

A release build is signed with the key described in `signing/signing.properties` when that file
exists (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`); otherwise it gets the debug key.
Keep the same key for every release, or Android will refuse to install an update over the old one.

## Layout

- `data/`: models, the library (one JSON file written atomically), settings, account sync, local audio.
- `net/`: YouTube Music client and parsers, stream addresses (NewPipeExtractor), lyrics, links, the update check.
- `audio/`: the equalizer, the volume leveller and the crossfade, as Media3 audio processors.
- `playback/`: the Media3 library service (also the Android Auto catalogue), the sleep timer, the widget and the UI's connection to it.
- `download/`: the download queue and its foreground service.
- `ui/`: Compose screens, themes and strings.

## Licence

GPL-3.0 (see `LICENSE`), because it links NewPipeExtractor. Parts ported from the macOS app are
MIT, © Burak Sarıkaya (see `NOTICE`).
