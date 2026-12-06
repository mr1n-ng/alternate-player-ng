# Alternate Player for Twitch

Firefox community build based on Alternate Player for Twitch.tv 2026.6.21 by Alexander Choporov (CoolCmd). The original BSD 3-Clause license and asset attributions are included in [extension/LICENSE](extension/LICENSE). The fMP4 and HEVC demuxing code is based on the playback patch by Alagesia. [ATP-Twitch playback commit](https://github.com/Alagesia/ATP-Twitch/commit/5a0410ab20ec5edba226eafcbce0d5039ccaa1a8)

## Try the build

Use Firefox 140 or newer. In `about:debugging#/runtime/this-firefox`, select **Load Temporary Add-on** and open `extension/manifest.json` or the XPI under `dist/`. The extension uses its own ID and a separate settings store. You can import the original player’s settings from a JSON export. For testing, disable the old add-on in the test profile so only one extension handles Twitch navigation. Permanent installation in standard Firefox requires Mozilla signing. [Firefox temporary installation](https://extensionworkshop.com/documentation/develop/temporary-installation-in-firefox/)

## Playback and privacy

The player handles H.264/AAC in MPEG-TS and fMP4. It offers HEVC when Firefox reports platform support and can fall back to eligible H.264 variants. The error screen links to Twitch for protected streams and unsupported formats. The chat button opens Twitch’s own popout in a new tab. Channel follow and notification changes are available on Twitch.

The extension reads named Twitch cookies from the player tab’s cookie store for signed-in playback. Twitch receives playback requests and viewing or ad events. Cookie values, playlists, signed URLs, and video data are excluded from the local diagnostics export. The export contains the build version, a failure code, and media state.

## Build and test

```sh
python3 tools/build.py
node --test test/playback.test.mjs
```

The regression test uses an FFmpeg build with libx264, libx265, and AAC encoding. It generates short synthetic fixtures in a temporary directory.
