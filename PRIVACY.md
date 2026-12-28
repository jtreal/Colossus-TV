# Colossus TV privacy

Updated 28 December 2026 for Colossus TV 1.4.5.

## Playlists and viewing

The app stores your playlists, provider settings, preferences, favourites, viewing history and guide data on the device. Your provider receives requests for listings, artwork, streams and authentication. It can see your IP address and which items you request. A playlist can point to other hosts. Background refresh and scheduled recordings can contact those hosts when the app is closed. Some providers use unencrypted HTTP. Prefer HTTPS where available.

When the TV guide is idle, pausing on a live channel can briefly open its stream to fetch a muted still. The provider receives a playback request and may count it against your connection limit. Stills are cached in memory. To disable these requests, turn off **Channel stills** in **Settings → Appearance → TV guide**.

Choosing **Watch demo** opens a temporary guide with Blender Foundation films and artwork served by third parties. Those services receive requests directly from the device. The demo keeps its playlist and guide in memory for the session.

## Network diagnostics

Choosing **Run checks** tests the active playlist. The app resolves the server address and can send an account request, retrieve episode details and request short samples of live TV, a movie and an episode. These requests go to the configured provider and its media hosts. They may briefly use a subscription connection. The screen shows status codes, response types and timings. It hides addresses, usernames and passwords. The checks do not save video or send a diagnostic report to the developer.

## Backups and sharing

Treat exported backups as private. They can include playlist addresses, account details and preferences. If you turn on sync, your setup can be shared with another device or saved to the folder, Google Drive account or WebDAV server you configure. A network recording folder receives recordings over SMB. Use a trusted destination.

The shared Tiviate sync-code server and developer report relay are disabled. **Send logs** opens Android's share menu. Check the text for private information before sending it to anyone.

## Streaming (formerly Online Sources)

Your source addresses, bookmarks and Jellyfin session tokens are stored locally with an Android Keystore key. The player sends login details directly to the Jellyfin address you enter and stores the resulting session token without retaining your password. Use HTTPS. HTTP exposes credentials and streams to people who can observe your network. Remove the source to forget the connection on this device. You can revoke the session separately on your Jellyfin server.

Inspecting, browsing and playing from sources contacts those servers and their linked artwork and video hosts. They can see your IP address and requests. Only add sources you trust. The Streaming library is local to the installation and shared between adult profiles.

Streaming loads listings and public artwork as enabled provider rows come into view. Highlighting a poster may request more details from that provider. Turn off **Show poster rows for other providers** in **Viewing options** to stop automatic previews of the seven original providers. Turn off **Gotaku and Re:ANIME web players** to remove those two services from browsing and search. The directory also supports disabling individual providers.

Choosing a Gotaku or Re:ANIME episode opens the provider’s HTTPS watch page inside Android System WebView. The provider and its embedded services can receive the episode address and playback requests. The site can store first-party cookies and website data on this device. The player blocks pop-ups, third-party cookies, downloads and navigation to other top-level hosts. Colossus does not submit that episode title to other services when you play it.

**Search all** sends your submitted query to enabled online services that support remote search. Sources with local filtering receive catalogue requests. Opening Home or Streaming can request recent titles from connected Jellyfin servers. Browsing can cache public artwork on disk and keeps authenticated Jellyfin artwork in memory. The optional fallback setting can contact another listed video server for the same episode.

Playback history and the download index use device-key encryption. They are separate by profile. The app saves video and subtitle files in its private storage without additional media encryption. Downloads may continue in the background. Removing a source deletes its downloads and history across profiles. If enabled, Jellyfin progress sync sends item identifiers, position and playback state during online playback. It uses the same connected account for every profile. Offline progress stays local.

Choosing a built-in provider sends the requests you make, including searches, to that provider and its associated hosts. Embedded playback can load third-party JavaScript and web content, which can use WebView cookies and storage. Colossus TV does not import another app’s sessions or extensions.

Proxying is off by default. The proxy address and optional credentials are encrypted with the local source settings. Automatic mode contacts the destination directly before trying your proxy on supported errors. Manual mode starts with the proxy. Jellyfin is excluded unless you enable **Include Jellyfin**. A proxy operator can see your network address, destinations and unencrypted traffic. HTTP proxy credentials can be exposed on the connection to the proxy even when the destination uses HTTPS. Use only a trusted proxy and network. Choose **Clear proxy** and then **Save settings** to forget the proxy.

## Updates

A manual update check contacts the public GitHub API for jtreal/Colossus-TV. If enabled, automatic checks happen when the app opens, at most once a day. Separately enabled background notifications schedule a daily check and can show public release notes on the lock screen. GitHub can see network details such as the IP address and app user agent. Selecting Install downloads a release from GitHub and its asset servers. The app passes the verified APK to Android for confirmation. The app sends no playlist or viewing details to check for updates.

## Optional services

- Film information, artwork, subtitles, IntroDB skip times and sports scores can send search terms, titles, episode identifiers or selected teams to their respective services.
- Connecting Trakt or Simkl lets that service receive watch history and playback progress and lets the app retrieve account lists. Disconnect from settings to stop syncing.
- If enabled, the AI assistant can send your questions and relevant viewing, device or catalogue details to the AI service you choose. Translation can send subtitle text. Live transcription can send audio segments. Review the service's privacy terms before use.
- The optional local control interfaces let other devices with the configured access code interact with your library and settings on your network. Enable these only on trusted networks and disable them when finished.

Remove individual playlists or disconnect optional services in Settings. Clearing app storage erases the local configuration. Separately exported files, recordings, remote backups and third-party records require separate deletion.
