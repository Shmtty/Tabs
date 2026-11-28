# Tabs

Chords, tabs and chord shapes for the Light Phone III. Built with the [Light SDK](https://github.com/lightphone/light-sdk).

<p>
  <img src="screenshots/home.png" width="200" alt="Recent songs">
  <img src="screenshots/circle.png" width="200" alt="Circle of fifths">
  <img src="screenshots/key.png" width="200" alt="Chords in a key">
  <img src="screenshots/chord.png" width="200" alt="Chord search">
</p>

## What it does

- **Search** songs and open chord sheets and tabs. Results show the type (Chords, Tab, Ukulele, Bass) and version.
- **Read** in a large monospace sheet. Long lines wrap to the screen, with chords kept over the right words and tab staffs wrapped as a block.
- **Auto-scroll:** tap the sheet to start or stop. The volume keys change the speed while it runs.
- **Capo:** tap "Capo: 2nd Fret" to switch to the chords you'd play with no capo, and back.
- **Chord shapes:** tap any chord for guitar, ukulele or piano fingerings. Tap a diagram for other voicings.
- **Strum patterns:** tap the song title to see the song's strum pattern, if it has one.
- **Favorites:** tap the heart to save a song on the phone. Favorites open without a connection.
- **Circle of fifths:** spin the wheel, tap a key to see its seven chords by scale degree, or tap the middle to look up any chord by name ("A flat minor", "C maj 7", "D/F#"…).

Black and white, Light SDK components and icons, no settings screen, no feeds.

## Install

1. Download the APK from [Releases](https://github.com/Shmtty/tabs/releases).
2. Sideload it on your Light Phone III, either with
   - USB: `adb install -r tabs.apk`, or
   - Wi-Fi: Light's Tool Manager (see [Installing Tools Locally](docs/sideloading/README.md)).

The APK is signed with the Light SDK's public development key. Installing a newer release with `adb install -r` (or through the Tool Manager) keeps your favorites.

## Data and privacy

- Songs are searched and loaded from ultimate-guitar.com. That is the only server the tool talks to. Searches and the pages you open go to that site, as they would in a browser.
- Favorites, the recent list and your few choices (capo, chord instrument, scroll speed) are stored only on the phone.
- No accounts, no analytics, no tracking, no ads.

Tabs is a community tool. It is not affiliated with Light or with Ultimate Guitar.

## Build

You need JDK 17 and the Android SDK (platform 36).

```sh
./gradlew :tool:assembleRelease -DlightSdk.toolOnly=true
```

The APK lands in `tool/build/outputs/apk/release/`. Unit tests (chord parsing, transposing, wrapping, shapes):

```sh
./gradlew :tool:testDebugUnitTest -DlightSdk.toolOnly=true
```

The tool's code is in [`tool/`](tool). Everything else in this repository is the Light SDK, unchanged; its README is in [SDK_README.md](SDK_README.md).

## License

MIT. The Light SDK is © The Light Phone (see [LICENSE](LICENSE)); the code in `tool/` is © Shmtty under the same license.
