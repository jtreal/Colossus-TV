# Colossus TV privacy

Updated 26 December 2026 for Colossus TV 1.0.0.

## Playlists and viewing

The app stores your playlists, provider settings, preferences, favourites, viewing history and guide data on the device. Your provider receives requests for listings, artwork, streams and authentication. It can see your IP address and which items you request. A playlist can point to other hosts. Background refresh and scheduled recordings can contact those hosts when the app is closed. Some providers use unencrypted HTTP. Prefer HTTPS where available.

Choosing **Watch demo** adds Blender Foundation film links and artwork served by Mux, Blender and the Internet Archive. Those services receive requests directly from the device. Remove the demo playlist to stop its updates.

## Backups and sharing

Treat exported backups as private. They can include playlist addresses, account details and preferences. If you turn on sync, your setup can be shared with another device or saved to the folder, Google Drive account or WebDAV server you configure. A network recording folder receives recordings over SMB. Use a trusted destination.

The shared Tiviate sync-code server, GitHub self-updates and the developer report relay are disabled in this build. **Send logs** opens Android's share menu. Check the text for private information before sending it to anyone.

## Optional services

- Film information, artwork, subtitles, IntroDB skip times and sports scores can send search terms, titles, episode identifiers or selected teams to their respective services.
- Connecting Trakt or Simkl lets that service receive watch history and playback progress and lets the app retrieve account lists. Disconnect from settings to stop syncing.
- If enabled, the AI assistant can send your questions and relevant viewing, device or catalogue details to the AI service you choose. Translation can send subtitle text. Live transcription can send audio segments. Review the service's privacy terms before use.
- The optional local control interfaces let other devices with the configured access code interact with your library and settings on your network. Enable these only on trusted networks and disable them when finished.

Remove individual playlists or disconnect optional services in Settings. Clearing app storage erases the local configuration. Separately exported files, recordings, remote backups and third-party records require separate deletion.
