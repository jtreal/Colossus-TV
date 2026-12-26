# Colossus TV

Colossus TV is an Android IPTV player built for landscape tablets. Browse three hours of listings while watching a live preview, then tap the picture to go full screen. The side menu keeps search, channel groups, favourites, multi-view, recordings, playlists and settings within reach.

## Start watching

1. Open **Colossus TV** and choose **M3U link**, **Playlist file**, **Xtream Codes** or **Stalker portal**. Use a provider you have permission to watch. The player supplies no subscription.
2. For M3U, add an XMLTV address if the playlist does not include one. Select **Add playlist**.
3. Tap a channel in the landscape guide to start the preview. Tap the picture to watch full screen. Press and hold a listing for more actions.
4. Use **−2 h** and **+2 h** to move around the schedule. **Now** returns to the current programme.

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

On the device, open the test build and add `http://127.0.0.1:18973/list.m3u` as an M3U link. Confirm that the guide loads automatically, tap **Summit** to play the test pattern, try **+2 h** and **Now**, then tap the preview for full screen. When finished, stop the server with Ctrl+C and run `adb reverse --remove tcp:18973`.

## Project and licence

Colossus TV 1.0.0 is an independent modification of [Tiviate v0.9.28](https://github.com/Amitk2108/tiviate/tree/v0.9.28) by Amit Kumar and the Tiviate contributors. Changes dated 26 December 2026 include a new package and visual identity, tablet setup, a landscape guide with touch navigation, and a separate test build. The Kotlin namespace and database schemas retain upstream names. This build disables upstream self-updates, the shared sync-code relay and direct developer reporting.

The project is distributed under the [GNU General Public License v3](LICENSE). See [NOTICE](NOTICE) for attribution and [PRIVACY.md](PRIVACY.md) for data handling. Colossus TV is independent of TiviMate and IPTV providers.
