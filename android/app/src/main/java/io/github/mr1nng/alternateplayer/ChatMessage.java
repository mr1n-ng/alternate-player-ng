package io.github.mr1nng.alternateplayer;

import java.util.*;

/** Parse only server-supplied IRC metadata, with bounded ranges and Unicode-aware indices. */
final class ChatMessage {
    final String name,text,color,badges,emotes,room,id;
    ChatMessage(String n,String t,String c,String b,String e,String r,String i){name=n;text=t;color=c;badges=b;emotes=e;room=r;id=i;}
    static ChatMessage plain(String name,String text){return new ChatMessage(name,text,"","","","","");}
    static ChatMessage parse(String prefix,String text){
        Map<String,String> tags=new HashMap<>();
        if(prefix.startsWith("@")){int end=prefix.indexOf(' ');if(end>0)for(String tag:prefix.substring(1,end).split(";")){int ix=tag.indexOf('=');if(ix>0)tags.put(tag.substring(0,ix),tag.substring(ix+1));}}
        return new ChatMessage(TwitchChat.displayName(prefix),text,tags.getOrDefault("color",""),tags.getOrDefault("badges",""),tags.getOrDefault("emotes",""),tags.getOrDefault("room-id",""),tags.getOrDefault("id",""));
    }
    static final class Emote {
        final int start,end; final String url;
        Emote(int a,int b,String u){start=a;end=b;url=u;}
    }
    List<Emote> ranges(){
        ArrayList<Emote> result=new ArrayList<>();
        if(emotes.isEmpty()||text.startsWith("\u0001ACTION"))return result;
        int points=text.codePointCount(0,text.length());
        for(String group:emotes.split("/")){
            int colon=group.indexOf(':');if(colon<1)continue;String emote=group.substring(0,colon);
            if(!emote.matches("(?:[0-9]{1,20}|emotesv2_[A-Za-z0-9]{1,80})"))continue;
            for(String range:group.substring(colon+1).split(",")){
                String[] pair=range.split("-");if(pair.length!=2)continue;
                try{int a=Integer.parseInt(pair[0]),b=Integer.parseInt(pair[1]);if(a<0||b<a||b>=points||result.size()>=30)continue;
                    result.add(new Emote(text.offsetByCodePoints(0,a),text.offsetByCodePoints(0,b+1),"https://static-cdn.jtvnw.net/emoticons/v2/"+emote+"/static/dark/2.0"));
                }catch(RuntimeException ignored){}
            }
        }
        result.sort(Comparator.comparingInt(e->e.start));return result;
    }
    String roles(){
        ArrayList<String> roles=new ArrayList<>();
        for(String b:badges.split(",")){
            if(b.startsWith("broadcaster/"))roles.add("HOST");
            else if(b.startsWith("moderator/"))roles.add("MOD");
            else if(b.startsWith("vip/"))roles.add("VIP");
            else if(b.startsWith("subscriber/")||b.startsWith("founder/"))roles.add("SUB");
        }
        return String.join(" · ",roles);
    }
}
