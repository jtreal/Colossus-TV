# Online Sources playback on Android

On 26 December 2026, an isolated Colossus TV 1.3.0 build on a physical Android tablet tested the eight built-in providers over a direct connection. The checks used the app’s own provider calls, headers, Media3 data sources and foreground WebView. Native playback used a muted video surface with a frame counter. The FboxTV WebView initially reported advancing video while its height was zero. The 1.3.1 retest required a visible video area, playback progress and newly presented frames.

A pass required at least five seconds of advancing video and more than 20 frames. A returned link, loaded poster, paused video or isolated frame was insufficient. Resolution is the one observed during the sample. Other qualities may be available.

| Source | Sample | Result |
| --- | --- | --- |
| KickAssAnime | Spy × Family, episode 11 | 640 × 360, automatic quality |
| WcoAnimeSub | Detective Conan, episode 1225 | 852 × 480, English subbed listing |
| WcoAnimeDub | Tokyo Revengers, season 4 episode 13 | 852 × 480, English dubbed listing |
| AnimeHeaven | Spy × Family, episode 11 | 1280 × 720, server 1 |
| WCOStream | SpongeBob SquarePants | 852 × 480 |
| FboxTV | The Office, season 9 episode 22 | 1920 × 1080 via UpCloud in 1.3.1, with a visible 920 × 1328 player area |
| AsiaFlix | Extraordinary Attorney Woo, episode 15 | 1280 × 720, Kissasian 2 |
| AnimeTake | Spy × Family and Haikyu | The server returned HTTP 403 for both episodes before playback. Removed in 1.3.1. |

In WcoAnimeSub and WcoAnimeDub, **Latest** provided playable titles. Text search returned the home page in both integrations, and a separate title required a subscription. In AsiaFlix, the first two server options returned no playable video. In FboxTV, a failed lookup succeeded on retry. If the video is paused, use the Play control above the picture.

These short checks cover video on the tested connection. They do not establish audio or subtitle accuracy, playback through a proxy, full episode reliability or availability in other regions. No media was saved. Only access content you have permission to watch.
