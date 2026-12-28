# Colossus TV

Colossus TV is an Android IPTV player for phones, tablets and TV screens. Home shows what is live now with programme artwork, channel logos and time remaining. Browse favourites, jump back into recent channels or open the three-hour tablet guide for a full schedule.

[Download the signed universal APK](https://github.com/jtreal/Colossus-TV/releases/download/v1.4.5/Colossus-TV-1.4.5-universal.apk) · [Example repository](docs/example/repository.json) · [Privacy](PRIVACY.md)

## Supported devices

Install **Colossus-TV-1.4.5-universal.apk** on Android 7.0 (API 24) or later. It includes 32-bit and 64-bit ARM and Intel libraries. Android selects the right ones during installation. Existing users can install over the previous signed release to keep their data.

- **Android TV and Google TV** use the TV launcher and remote navigation. This includes compatible boxes and sticks such as the [MECOOL KD3](https://www.mecool.com/products/mecool-kd3-android-tv-stick). Use the directional pad to highlight an item, OK to open it and Back to return.
- **Fire TV** devices running Android-based [Fire OS 6 or later](https://developer.amazon.com/docs/fire-tv/fire-os-overview) meet the Android version requirement. Check the [device model](https://developer.amazon.com/docs/device-specs/device-specifications-fire-tv-streaming-media-player) and whether it allows sideloading. Fire OS 5 and Amazon [Vega OS](https://developer.amazon.com/apps-and-games/blogs/2026/10/port-your-tv-app-to-react-native-with-adbt) are incompatible.
- **Android phones and tablets** retain touch controls. Landscape tablets get the wide Home and guide layouts.

Playback depends on the device, codec and source. See the [1.4.5 package and Fire TV checks](docs/1.4.5-tests.md) and earlier [display and navigation checks](docs/1.3.0-tests.md). The KD3 has not been tested directly.

## Changes in 1.4.5

- The top menu now places **TV Guide**, **Movies**, **TV Series** and **Streaming** together. Streaming was previously called Online Sources. Full-screen artwork continues behind the menu. Turn on **Particle background** in **Settings → Appearance** for the optional animated Home and Welcome background.
- The compact guide fits more channels by reducing the preview area. The clock moves to the top bar and the selected channel logo replaces the circular timer. Remaining time stays in the grid. The update enables the compact preview once. Turn off **Smaller video preview in the TV guide** under **Settings → Appearance → TV guide** to keep the larger preview instead.
- Pause on a live channel in the idle TV guide to request a muted picture. This can briefly use a subscription connection. Turn off **Channel stills** in the same settings section for logos only.
- Playlist setup waits for guide import and channel matching. If listings are unavailable, continue with the channels or retry a failed guide update.
- Remote navigation in the guide and Streaming reduces repeated image loading and scrolling work. The demo opens a temporary guide and leaves saved playlists alone.

## Changes in 1.4.4

- Select a Gotaku or Re:ANIME title and choose an episode. Its own watch page opens in Colossus. **Search all** remains a separate action.
- Browse featured artwork, summaries where available and poster rows for each built-in provider. **Browse** opens that source. **Grid** switches back to a full listing.
- Poster rows load as you scroll. The selected title can load extra details after a short pause. **Viewing options** lets you hide the extra rows.

## Changes in 1.4.3

- **TV Series** and **Movies** now open directly from the main menu. Both keep the navigation bar visible. Switching between them keeps a single entry in the Back history.
- **TV guide** opens from Home without automatically starting the last channel. Select a channel for a preview, then select it again for full screen.
- **Online Sources** adds featured artwork, descriptions and two browsable anime catalogues. Search results, Continue watching and recent Jellyfin titles show available thumbnails.
- Missing wide images can fall back to cover art. Refresh your playlist to import extra poster fields from Xtream.

## Changes in 1.4.2

- In the native Online Sources player, open **Tracks** to select audio and subtitles independently. Turn subtitles off or combine the languages the video offers. Embedded players have their own controls. Captions drawn into the video cannot be turned off.
- For KickAssAnime, **Try Japanese audio** or **Try English audio** looks for the same episode in the other language. When a match is available, playback resumes near the current position. Timing may vary between editions.
- The remote starts on content in Online Sources. Back returns to your previous selection. When a single server leads to a list of mirrors, the app opens that list directly.
- In **Settings → Playlists → Network diagnostics**, choose **Run checks** to test connectivity, DNS, supported account details and samples from the active playlist. A short response check can help explain a playback failure. It cannot identify who blocked a request or guarantee that a full video will play.

## TV Guide, Movies and TV Series

Add an IPTV subscription using **Xtream Codes**, **M3U link**, **Playlist file** or **Stalker portal**. Use **TV Guide** for channels and **TV Series** and **Movies** for your provider’s library. The available titles depend on your subscription. If you already use an M3U playlist, refresh it once after updating.

For a plain HTTP(S) M3U playlist, the importer looks for movie and series tags, paths such as `/movie/` and `/series/`, video files, category names and episode markers such as `S02E04`. Entries that require special per-stream headers, catch-up handling or DRM stay in the channel player. Xtream panel links use the provider’s library API.

If the playlist fails to load, choose **Change details** or press Back to correct the form. The draft lasts for that setup attempt. Leaving the form or restarting the app discards it.

On tablets the arrow in the upper left steps back one level. Tap a playing video to reveal its controls. The remote’s Back key still works.

## Streaming

Choose **Streaming** from setup or Home. Jellyfin, custom sources and **My library** work independently of an IPTV subscription.

- **Gotaku** and **Re:ANIME** use the providers’ own HTTPS players in Android System WebView. Re:ANIME lists episodes marked playable. Gotaku uses its published watch link and latest episode numbers, so individual numbers can have gaps. Press Play on the page if needed. Use its controls for servers, subtitles and language choices. These players do not use native track mixing, downloads or progress sync. You can bookmark titles and mark episodes watched manually.
- In **Viewing options**, turn off **Gotaku and Re:ANIME web players** to remove both from browsing and search, or **Show poster rows for other providers** to hide the other seven previews. The directory also lets you re-enable individual sources. The browsing layout takes inspiration from [AnimeTV](https://github.com/paregi12/AnimeTV).
- **Providers** jumps to the built-in players and your connections.

- Browse KickAssAnime, WcoAnimeSub, WcoAnimeDub, AnimeHeaven, WCOStream, FboxTV and AsiaFlix. Select a title, episode and available server. Audio, subtitle and quality options vary by title. KickAssAnime supports a Japanese or English preference.
- Choose **Latest** in WcoAnimeSub and WcoAnimeDub. Text queries in these two sources currently return home page results. Some titles require a provider subscription. The player can try another server for the same episode when alternatives are available. See the [tablet playback checks](docs/online-playback.md).
- The seven integrations are built from a [subset of open source code](app/src/providers/NOTICE). They do not require an external app. Only watch content you have permission to access. Providers may require a subscription, change their sites, restrict availability or offer unsupported video hosts. FboxTV uses a foreground Android WebView for embedded playback.
- **Add Jellyfin** signs in to your own server. Enter its base address, including any path prefix, and your account details on the device. Browse video libraries and folders, then select a title for direct playback. Files must be playable by the Android player. Enable progress sync in **Viewing options** to report online playback to Jellyfin. Direct playback requires a compatible file and codec.
- **Add repository** accepts a Colossus source directory. After inspecting the list, select each source to add it. Reopen a multi-source repository to discover changes. Disable a source to hide its bookmarks and enable it to show them again. Removing a source deletes its bookmarks, downloads and local playback history across profiles.
- **Add catalogue or add-on** accepts an on-demand M3U URL, a JSON catalogue or a Stremio-style HTTP manifest. For HTTP add-ons, the add-on must supply both a catalogue and playable direct HTTP(S) streams. The app does not execute Android extension APKs or handle torrents, external players or DRM in this section.
- Tap the bookmark beside a title to save it in **My library**. For custom sources, search filters the current page. Back steps out of playback, a folder or the current source.

### Finding and watching a title

- **Search all** searches enabled online sources. Results arrive as sources respond. WcoAnimeSub and WcoAnimeDub filter popular and recent listings. Custom catalogues filter their top level. This search excludes IPTV. Provider status describes the most recent browse request.
- **Continue watching** remembers native playback separately for each profile. **Recently added** lists Jellyfin films and episodes. Both appear in Streaming and on the wide Home screen when available. Set a PIN under **Settings → Parental control**, then choose protected profiles in **Settings → Profiles**.
- Open **Viewing options** to select audio and subtitle preferences, set an adaptive quality limit, or show codec, resolution and bitrate when available. The next episode countdown requires another episode in the current list. Skip controls require Jellyfin intro or credits markers. Embedded web players use their own controls and history.
- The app keeps your grid position during a visit and briefly caches catalogue pages. **Refresh** requests a new listing. Low-memory mode limits artwork memory, parallel searches and page size. Jellyfin loads up to 72 items per page, or 36 in low-memory mode.

### Offline viewing

Choose **Download** beside a Jellyfin film or episode, or **Download season** on a season page. The server must allow downloading the original file. Embedded tracks stay in the file. Where available the app also saves an external WebVTT subtitle in the selected language.

In **Streaming → Downloads**, pause, resume, retry, play or delete a file. Resume continues partway through when the server supports byte ranges and supplies a file validator. Otherwise the download can restart. **Viewing options** defaults to Wi-Fi only, an 8 GB allowance shared by all profiles and no automatic deletion. Lowering the allowance leaves existing files in place. Optional automatic deletion runs when playback finishes.

Custom JSON catalogues can explicitly offer a file by adding `"download": true` to a playable item or list editions using `"downloads": [{"quality":"720p","url":"film.mp4","subtitle":"film.vtt"}]`. Only enable this for files you may distribute. The built-in web providers are streaming only.

### Adding a catalogue

Try this directory of freely available Blender Foundation films, with links and attribution from the bundled demo. Hosting and availability are controlled by the original sites.

```text
https://raw.githubusercontent.com/jtreal/Colossus-TV/main/docs/example/repository.json
```

A [directory](docs/example/repository.json) has a `sources` array with `name`, `type` and `url` for each source. Supported types are `catalog`, `m3u` and `stremio`. A [catalogue](docs/example/animation.json) has an `items` array. Each entry has `title` and either a video `url` or a nested `catalog` link. Optional fields are `poster` and `description`. Relative links resolve from the document URL. No executable plugins are loaded.

### Optional proxy

Open **Streaming → Proxy · Direct**. Supply a trusted HTTP forward proxy as `host:port`, enter credentials if it requires Basic authentication and select **Save settings**. The app does not supply a proxy.

- **Direct** is the default. With a saved address, **Try proxy** is available on supported errors.
- **Automatic** tries direct first and retries eligible requests once through your proxy on connection failures or HTTP 502–504. Certificate errors and access denials do not trigger fallback.
- **Manual** sends supported requests through the proxy from the start. If the proxy fails, the app reports an error.

This covers the seven original providers and both web players. **Include Jellyfin** is optional. IPTV, custom repositories and app updates keep their existing connections. Embedded playback requires a WebView with proxy support for proxied connections and cannot use proxy credentials. See [Privacy](PRIVACY.md) before enabling a proxy.

## Updates

Automatic checks default to off. On the landscape setup screen choose **Updates**, or go to **Settings → About**. Choose **Check for updates** for a one-off check or enable **Check for updates automatically** for launch checks at most once a day. With automatic checks on, **Background update notifications** can also show release notes when the app is closed. Select **Install** to download the APK and open the Android installer. **Later** skips the offered version during automatic checks. Android may ask for permission to install updates from Colossus TV.

Starting with the updater in 1.4.5, compatible Android installers can receive a matching compilation profile together with the next APK. Android decides when to compile. A standalone APK can also stage its profile for later optimization. For an ADB install with matching metadata, run `python3 tools/install_universal.py Colossus-TV-1.4.5-universal.apk` with one connected device.

Maintainers should increase both Android version fields and sign with the original release key. Publish a stable GitHub release with a tag such as `v1.4.5` and asset `Colossus-TV-1.4.5-universal.apk`. To keep 1.1.0 clients working, also upload a byte-identical copy named `Colossus-TV-1.4.5-arm64.apk` for that version’s updater. Match both filenames to the new tag on subsequent releases. The updater checks the asset path, size and GitHub SHA-256 digest, then verifies the package ID, version name, increased version code and signing certificate against the installed app. Debug and test builds omit this installer flow.

## Start watching

1. Open **Colossus TV** and choose **M3U link**, **Playlist file**, **Xtream Codes** or **Stalker portal**. Use a provider you have permission to watch. The player supplies no subscription.
2. For M3U, add an XMLTV address if the playlist does not include one. Select **Add playlist**.
3. On TV, use Down from the top menu to focus **Watch now**. In **Home**, select a card to feature it. Press **Watch now** or select the same programme again to play it. Use **Add to favourites** to save a channel. Scroll down to browse channel groups or select a programme in **Up next** for reminder and recording options.
4. Open **TV guide**. Tap a channel in the landscape guide to start the preview. Tap the picture to watch full screen. Press and hold a listing for more actions.
5. Use **−2 h** and **+2 h** to move around the schedule. **Now** returns to the current programme.

The artwork comes from your programme guide when available. Colossus TV uses its own generic artwork for missing images. The artwork does not represent additional channels. On phones and portrait tablets, the compact layout remains available.

**Watch demo** opens a temporary guide for Blender Foundation open films hosted by third parties. Exiting the demo discards its temporary playlist and listings. Availability, recording, replay and the number of simultaneous streams depend on the provider and device.

## Build from source

Use JDK 21, Android SDK platform 36 and Build Tools 35.0.0. Set `ANDROID_HOME` to the SDK directory or set `sdk.dir` in an untracked `local.properties`. The Gradle wrapper pins Gradle 8.14.3. The default build includes `armeabi-v7a`, `arm64-v8a`, `x86` and `x86_64` in one APK.

```sh
./gradlew :core:test
./gradlew :app:assembleDebug -Ptestbed
./gradlew :app:assembleRelease
python3 tools/verify_universal.py app/build/outputs/apk/release/app-release-unsigned.apk
```

The test build uses `tv.colossus.guide.testbed` so it can run alongside `tv.colossus.guide`. Omit `-Ptestbed` to build the main application. Use `./gradlew :app:installDebug -Ptestbed -PtvTest` to exercise the TV layout on a tablet with a D-pad. Production builds always detect the device automatically.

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

Colossus TV 1.4.5 is an independent modification of [Tiviate v0.9.28](https://github.com/Amitk2108/tiviate/tree/v0.9.28) by Amit Kumar and the Tiviate contributors. Changes through 28 December 2026 include a new package and visual identity, an artwork-led Home screen, tablet setup, a landscape guide with touch navigation, and a separate test build. The Kotlin namespace and database schemas retain upstream names. The production updater uses this repository only. The shared upstream sync-code relay and direct developer reporting remain disabled.

The project is distributed under the [GNU General Public License v3](LICENSE). See [NOTICE](NOTICE) for attribution and [PRIVACY.md](PRIVACY.md) for data handling. Colossus TV is independent of TiviMate and IPTV providers.
