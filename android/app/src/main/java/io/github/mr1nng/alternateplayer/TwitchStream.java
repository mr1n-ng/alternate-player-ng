package io.github.mr1nng.alternateplayer;

import android.net.Uri;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URL;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Anonymous playback handshake ported from extension/player.js.
 * BSD-3-Clause; see the bundled LICENSE for original copyright and attribution.
 * No token persistence, cookies, DRM circumvention or advertisement filtering.
 */
final class TwitchStream {
    private static final String CLIENT_ID = "kimne78kx3ncx6brgo4mv6wki5h1ko";
    private static final String QUERY =
        "query($login: String!) { streamPlaybackAccessToken(channelName: $login, params: " +
        "{disableHTTPS: false, playerType: \"site\", platform: \"web\", playerBackend: \"mediaplayer\"}) " +
        "{ value signature } }";

    static Uri resolve(String input, String deviceId, boolean hevc) throws Exception {
        String channel = ChannelInput.parse(input);
        HttpURLConnection conn = (HttpURLConnection) new URL("https://gql.twitch.tv/gql").openConnection();
        JSONObject body = new JSONObject().put("query", QUERY)
                .put("variables", new JSONObject().put("login", channel));
        try {
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(12000);
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setRequestProperty("Client-ID", CLIENT_ID);
            conn.setRequestProperty("X-Device-ID", deviceId);
            conn.setRequestProperty("Content-Type", "text/plain; charset=UTF-8");
            conn.setRequestProperty("Accept-Language", "en-US");
            byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(bytes.length);
            try (java.io.OutputStream out = conn.getOutputStream()) { out.write(bytes); }
            int code = conn.getResponseCode();
            if (code != 200) throw new StreamException("Twitch rejected the playback request (HTTP " + code + ").");
            JSONObject response;
            try (InputStream in = conn.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[4096];
                int n;
                while ((n = in.read(buffer)) != -1) {
                    if (out.size() + n > 1024 * 1024) throw new StreamException("Unexpected Twitch response.");
                    out.write(buffer, 0, n);
                }
                response = new JSONObject(out.toString("UTF-8"));
            }
            JSONObject data = response.optJSONObject("data");
            JSONObject token = data == null ? null : data.optJSONObject("streamPlaybackAccessToken");
            if (token == null) throw new StreamException("No anonymous playback access. The channel may be offline or restricted.");
            String value = token.optString("value");
            String signature = token.optString("signature");
            if (value.isEmpty() || signature.isEmpty()) throw new StreamException("Twitch did not provide playback access.");
            JSONObject claims = new JSONObject(value);
            if (!channel.equalsIgnoreCase(claims.optString("channel"))) throw new StreamException("Unexpected playback token.");
            if (claims.optBoolean("ci_gb", false)) throw new StreamException("This stream requires Twitch's official player.");
            return new Uri.Builder().scheme("https").authority("usher.ttvnw.net")
                    .appendPath("api").appendPath("channel").appendPath("hls").appendPath(channel + ".m3u8")
                    .appendQueryParameter("allow_audio_only", "true")
                    .appendQueryParameter("allow_source", "true")
                    .appendQueryParameter("platform", "web")
                    .appendQueryParameter("player_backend", "mediaplayer")
                    .appendQueryParameter("supported_codecs", hevc ? "h265,h264" : "h264")
                    .appendQueryParameter("transcode_mode", "cbr_v1")
                    .appendQueryParameter("play_session_id", UUID.randomUUID().toString().replace("-", ""))
                    .appendQueryParameter("token", value).appendQueryParameter("sig", signature)
                    .appendQueryParameter("p", Integer.toString(java.util.concurrent.ThreadLocalRandom.current().nextInt(9999999)))
                    .build();
        } finally { conn.disconnect(); }
    }

    static final class StreamException extends Exception {
        StreamException(String message) { super(message); }
    }
}
