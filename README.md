<p align="right"><a href="README.tr.md">Türkçe</a></p>

<h1><img src="docs/readme/cover.jpg" width="100%" alt="Void Mobile — Android"></h1>

Download YouTube Music playlists for offline listening on Android. Play them on your phone or pick up where you left off with Android Auto.

## Void Music 1.5.2

Resizable widgets, recent playlists, landscape clips in Canvas and a 12-second retry prompt for stalled previews. The link below points to the public release.

**[Download Void for Android](https://github.com/mephistoggz/void-mobile/raw/main/release/Void-Music-2.0.1.apk)**

## Void 1.5.1

Flow keeps the bottom bar visible, prioritizes vertical videos and preloads parts of up to 10 upcoming videos. Preloading uses mobile data.

## Void 1.5.0

Clip and AMV preload videos. Hold for 2× speed, tune recommendations and revisit Flow history. All-time recap combines unique local and accessible YouTube Music songs without estimating historical play time. Also includes Turkish phonetic readings, lyric cards, a recognition tile, launcher icons, transparent widgets and per-network audio quality.

Swipe horizontally between tabs, open Discover from Home and use Flow in the bottom bar for audio, video or AMV previews. Double tap to like or add the original track to a playlist. Optional online lyric translation sends lyrics to Google Translate when requested. Language packs and user API keys are not required. The unofficial web interface may change or rate limit requests.

Swipe through 20-second song previews based on your listening history. Identify nearby music with an 8-second microphone sample. YouTube Music history syncs both ways by default when signed in. Manage it in Settings → Account.

When you start identification, only an acoustic fingerprint is sent to Shazam. Previews and local files are excluded from YouTube Music uploads. Online songs played for at least 30 seconds are reported when paused, changed or finished.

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
- **Pick the right account.** Right after you sign in with Google, a panel opens like YouTube’s own “Accounts” screen: the Google account’s name and address, then each channel with its picture, @name and subscriber count. Tap the one to sync with. Switch later from **Settings → Switch account**.
- **Bring Spotify playlists over.** Sign in with your Spotify account under **Library → Spotify**. You sign in on Spotify’s own page, and Void never sees your password. Your own playlists, private and long ones included, and your Liked Songs are listed. The songs of the one you pick are looked up on YouTube Music and put into a new playlist. This reads Spotify’s web player, which Spotify does not offer for this purpose, so it can stop working when the page changes. Without signing in you can still paste the link of a public playlist (first 100 songs) or choose an exported CSV file.
- **Watch your listening summary.** This month, this year or all time, told as a story in loud colours and big type: total minutes, the song you opened the period with, your number one artist and song, that song’s road month by month, and your listening hours. Under each page the song it is about plays from its middle, and the pictures move with the music. What you were playing waits and carries on when the summary closes. Share the summary card or turn your top songs into a playlist. Counting starts with 1.3.0 and never leaves the phone.

### Sound and playback

- **Shape the sound.** Use a five-band equalizer with presets, normalize volume across tracks or blend songs with up to 12 seconds of crossfade.
- **Mix one song into the next.** Smart mix listens to the last half minute of the song that ends and the first 15 seconds of the next. It leaves out the silence and the fade at the end. When the tempos are close it eases the old song to the new tempo, lays the beats on top of each other, swaps the basses on a beat and sweeps the old song away with a filter. When they do not fit, the old song thins out and leaves with an echo. Skipping to another song does not cut the old one off either; it closes briefly. The player says what is being done during a transition, and **Settings → Recent transitions** lists the latest ones. It does not change a song’s key or separate vocals from the music.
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
