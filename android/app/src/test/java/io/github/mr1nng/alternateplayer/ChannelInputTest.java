package io.github.mr1nng.alternateplayer;
import org.junit.Test;
import static org.junit.Assert.*;

public class ChannelInputTest {
    @Test public void acceptsNamesAndLinks() {
        assertEquals("streamer_1", ChannelInput.parse(" @Streamer_1 "));
        assertEquals("streamer", ChannelInput.parse("https://www.twitch.tv/Streamer/?ref=share"));
        assertEquals("abc", ChannelInput.parse("https://m.twitch.tv/abc"));
    }
    @Test public void rejectsUnsupportedOrSpoofedLinks() {
        String[] cases = {null, "", "https://twitch.tv.evil.test/abc", "https://www.twitch.tv@evil.test/abc",
            "https://www.twitch.tv:443/abc", "http://twitch.tv/abc", "https://twitch.tv/videos/12",
            "https://twitch.tv/abc/clip/xyz", "https://twitch.tv/%61bc", "directory", "name space", "../abc"};
        for (String value : cases) {
            try { ChannelInput.parse(value); fail("Unexpected acceptance: " + value); }
            catch (IllegalArgumentException expected) { }
        }
    }
}
