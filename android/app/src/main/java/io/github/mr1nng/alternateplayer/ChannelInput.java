package io.github.mr1nng.alternateplayer;

import java.net.URI;
import java.util.Locale;
import java.util.Set;
import java.util.HashSet;
import java.util.Arrays;
import java.util.regex.Pattern;

/** Only live channel names or ordinary Twitch channel links are accepted. */
final class ChannelInput {
    private static final Pattern NAME = Pattern.compile("[a-zA-Z0-9_]{1,25}");
    private static final Set<String> HOSTS = new HashSet<>(Arrays.asList("twitch.tv", "www.twitch.tv", "m.twitch.tv"));
    private static final Set<String> RESERVED = new HashSet<>(Arrays.asList("directory", "videos", "clip", "clips", "collections",
            "downloads", "settings", "subscriptions", "wallet", "login", "signup", "search",
            "inventory", "drops", "turbo", "p", "popout", "products", "team", "jobs", "about"));

    private ChannelInput() {}

    static String parse(String raw) {
        if (raw == null) throw invalid();
        String value = raw.trim();
        if (value.startsWith("@")) value = value.substring(1);
        if (!NAME.matcher(value).matches()) {
            try {
                URI uri = URI.create(value);
                if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null ||
                        !HOSTS.contains(uri.getHost().toLowerCase(Locale.ROOT)) ||
                        uri.getUserInfo() != null || uri.getPort() != -1) throw invalid();
                String path = uri.getRawPath();
                if (path == null || !path.matches("/[a-zA-Z0-9_]{1,25}/?")) throw invalid();
                value = path.substring(1).replace("/", "");
            } catch (IllegalArgumentException ex) { throw invalid(); }
        }
        value = value.toLowerCase(Locale.ROOT);
        if (!NAME.matcher(value).matches() || RESERVED.contains(value)) throw invalid();
        return value;
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Enter a Twitch live channel name or https://www.twitch.tv/channel");
    }
}
