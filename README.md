# Alternate Player for Twitch.tv NG

Alternate Player for Twitch.tv NG is a community continuation of Alexander Choporov’s (CoolCmd) Firefox add-on. The original appears unmaintained. Its latest listed release is 2026.6.21, published June 21, 2026. [Original add-on and release history](https://addons.mozilla.org/en-US/firefox/addon/twitch_5/versions/)

## What NG fixes

- Plays unencrypted fMP4 streams that the original could mislabel as encrypted. HEVC is available when supported by Firefox and the device. H.264 remains available when Twitch offers it, and protected streams can open in Twitch.
- Docks Twitch’s own chat beside the video in Firefox. Use the chat button or press **C** to toggle it. Firefox container tabs open chat in the same container to preserve the Twitch login.
- Removes legacy crash-report uploads and keeps basic diagnostics local. The player also narrows host permissions and copies ordinary Twitch channel links.

## Credit and support

CoolCmd created the original player. The existing donation link still goes to his donation page. [Donate to CoolCmd](https://coolcmd.github.io/tw5/donate.html) · [CoolCmd’s website](https://coolcmd.github.io/) · [Original privacy policy](https://coolcmd.github.io/privacy.html)

The original BSD 3-Clause license and asset attributions are included in [extension/LICENSE](extension/LICENSE). The fMP4 and HEVC demuxing code is based on the playback patch by Alagesia. [ATP-Twitch playback commit](https://github.com/Alagesia/ATP-Twitch/commit/5a0410ab20ec5edba226eafcbce0d5039ccaa1a8)

## Try the build

Use Firefox 140 or newer. In `about:debugging#/runtime/this-firefox`, select **Load Temporary Add-on** and open `extension/manifest.json` or the XPI under `dist/`. The extension uses its own ID and a separate settings store. You can import the original player’s settings from a JSON export. For testing, disable the old add-on in the test profile so only one extension handles Twitch navigation. Permanent installation in standard Firefox requires Mozilla signing. [Firefox temporary installation](https://extensionworkshop.com/documentation/develop/temporary-installation-in-firefox/)

## Playback and privacy

Channel follow and notification changes are available on Twitch. The extension reads named Twitch cookies from the player tab’s cookie store for signed-in playback. Twitch receives playback requests and viewing or ad events. Cookie values, playlists, signed URLs, and video data are excluded from the local diagnostics export. The export contains the build version, a failure code, and media state.

## Build and test

```sh
python3 tools/build.py
node --test test/playback.test.mjs
```

The regression test uses an FFmpeg build with libx264, libx265, and AAC encoding. It generates short synthetic fixtures in a temporary directory.
