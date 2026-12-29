package io.github.mr1nng.alternateplayer;

import org.junit.Test;
import static org.junit.Assert.*;

public class TwitchProtocolTest {
    @Test public void formEncoding() {
        assertEquals("query=Just+Chatting&after=a%2Bb%26c", TwitchAccount.form("query","Just Chatting","after","a+b&c"));
    }
    @Test public void clientIdValidation() {
        assertTrue(TwitchAccount.validClient("abcdefghijklmnopqrstuvwxyz1234"));
        assertFalse(TwitchAccount.validClient("client secret"));
        assertFalse(TwitchAccount.validClient("abc\nPASS"));
    }
    @Test public void chatDisplayNames() {
        assertEquals("Example",TwitchChat.displayName("@badge-info=;display-name=Example :example!example@example.tmi.twitch.tv"));
        assertEquals("example",TwitchChat.displayName(":example!example@example.tmi.twitch.tv"));
    }
}
