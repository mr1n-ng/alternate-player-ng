# Alternate Player for Twitch.tv NG

Alternate Player for Twitch.tv NG is an independently maintained open-source Twitch live player by mr1n-ng, available as a browser extension and experimental standalone Android app.

It replaces Twitch’s desktop live player with an alternate player that supports quality selection, buffering controls, instant replay, and a docked chat. [Download the latest XPI](https://github.com/mr1n-ng/alternate-player-ng/releases/latest)

## What NG fixes

- Plays unencrypted fMP4 streams that the original could mislabel as encrypted. HEVC is available when supported by Firefox and the device. H.264 remains available when Twitch offers it, and protected streams can open in Twitch.
- Docks Twitch’s own chat beside the video in Firefox. Use the chat button or press **C** to toggle it. Firefox container tabs open chat in the same container to preserve the Twitch login.
- Removes legacy crash-report uploads and keeps basic diagnostics local. The player also narrows host permissions and copies ordinary Twitch channel links.

## Licensing and support

Report issues or contribute through [GitHub](https://github.com/mr1n-ng/alternate-player-ng/issues). The original BSD 3-Clause license and asset attributions are included in [LICENSE](LICENSE). The fMP4 and HEVC demuxing code is based on the playback patch by Alagesia. [ATP-Twitch playback commit](https://github.com/Alagesia/ATP-Twitch/commit/5a0410ab20ec5edba226eafcbce0d5039ccaa1a8)

## Standalone Android app (alpha)

The native Android app runs independently of the browser extension on Android 8.0 and newer. Version 0.3 alpha includes anonymous live playback using Media3, local saved/recent channels, adaptive and manual quality, buffer profiles, live-window replay, fullscreen, picture-in-picture, optional background audio, Twitch account authorization, channel discovery, followed channels, profile and archive browsing, and native chat with optional third-party emotes. Account features require a project-owned public Twitch Client ID; archive items open in Twitch. Build instructions, limitations and the privacy statement are in [android/README.md](android/README.md). Download the test APK artifact from [Android CI](https://github.com/mr1n-ng/alternate-player-ng/actions/workflows/android.yml) after a successful build.

## Install temporarily

The XPI on [GitHub Releases](https://github.com/mr1n-ng/alternate-player-ng/releases/latest) works as a temporary add-on in Firefox 140 or newer. It was checked in Firefox 160 and Firefox ESR 153.8. The project maintainer also tested the original NG Firefox build in Zen Browser.

1. Download the `.xpi` from the release assets.
2. Open `about:debugging#/runtime/this-firefox`, choose **Load Temporary Add-on**, and select the downloaded XPI.
3. Go to a Twitch live channel and click the **5** icon. Click the chat icon or press **C** to toggle chat.

The temporary install lasts until Firefox restarts. Standard Firefox requires Mozilla signing for permanent installation. If the original add-on is also enabled, disable it while trying NG so both players do not handle the same Twitch pages. You can import the original player’s settings from a JSON export. [Firefox temporary installation](https://extensionworkshop.com/documentation/develop/temporary-installation-in-firefox/)

## Chromium test build

1. Download the `alternate-player-ng-chromium-*.zip` asset from the Chromium prerelease on [GitHub Releases](https://github.com/mr1n-ng/alternate-player-ng/releases) and extract it.
2. Open `chrome://extensions` in Chrome or `edge://extensions` in Edge, enable **Developer mode**, and choose **Load unpacked**. Select the folder containing `manifest.json`.
3. Open a Twitch live channel. Click the **5** icon to open NG if it does not start automatically.

NG docks Twitch’s own chat using Chromium Split View. In the player settings, use **Interface → Chat position** to select **Left** or **Right**, then press **C** or click the chat button. The position applies when opening chat. Chrome 155 or newer supports this integration. On browsers without the Split View API, the chat button opens Twitch chat in a separate tab. [Chrome Split View API](https://developer.chrome.com/blog/split-view-api-extensions)

## Playback flow

```mermaid
flowchart TD
    A["Open a Twitch live channel"] --> B["Twitch page button opens the NG player"]
    B --> C["Load Twitch's playlist and choose a supported quality"]
    C --> D["MPEG-TS or clear fragmented MP4"]
    C --> E["Protected or unsupported stream → Open in Twitch"]
    D --> F["Media worker prepares segments for browser playback"]
    B --> G["Chat button or C opens Firefox Sidebar or Chromium Split View"]
```

The Twitch page integration is in `extension/content.js`. The player handles playlists and browser playback in `extension/player.js`, and `extension/worker.js` prepares video and audio segments.

## Playback and privacy

Channel follow and notification changes are available on Twitch. The extension reads named Twitch cookies from the player tab’s cookie store for signed-in playback. Twitch receives playback requests and viewing or ad events. Cookie values, playlists, signed URLs, and video data are excluded from the local diagnostics export. The export contains the build version, a failure code, and media state.

## Build and test

```sh
python3 tools/build.py --target all
node --test test/playback.test.mjs
```

The regression test uses an FFmpeg build with libx264, libx265, and AAC encoding. It generates short synthetic fixtures in a temporary directory.


## Maintenance plan

1. **Verify playback on more setups.** Check signed-in 1440p HEVC on supported hardware and validate the Chromium build in Edge and other Chromium browsers.
2. **Turn reports into regression tests.** Focus on Twitch playlist changes, reconnects, quality switches, and the chat sidebar. Use synthetic media or local diagnostics that exclude credentials.
3. **Prepare store releases.** Complete Mozilla signing for Firefox and check the Chromium package and its privacy disclosures against Chrome Web Store requirements.

For each release, update the version in `extension/manifest.json`, run the regression tests, verify installation in a fresh browser profile, build the relevant package, then tag the tested commit and attach the package and its SHA-256 checksum to the GitHub release.
