package io.github.mr1nng.alternateplayer;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.*;

/** Minimal authenticated Twitch IRC client. Each channel has an isolated TLS connection. */
final class TwitchChat implements AutoCloseable {
    interface Listener {void status(String s,boolean ready);void message(ChatMessage message);}
    private final TwitchAccount.Session session;
    private final String channel;
    private final Listener listener;
    private volatile boolean closed,ready;
    private volatile Socket socket;
    private BufferedWriter writer;
    private long lastSend;
    boolean ready(){return ready&&!closed;}
    TwitchChat(TwitchAccount.Session s,String c,Listener l){session=s;channel=c;listener=l;}
    void start(){new Thread(this::run,"twitch-chat").start();}
    private void run(){
        try {
            if(closed)return;Socket raw=new Socket();socket=raw;if(closed){raw.close();return;}raw.connect(new InetSocketAddress("irc.chat.twitch.tv",6697),12000);
            SSLSocket tls=(SSLSocket)((SSLSocketFactory)SSLSocketFactory.getDefault()).createSocket(raw,"irc.chat.twitch.tv",6697,true);
            socket=tls;if(closed){tls.close();return;}
            SSLParameters p=tls.getSSLParameters();p.setEndpointIdentificationAlgorithm("HTTPS");tls.setSSLParameters(p);
            tls.setSoTimeout(360000);tls.startHandshake();
            synchronized(this){writer=new BufferedWriter(new OutputStreamWriter(tls.getOutputStream(),StandardCharsets.UTF_8));}
            line("CAP REQ :twitch.tv/tags twitch.tv/commands");line("PASS oauth:"+session.access);line("NICK "+session.login);
            try(BufferedReader reader=new BufferedReader(new InputStreamReader(tls.getInputStream(),StandardCharsets.UTF_8))){
                String s;while(!closed&&(s=boundedLine(reader))!=null){
                    IrcLine frame=IrcLine.parse(s);
                    if(frame.command.equals("PING")){line("PONG "+frame.parameters);continue;}
                    if(frame.command.equals("001")){line("JOIN #"+channel);ready=true;listener.status("Connected as "+session.login,true);continue;}
                    if(frame.command.equals("RECONNECT"))break;
                    if(frame.command.equals("PRIVMSG")&&frame.target.equals("#"+channel))listener.message(ChatMessage.parse(frame.prefix,frame.message));
                    else if(frame.command.equals("NOTICE"))listener.message(ChatMessage.plain("Twitch",frame.message));

                }
            }
        }catch(Exception ignored){}finally{ready=false;close();listener.status("Chat disconnected · tap Reconnect",false);}
    }
    private static String boundedLine(Reader r) throws IOException {
        StringBuilder b=new StringBuilder();int ch;
        while((ch=r.read())!=-1){if(ch=='\n')return b.toString();if(ch!='\r'){if(b.length()>=16384)throw new IOException("Oversized chat message");b.append((char)ch);}}
        return null;
    }
    static String displayName(String prefix){
        if(prefix.startsWith("@")){int end=prefix.indexOf(' ');if(end>0)for(String tag:prefix.substring(1,end).split(";"))if(tag.startsWith("display-name=")&&tag.length()>13)return tag.substring(13);}
        int start=prefix.lastIndexOf(" :");if(start<0)start=prefix.startsWith(":")?0:-1;else start++;
        int end=prefix.indexOf('!',start+1);return end>start+1?prefix.substring(start+1,end):"Chat";
    }
    private synchronized void line(String s)throws IOException{if(closed||writer==null)throw new IOException("Not connected");writer.write(s);writer.write("\r\n");writer.flush();}
    synchronized boolean send(String value){
        String msg=value.replace('\r',' ').replace('\n',' ').trim();
        if(!ready||msg.isEmpty()||msg.length()>450||(lastSend!=0&&android.os.SystemClock.elapsedRealtime()-lastSend<1800))return false;
        try{line("PRIVMSG #"+channel+" :"+msg);lastSend=android.os.SystemClock.elapsedRealtime();listener.message(ChatMessage.plain(session.login,msg));return true;}catch(IOException e){close();return false;}
    }
    @Override public void close(){closed=true;ready=false;try{Socket s=socket;if(s!=null)s.close();}catch(IOException ignored){}}
}
