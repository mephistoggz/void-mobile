<h1 align="center">Void Mobile</h1>

<p align="center">A native Android music player. Save playlists for offline listening, tune the sound and take your library on the road with Android Auto.</p>

<p align="center"><strong>Android 8.0+ · Kotlin · Jetpack Compose</strong></p>

<p align="center"><a href="https://github.com/mephistoggz/void-mobile/releases/latest/download/Void.apk">Download for Android (APK)</a> · <a href="https://github.com/mephistoggz/void-mobile/releases">Release notes</a> · <a href="https://github.com/mephistoggz/void-music">Mac app</a> · <a href="https://mephistoggz.github.io/void-music/">Website</a> · <a href="README.tr.md">Türkçe</a></p>

<p align="center">
  <a href="screenshots/home.png"><img src="screenshots/home.png" width="23%" alt="Home"></a>
  <a href="screenshots/player.png"><img src="screenshots/player.png" width="23%" alt="Now playing"></a>
  <a href="screenshots/library.png"><img src="screenshots/library.png" width="23%" alt="Library"></a>
</p>

## Getting started

1. On a phone running Android 8.0 or later, download [Void.apk](https://github.com/mephistoggz/void-mobile/releases/latest/download/Void.apk).
2. Open the APK. If Android asks, allow your browser or file manager to install the app.
3. Open Void, choose a theme and search for a song. Sign in to YouTube Music when you want to sync playlists and likes.

## Listening on Android

- **Explore the catalogue.** Find tracks, artists, albums and playlists. Browse new releases in Explore and regional rankings in Charts.
- **Listen offline.** Download individual tracks or entire playlists. Your library also holds audio from your phone, favourites and listening history.
- **Manage playlists.** Drag to reorder playlists and tracks. Pick and crop your own cover. Signing in syncs likes and playlists. Deleting an account playlist also deletes it on YouTube Music after confirmation.
- **Shape the sound.** Use a five-band equalizer with presets, normalize volume across tracks or blend songs with up to 12 seconds of crossfade.
- **Control playback anywhere.** Use the lock screen, notification, home-screen widget or headset. Android Auto lets you browse, search and resume playback from the car.
- **Wind down.** Set the sleep timer for 15–90 minutes or the end of the track. The volume fades before playback stops.
- **Follow the lyrics.** Read synced lyrics from LRCLIB. Use the monochrome theme or let the colours follow the cover art. The interface supports English and Turkish.

## Inside the app

<p align="center">
  <a href="screenshots/playlist.png"><img src="screenshots/playlist.png" width="23%" alt="Playlist"></a>
  <a href="screenshots/themes.png"><img src="screenshots/themes.png" width="23%" alt="Themes"></a>
  <a href="screenshots/crop.png"><img src="screenshots/crop.png" width="23%" alt="Cover editor"></a>
</p>

<p align="center">
  <a href="screenshots/equalizer.png"><img src="screenshots/equalizer.png" width="23%" alt="Equalizer"></a>
  <a href="screenshots/sound.png"><img src="screenshots/sound.png" width="23%" alt="Sound settings"></a>
  <a href="screenshots/sleep.png"><img src="screenshots/sleep.png" width="23%" alt="Sleep timer"></a>
</p>

## Building and testing

Use JDK 21 and Android SDK Platform 35 with Build Tools 35. Set the SDK path with `sdk.dir` in `local.properties`.

```sh
git clone https://github.com/mephistoggz/void-mobile.git
cd void-mobile
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleRelease
```

The APK is written to `app/build/outputs/apk/release/app-release.apk`. Add `-Plive` to the test command to exercise network services. To generate screenshots, add `-Pshots --tests '*ScreensTest*'`.

For signed releases, put the keystore in `signing/` and configure `storeFile`, `storePassword`, `keyAlias` and `keyPassword` in `signing/signing.properties`. The build falls back to a debug key when that file is absent. Updates must use the same signing key as the installed APK.

Publish the APK as `Void.apk` and update [version.json](version.json) for the in-app update check. To reach users of 1.2.0, also update the [original update manifest](https://github.com/mephistoggz/void-music/blob/main/android/version.json).

## Source and licence

The [Kotlin sources](app/src/main/java/app/nocturne) group the Compose interface, Media3 playback service, audio processors and download queue by feature. Streaming uses [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor) and can be affected by changes at YouTube.

Void Mobile is distributed under [GPL-3.0](LICENSE). Portions adapted from the Mac app retain their MIT licence. See [NOTICE](NOTICE) for attribution.
