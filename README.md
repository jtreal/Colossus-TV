# Colossus TV

Colossus TV is an Android IPTV player for landscape tablets and TV screens. Home shows what is live now with programme artwork, channel logos and time remaining. Browse favourites, jump back into recent channels or open the three-hour tablet guide for a full schedule.

[Download the signed ARM64 APK](https://github.com/jtreal/Colossus-TV/releases/latest) · [Example repository](docs/example/repository.json) · [Privacy](PRIVACY.md)

## On demand

Choose **On demand** from setup or Home. You can use this section without a live TV playlist.

- **Add Jellyfin** signs in to your own server. Enter its base address, including any path prefix, and your account details on the device. Browse video libraries and folders, then select a title for direct playback. Files must be playable by the Android player. This version has no server-side transcoding negotiation or Jellyfin watch-state sync.
- **Add repository** accepts a Colossus source directory. After inspecting the list, select each source to add it. Reopen a multi-source repository to discover changes. Disable a source to hide its bookmarks and enable it to show them again. Removing a source also removes its bookmarks.
- **Add M3U or add-on** accepts an on-demand M3U URL, a JSON catalogue or a Stremio-style HTTP manifest. For HTTP add-ons, the add-on must supply both a catalogue and playable direct HTTP(S) streams. The app does not execute Android extension APKs or handle torrents, external players or DRM in this section.
- Tap the bookmark beside a title to save it in **My library**. Search filters the current page. Back steps out of playback, a folder or the current source.

Try this directory of freely available Blender Foundation films, with links and attribution from the bundled demo. Hosting and availability are controlled by the original sites.

```text
https://raw.githubusercontent.com/jtreal/Colossus-TV/main/docs/example/repository.json
```

A [directory](docs/example/repository.json) has a `sources` array with `name`, `type` and `url` for each source. Supported types are `catalog`, `m3u` and `stremio`. A [catalogue](docs/example/animation.json) has an `items` array. Each entry has `title` and either a video `url` or a nested `catalog` link. Optional fields are `poster` and `description`. Relative links resolve from the document URL. No executable plugins are loaded.

## Updates

Automatic checks default to off. On the landscape setup screen choose **Updates**, or go to **Settings → About**. Choose **Check for updates** for a one-off check or enable **Check for updates automatically** for launch checks at most once a day. Select **Install** to download the APK and open the Android installer. **Later** skips the offered version during automatic checks. Android may ask for permission to install updates from Colossus TV.

Maintainers should increase both Android version fields and sign with the original release key. Publish a stable GitHub release with a tag such as `v1.1.0` and asset `Colossus-TV-1.1.0-arm64.apk`. The updater checks the asset path, size and GitHub SHA-256 digest, then verifies the package ID, version name, increased version code and signing certificate against the installed app. Debug and test builds omit this installer flow.

## Start watching

1. Open **Colossus TV** and choose **M3U link**, **Playlist file**, **Xtream Codes** or **Stalker portal**. Use a provider you have permission to watch. The player supplies no subscription.
2. For M3U, add an XMLTV address if the playlist does not include one. Select **Add playlist**.
3. In **Home**, select a card to feature it. Press **Watch now** or select the same programme again to play it. Use **Add to favourites** to save a channel. Scroll down to browse channel groups or select a programme in **Up next** for reminder and recording options.
4. Open **TV guide**. Tap a channel in the landscape guide to start the preview. Tap the picture to watch full screen. Press and hold a listing for more actions.
5. Use **−2 h** and **+2 h** to move around the schedule. **Now** returns to the current programme.

The artwork comes from your programme guide when available. Colossus TV uses its own generic artwork for missing images. The artwork does not represent additional channels. On phones and portrait tablets, the compact layout remains available.

**Watch demo** adds a selection of Blender Foundation open films hosted by third parties. The demo is optional. Availability, recording, replay and the number of simultaneous streams depend on the provider and device.

## Build from source

Use JDK 21, Android SDK platform 36 and Build Tools 35.0.0. Set `ANDROID_HOME` to the SDK directory or set `sdk.dir` in an untracked `local.properties`. The Gradle wrapper pins Gradle 8.14.3. The default build targets ARM64 Android devices running Android 7.0 or later.

```sh
./gradlew :core:test
./gradlew :app:assembleDebug -Ptestbed
./gradlew :app:assembleRelease
```

The test build uses `tv.colossus.guide.testbed` so it can run alongside `tv.colossus.guide`. Omit `-Ptestbed` to build the main application. For a physical ARM64 test device, use `./gradlew :app:installDebug -Ptestbed`.

Without signing configuration the release is `app/build/outputs/apk/release/app-release-unsigned.apk`. Sign it with your own release key using Android Studio or the Android SDK's `apksigner`. The build also supports a local `keystore.properties` with `storeFile`, `storePassword`, `keyAlias` and `keyPassword`. Keep those credentials private. An update to an existing installation requires the same signing key and a suitable version code.

## Reproduce the guide test

The fixture creates 12 fictional channels, XMLTV listings, logos and a silent 720p HLS colour pattern. It needs Python 3, FFmpeg with libx264, and a connected Android device with debugging enabled. Run these commands from the repository root with just the test device attached.

```sh
python3 tools/sample_feed.py
adb reverse tcp:18973 tcp:18973
python3 -m http.server 18973 --bind 127.0.0.1 --directory tools/fixture
```

On the device, open the test build and add `http://127.0.0.1:18973/list.m3u` as an M3U link. Confirm that the programme titles appear on Home. Open **TV guide**, tap **Summit** to play the test pattern, try **+2 h** and **Now**, then tap the preview for full screen. When finished, stop the server with Ctrl+C and run `adb reverse --remove tcp:18973`.

## Project and licence

Colossus TV 1.1.0 is an independent modification of [Tiviate v0.9.28](https://github.com/Amitk2108/tiviate/tree/v0.9.28) by Amit Kumar and the Tiviate contributors. Changes dated 26 December 2026 include a new package and visual identity, an artwork-led Home screen, tablet setup, a landscape guide with touch navigation, and a separate test build. The Kotlin namespace and database schemas retain upstream names. The production updater uses this repository only. The shared upstream sync-code relay and direct developer reporting remain disabled.

The project is distributed under the [GNU General Public License v3](LICENSE). See [NOTICE](NOTICE) for attribution and [PRIVACY.md](PRIVACY.md) for data handling. Colossus TV is independent of TiviMate and IPTV providers.
