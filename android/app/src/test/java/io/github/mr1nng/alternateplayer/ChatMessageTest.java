package io.github.mr1nng.alternateplayer;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.List;

public class ChatMessageTest {
    @Test public void parseExactIrcCommand(){
        IrcLine frame=IrcLine.parse("@display-name=Test :test!test@host PRIVMSG #channel :I said RECONNECT and 001");
        assertEquals("PRIVMSG",frame.command);assertEquals("#channel",frame.target);assertEquals("I said RECONNECT and 001",frame.message);
        assertEquals("Test",ChatMessage.parse(frame.prefix,frame.message).name);
        assertEquals("PING",IrcLine.parse("PING :tmi.twitch.tv").command);
        assertEquals("RECONNECT",IrcLine.parse(":tmi.twitch.tv RECONNECT").command);
    }
    @Test public void unicodeRangesAndBadges(){
        ChatMessage m=ChatMessage.parse("@display-name=Example;badges=moderator/1,subscriber/3;emotes=25:2-6;room-id=1 :example!example@host","😀 Kappa");
        assertEquals("MOD · SUB",m.roles());
        List<ChatMessage.Emote> ranges=m.ranges();assertEquals(1,ranges.size());
        assertEquals("Kappa",m.text.substring(ranges.get(0).start,ranges.get(0).end));
    }
    @Test public void invalidEmotesIgnored(){
        ChatMessage m=ChatMessage.parse("@emotes=25:3-999,0-0/../x:0-1;display-name=A :a!a@host","hi");
        assertEquals(1,m.ranges().size());
    }
}
