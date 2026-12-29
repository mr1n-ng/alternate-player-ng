package io.github.mr1nng.alternateplayer;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.BitmapDrawable;
import android.text.*;
import android.text.style.*;
import android.widget.TextView;
import org.json.*;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;

/** Optional static third-party emotes. Public metadata only; no Twitch credentials. */
final class ChatEmotes implements AutoCloseable {
    private final Context context;
    private final RemoteImages images;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private volatile Map<String,String> external=Collections.emptyMap();
    private String room="";
    private volatile int generation;
    ChatEmotes(Context c,RemoteImages i){context=c;images=i;}
    void reset(){generation++;room="";external=Collections.emptyMap();}
    void prepare(String id,boolean enabled){
        if(!enabled||!id.matches("[0-9]{1,25}")||id.equals(room))return;room=id;
        int gen=++generation;worker.execute(()->{
            Map<String,String> map=new HashMap<>();
            try{bttv(new JSONArray(fetch("https://api.betterttv.net/3/cached/emotes/global")),map);}catch(Exception ignored){}
            try{JSONObject j=new JSONObject(fetch("https://api.betterttv.net/3/cached/users/twitch/"+id));bttv(j.optJSONArray("channelEmotes"),map);bttv(j.optJSONArray("sharedEmotes"),map);}catch(Exception ignored){}
            try{ffz(new JSONObject(fetch("https://api.frankerfacez.com/v1/set/global")),map);}catch(Exception ignored){}
            try{ffz(new JSONObject(fetch("https://api.frankerfacez.com/v1/room/id/"+id)),map);}catch(Exception ignored){}
            try{seven(new JSONObject(fetch("https://api.7tv.app/v3/emote-sets/global")),map);}catch(Exception ignored){}
            try{JSONObject j=new JSONObject(fetch("https://api.7tv.app/v3/users/twitch/"+id));seven(j.optJSONObject("emote_set"),map);}catch(Exception ignored){}
            if(gen==generation)external=Collections.unmodifiableMap(map);
        });
    }
    private static String fetch(String address)throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL(address).openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(5000);c.setReadTimeout(5000);
        try{if(c.getResponseCode()!=200)throw new IOException();ByteArrayOutputStream out=new ByteArrayOutputStream();
            try(InputStream in=c.getInputStream()){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(out.size()+n>3_000_000)throw new IOException();out.write(b,0,n);}}return new String(out.toByteArray(),StandardCharsets.UTF_8);
        }finally{c.disconnect();}
    }
    private static void bttv(JSONArray list,Map<String,String> out){if(list==null)return;for(int i=0;i<list.length()&&out.size()<5000;i++){JSONObject e=list.optJSONObject(i);if(e==null)continue;String id=e.optString("id"),code=e.optString("code");if(id.matches("[a-fA-F0-9]{24}")&&!code.isEmpty())out.put(code,"https://cdn.betterttv.net/emote/"+id+"/2x");}}
    private static void ffz(JSONObject j,Map<String,String> out){JSONObject sets=j.optJSONObject("sets");if(sets==null)return;Iterator<String> keys=sets.keys();while(keys.hasNext()&&out.size()<5000){JSONObject set=sets.optJSONObject(keys.next());JSONArray list=set==null?null:set.optJSONArray("emoticons");if(list==null)continue;for(int i=0;i<list.length()&&out.size()<5000;i++){JSONObject e=list.optJSONObject(i);if(e==null)continue;String id=e.optString("id"),name=e.optString("name");if(id.matches("[0-9]{1,15}")&&!name.isEmpty())out.put(name,"https://cdn.frankerfacez.com/emote/"+id+"/2");}}}
    private static void seven(JSONObject j,Map<String,String> out){JSONArray list=j==null?null:j.optJSONArray("emotes");if(list==null)return;for(int i=0;i<list.length()&&out.size()<5000;i++){JSONObject e=list.optJSONObject(i);if(e==null)continue;String id=e.optString("id"),name=e.optString("name");if(id.matches("[A-Za-z0-9]{20,35}")&&!name.isEmpty())out.put(name,"https://cdn.7tv.app/emote/"+id+"/2x.webp");}}
    void render(TextView line,ChatMessage message,boolean thirdParty){
        String roles=message.roles();String prefix=(roles.isEmpty()?"":roles+"  ")+message.name+"  ";
        SpannableStringBuilder builder=new SpannableStringBuilder(prefix+message.text);
        int color=Ui.ACCENT;if(message.color.matches("#[A-Fa-f0-9]{6}")){try{int value=Color.parseColor(message.color);if(Color.luminance(value)>.16)color=value;}catch(Exception ignored){}}
        builder.setSpan(new ForegroundColorSpan(color),0,prefix.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        builder.setSpan(new StyleSpan(Typeface.BOLD),0,prefix.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        line.setText(builder);
        List<ChatMessage.Emote> ranges=message.ranges();
        if(thirdParty){
            prepare(message.room,true);Matcher words=Pattern.compile("\\S+").matcher(message.text);
            Map<String,String> map=external;
            while(words.find()&&ranges.size()<30){String url=map.get(words.group());if(url==null)continue;boolean overlap=false;for(ChatMessage.Emote e:ranges)if(words.start()<e.end&&words.end()>e.start){overlap=true;break;}if(!overlap)ranges.add(new ChatMessage.Emote(words.start(),words.end(),url));}
        }
        for(ChatMessage.Emote e:ranges)images.get(e.url,bitmap->{
            if(line.getParent()==null)return;
            int height=Ui.dp(context,23),width=Math.min(Ui.dp(context,76),Math.max(1,Math.round((float)bitmap.getWidth()*height/bitmap.getHeight())));
            BitmapDrawable drawable=new BitmapDrawable(context.getResources(),bitmap);drawable.setBounds(0,0,width,height);
            builder.setSpan(new ImageSpan(drawable,ImageSpan.ALIGN_BOTTOM),prefix.length()+e.start,prefix.length()+e.end,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            line.setText(builder);
        });
    }
    @Override public void close(){reset();worker.shutdownNow();}
}
