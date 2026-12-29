# Alternate Player NG for Android

An independent, installable Android app for watching Twitch live channels. This is a native Android port of the repository's playback handshake; it uses AndroidX Media3 for HLS decoding rather than the browser player/worker. No Firefox, Chrome extension or additional server is needed.

## Install / build

**Status: 0.3.0-alpha (experimental).** Android 8.0 (API 26) or later. A supported Android System WebView is needed for the embedded chat.

- Download the `alternate-player-ng-android-debug` artifact from a successful [Android CI run](https://github.com/mr1n-ng/alternate-player-ng/actions/workflows/android.yml), extract it, and install the APK. Android may ask permission to install from the source app. Verify its SHA-256 against the included checksum. Debug builds are for testing, not production distribution.
- Or open the `android/` directory in Android Studio with JDK 17, Android SDK 35, and Build Tools 35.0.0.
- From a terminal (the committed Gradle wrapper downloads the pinned version):

  ```sh
  cd android
  ./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
  adb install -r app/build/outputs/apk/debug/app-debug.apk
  ```

On Windows, use `gradlew.bat`. The versioned CI workflow uses the pinned Gradle wrapper and provides the APK and checksum. Release builds require the maintainer's own signing key; do not commit a keystore.

## Use

1. Enter a Twitch channel name or link in Discover or Watch, or share a Twitch channel URL to Alternate Player NG. Use **Saved** to keep channels locally.
2. Tap the video for standard playback controls. The toolbar provides **−15s**, **Live**, **Quality**, **Chat**, **Audio**, **PiP**, and **More** (including Background listening and Retry). Swipe the toolbar on narrow devices.
3. **Quality** chooses a supported fixed video rendition or adaptive bitrate. **Settings** changes the buffer profile and optionally requests HEVC; switching settings reconnects to the stream. HEVC needs a compatible device and stream.
4. **Chat** opens native signed-in chat or Twitch's guest web chat alongside playback (below the player in portrait, beside it in landscape or on wide tablets).
5. The saved and recent channel lists are stored locally; clear history from Settings.

## Scope and limitations

- Live playback remains anonymous. Account authorization is used for discovery, followed channels, profiles, archive catalogues and chat; native subscription-only or protected playback, clip/VOD playback, changing Twitch follows and moderation tools are not implemented. Archive items open in Twitch. The app does not bypass restrictions.
- Replay uses the seekable HLS live window rather than the browser extension's independent replay buffer. The amount of available history depends on the stream.
- Twitch's web GraphQL playback handshake is an unofficial integration that can change or stop working. Requests use the existing extension's normal site player type. No ad filtering, alternate ad-free player type, ad-event fabrication, or DRM bypass is implemented. Ad delivery and compatibility are not validated.
- Guest chat is a sandboxed WebView without credential access or cookie persistence enabled; Twitch may block embedded chat, require cookies/authentication, or change its UI. Use the external browser in such cases.
- Media3 handles adaptive playback and MPEG-TS/fragmented MP4 with device-supported codecs. HEVC availability and smoothness depend on the Android decoder. The default H.264 request is intended for broad compatibility.
- The native version does not claim complete feature parity with the extension.

## Privacy and security

The app uses internet and network-state permissions; background listening uses foreground media playback service and wake-lock permissions. AndroidX also declares an app-specific signature-protected permission for internal dynamic receiver registration. Playback sends a channel name, randomly generated local device ID and network metadata to Twitch. The playback token and signed manifest URL are used in memory and not saved by app code. Media3 internal logging is disabled. The app stores recent channels, last channel and settings in private preferences. No app analytics, crash-report uploads or third-party account credential collection. Twitch receives requests and may collect information under its own privacy policies. Web chat also loads Twitch's web resources. Android's system/device logging is outside the app's control.

The app rejects non-Twitch URLs, insecure HTTP channel links, multi-segment VOD/clip paths, and lookalike domains. Android cleartext traffic is disabled. Browser links open through a chooser. No WebView native JavaScript bridge or local-file access is enabled. The optional project public Client ID is not a secret. Twitch passwords are entered only in Twitch’s authorization page.

## Test checklist

- Unit tests cover ordinary names, shared links, spoofed domain/credential/port cases and unsupported paths.
- On a physical phone and tablet: watch a public live channel; test pause, auto/manual quality, live seek, replay, landscape, chat, picture-in-picture, channel changes, background/foreground, offline recovery and the official Twitch fallback.
- Test H.264 and HEVC separately on an appropriate device. Test slow connections with all three buffer profiles. Verify that protected/restricted channels fail gracefully and no signed URLs appear in app-generated error messages.
- Confirm app start from a launcher and the Android share sheet, and inspect Android 15/16 system bar and keyboard layout.

## Licensing

BSD 3-Clause; see [the repository license](../LICENSE) for original add-on attribution. The license and third-party notices are packaged inside the app. AndroidX Media3 is Apache-2.0 licensed. Twitch is a third-party service; the app is not affiliated with it.

## 0.2.0-alpha — discovery and accounts

The **Discover / Following / Watch** navigation uses a charcoal and teal Dark Industrial-inspired design, based on the [Interface Design Collection](https://interfaces.apps.jbl2024.com/). Browse top live streams, categories, channel searches, and (after signing in) followed live streams or all followed channels. Tap a channel to open the existing anonymous Media3 player. Guest direct channel playback is unchanged.

### Twitch account setup (development)

1. Register an application at [Twitch Developer Console](https://dev.twitch.tv/console/apps) with client type **Public**. Twitch may require account 2FA and a registration redirect URL; device flow itself does not use a redirect callback.
2. Copy the public Client ID, **not** a client secret. In the app, tap Sign in and enter it.
3. Authorize the displayed device code in Twitch's browser page. Return to the Android app; it polls until authorized, denied, expired or canceled.
4. Open Following or Discover, choose a stream, and tap Chat. Signed-in chat is native and connects directly to Twitch IRC over TLS.

No shared client secret, passwords, or credentials are checked into the app. Access and refresh tokens are encrypted with an Android Keystore AES-GCM key. Account identity and scopes are validated at startup and hourly; Helix refreshes once after HTTP 401. Sign-out clears local tokens and attempts access-token revocation. Guest web chat is retained. The official Twitch API requires authorization for the directory; guests can still use direct playback. At version 0.2, follow/unfollow mutation, VODs, clips, third-party emotes, mod tools, background playback and automatic chat reconnect were not yet available; see the 0.3 section for updates. IRC sends are best-effort; Twitch may reject messages due to channel moderation settings. Account authorization and live browse/chat need real-device testing using your own client ID.

References: [OAuth device code flow](https://dev.twitch.tv/docs/authentication/getting-tokens-oauth/#device-code-grant-flow), [Helix API](https://dev.twitch.tv/docs/api/reference/), [Twitch IRC](https://dev.twitch.tv/docs/chat/irc/). PipePipe was reviewed as a reference for modular service browsing; its GPL code is not incorporated.

## 0.3.0-alpha — everyday usability

- Guest-friendly Discover, local Saved and recent channels, direct playback.
- Adaptive multi-column directory, preview thumbnails, profile and archive catalogues.
- Channel profiles, public videos and clips use Helix; archive items deliberately open Twitch rather than claiming native VOD support.
- Live stream remains available while browsing in an in-app mini control strip.
- Foreground audio mode disables video selection. Explicit **More → Background listening** hands playback to a private Android media foreground service with an Android media notification (play, pause, stop, return to video). A stream may still use muxed audio/video where Twitch does not offer a separate rendition. Returning to video resolves the live stream again.
- Native chat displays static official Twitch emotes, user colours and role labels, reconnects with bounded backoff. Optional BTTV, FFZ and 7TV static emote lookups require explicit opt-in in Settings; public channel IDs and requests go to those services, never OAuth credentials. No animated/overlay emote rendering yet.
- Added protocol tests for Unicode emote indices and exact IRC command parsing.
- Register one project-owned Twitch **Public** application, then optionally build with `./gradlew -PTWITCH_CLIENT_ID=YOUR_PUBLIC_CLIENT_ID :app:assembleDebug` to ship it as the default. The unconfigured build allows testers to enter that ID once; never supply a secret. Guest functions do not require OAuth.

Device testing remains necessary for account authorization, live APIs, background service behavior and third-party emotes.
