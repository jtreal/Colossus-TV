# Colossus TV privacy

Updated 26 December 2026 for Colossus TV 1.1.0.

## Playlists and viewing

The app stores your playlists, provider settings, preferences, favourites, viewing history and guide data on the device. Your provider receives requests for listings, artwork, streams and authentication. It can see your IP address and which items you request. A playlist can point to other hosts. Background refresh and scheduled recordings can contact those hosts when the app is closed. Some providers use unencrypted HTTP. Prefer HTTPS where available.

Choosing **Watch demo** adds Blender Foundation film links and artwork served by Mux, Blender and the Internet Archive. Those services receive requests directly from the device. Remove the demo playlist to stop its updates.

## Backups and sharing

Treat exported backups as private. They can include playlist addresses, account details and preferences. If you turn on sync, your setup can be shared with another device or saved to the folder, Google Drive account or WebDAV server you configure. A network recording folder receives recordings over SMB. Use a trusted destination.

The shared Tiviate sync-code server and developer report relay are disabled. **Send logs** opens Android's share menu. Check the text for private information before sending it to anyone.

## On-demand sources

Your source addresses, bookmarks and Jellyfin session tokens are stored locally with an Android Keystore key. The player sends login details directly to the Jellyfin address you enter and stores the resulting session token without retaining your password. Use HTTPS. HTTP exposes credentials and streams to people who can observe your network. Remove the source to forget the connection on this device. You can revoke the session separately on your Jellyfin server.

Inspecting, browsing and playing from sources contacts those servers and their linked artwork and video hosts. They can see your IP address and requests. Only add sources you trust. The on-demand library is local to the installation and shared between adult profiles.

## Updates

A manual update check contacts the public GitHub API for jtreal/Colossus-TV. If enabled, automatic checks happen when the app opens, at most once a day. GitHub can see network details such as the IP address and app user agent. Selecting Install downloads a release from GitHub and its asset servers. The app passes the verified APK to Android for confirmation. The app sends no playlist or viewing details to check for updates.

## Optional services

- Film information, artwork, subtitles, IntroDB skip times and sports scores can send search terms, titles, episode identifiers or selected teams to their respective services.
- Connecting Trakt or Simkl lets that service receive watch history and playback progress and lets the app retrieve account lists. Disconnect from settings to stop syncing.
- If enabled, the AI assistant can send your questions and relevant viewing, device or catalogue details to the AI service you choose. Translation can send subtitle text. Live transcription can send audio segments. Review the service's privacy terms before use.
- The optional local control interfaces let other devices with the configured access code interact with your library and settings on your network. Enable these only on trusted networks and disable them when finished.

Remove individual playlists or disconnect optional services in Settings. Clearing app storage erases the local configuration. Separately exported files, recordings, remote backups and third-party records require separate deletion.
