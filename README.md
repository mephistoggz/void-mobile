<p align="right"><a href="README.tr.md">Türkçe</a></p>

<h1><img src="docs/readme/cover.jpg" width="100%" alt="Void Mobile — Android"></h1>

Download YouTube Music playlists for offline listening on Android. Play them on your phone or pick up where you left off with Android Auto.

**[Download Void for Android](https://github.com/mephistoggz/void-mobile/releases/latest/download/Void.apk)**

## Getting started

1. Open the downloaded APK on a phone running Android 8.0 or later.
2. If Android asks, allow your browser or file manager to install the app.
3. Open Void, choose a theme and search for a song. Sign in to YouTube Music when you want to sync playlists and likes.

[What changed in the latest release?](https://github.com/mephistoggz/void-mobile/releases/latest)

## Save a playlist for the road

Open a playlist and tap **Download all**. When the download finishes, open **Library → Downloads** to play it offline. For a single song, tap **Download** in the player.

<p align="center">
  <a href="screenshots/home.png"><img src="screenshots/home.png" width="180" alt="Home"></a>
  <a href="screenshots/playlist.png"><img src="screenshots/playlist.png" width="180" alt="Playlist"></a>
  <a href="screenshots/library.png"><img src="screenshots/library.png" width="180" alt="Library"></a>
</p>

## Listening on Android

- **Explore the catalogue.** Find tracks, artists, albums and playlists. Browse new releases in Explore and regional rankings in Charts.
- **Local library.** Play audio files from your phone and revisit your favourites and listening history.
- **Manage playlists.** Drag to reorder playlists and tracks. Pick and crop your own cover. Signing in syncs likes and playlists. Deleting an account playlist also deletes it on YouTube Music after confirmation.
- **Pick the right account.** When one Google sign-in holds more than one YouTube Music account, you choose which one to sync with. Switch later from **Settings → Switch account**.
- **Bring Spotify playlists over.** Paste the link of a public Spotify playlist or album under **Library → Spotify**, or pick Void from Spotify’s share menu. Each song is looked up on YouTube Music and added to a new playlist. A link gives the first 100 songs. For longer or private lists, choose an exported CSV file.
- **Watch your listening summary.** Your top songs, artists and hours for this month, this year or all time, told as an animated story. Share the summary card or turn your top songs into a playlist. Counting starts with 1.3.0 and never leaves the phone.

### Sound and playback

- **Shape the sound.** Use a five-band equalizer with presets, normalize volume across tracks or blend songs with up to 12 seconds of crossfade.
- **Mix one song into the next.** Smart mix listens to both songs. It matches the tempo and lines up the beats when they are close, swaps the basses and skips the silence in between. With synced lyrics it places the transition where the two voices do not sing over each other. It does not change a song’s key or arrangement, and it does not separate vocals from the music.
- **Control playback anywhere.** Use the lock screen, notification, home-screen widget or headset. Android Auto lets you browse, search and resume playback from the car.
- **Wind down.** Set the sleep timer for 15–90 minutes or the end of the track. The volume fades before playback stops.
- **Follow the lyrics.** Read synced lyrics from LRCLIB. Use the monochrome theme or let the colours follow the cover art. The interface supports English and Turkish.

![Equalizer curve, sound preferences and sleep timer](docs/readme/audio.jpg)

### Summary, Spotify import and account choice

<p align="center">
  <a href="screenshots/recap.png"><img src="screenshots/recap.png" width="180" alt="Listening summary"></a>
  <a href="screenshots/import.png"><img src="screenshots/import.png" width="180" alt="Import from Spotify"></a>
  <a href="screenshots/accounts.png"><img src="screenshots/accounts.png" width="180" alt="Choosing the account"></a>
</p>

<details>
<summary>View the full sound settings screens</summary>

- [Five-band equalizer](screenshots/equalizer.png)
- [Sound settings](screenshots/sound.png)
- [Sleep timer](screenshots/sleep.png)

</details>

### Player, themes and cover editor

<p align="center">
  <a href="screenshots/player.png"><img src="screenshots/player.png" width="180" alt="Now playing"></a>
  <a href="screenshots/themes.png"><img src="screenshots/themes.png" width="180" alt="Theme selection"></a>
  <a href="screenshots/crop.png"><img src="screenshots/crop.png" width="180" alt="Playlist cover editor"></a>
</p>

## Development

<details>
<summary>Show build, test and release instructions</summary>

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

</details>

## Source and licence

The [Kotlin sources](app/src/main/java/app/nocturne) group the Compose interface, Media3 playback service, audio processors and download queue by feature. Streaming uses [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor) and can be affected by changes at YouTube.

Void Mobile is distributed under [GPL-3.0](LICENSE). Portions adapted from the Mac app retain their MIT licence. See [NOTICE](NOTICE) for attribution.

## More from Void

- [Void Music for Mac](https://github.com/mephistoggz/void-music#readme)
- [Void project website](https://mephistoggz.github.io/void-music/)
