# Display and navigation checks for 1.2.1

The Android QA build ran on private virtual displays on an ARM64 Android 16 tablet. The TV host used the same app screens with TV mode selected, a separate test library and the sample feed in place of the demo playlist. The player received a silent 720p HLS test pattern and the guide received local XMLTV listings. The displays varied resolution and Android density independently. Physical screen diagonal and viewing distance affect readability.

| Display | Pixels | Density | Logical width and height |
| --- | --- | --- | --- |
| HD | 1280 × 720 | 213 dpi | 962 × 541 dp |
| Full HD | 1920 × 1080 | 320 dpi | 960 × 540 dp |
| UHD | 3840 × 2160 | 640 dpi | 960 × 540 dp |
| Full HD with more content visible | 1920 × 1080 | 240 dpi | 1280 × 720 dp |
| HD with larger controls | 1280 × 720 | 240 dpi | 853 × 480 dp |
| Portrait phone | 1080 × 2400 | 480 dpi | 360 × 800 dp |
| Portrait tablet | 1840 × 2800 | 320 dpi | 920 × 1400 dp |

## Repeat on a TV

Build the isolated app with the testbed flag described in the [build guide](../README.md#build-from-source). Use the same display size and density in an Android virtual device, or check on real hardware. A physical TV detects its layout automatically. On a tablet add the tvTest flag for remote checks.

1. Start with an empty test library. Use Left and Right to focus all four provider tiles. The logo and controls should stay visible in the same view.
2. From the first tile, use Up twice to reach On demand. Open it with OK. Move through Jellyfin, repository and add-on controls, then open Browse. Use Back twice to return to setup.
3. Load the [sample feed](../README.md#reproduce-the-guide-test) and relaunch. Watch now should take initial focus. Up reaches the menu and Down returns to Watch now.
4. Open TV guide. Press Down and Right to move to a different channel and a later listing. Back returns to now, then Back returns Home.
5. Press OK on Watch now. Check the video and the pause badge, then resume and return with Back. Move through On now, Browse channels and Up next with the arrows.
6. In portrait, open On demand by touch. Check Browse, My library and Back. With a playlist loaded, select a channel, switch to TV guide and Live, reopen On demand, scroll the channel list and rotate to landscape and back.

Virtual displays can check layout, focus, key handling and app rendering. Physical Fire TV and MECOOL KD3 devices, TV overscan, streaming-provider compatibility, 4K video decoding and Bluetooth or infrared remote hardware need separate checks.
