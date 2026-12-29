package io.github.mr1nng.alternateplayer;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/** Device-local bookmarks, distinct from Twitch follows. */
final class ChannelLibrary {
    private final SharedPreferences preferences;
    private final LinkedHashSet<String> saved = new LinkedHashSet<>();
    ChannelLibrary(Context context) {
        preferences=context.getSharedPreferences("settings",Context.MODE_PRIVATE);
        for(String s:preferences.getString("saved_channels","").split(",")) {
            try {saved.add(ChannelInput.parse(s));}catch(IllegalArgumentException ignored){}
        }
    }
    boolean contains(String login){return saved.contains(login);}
    List<String> saved(){return new ArrayList<>(saved);}
    boolean toggle(String raw) {
        String login=ChannelInput.parse(raw);
        if(!saved.remove(login)) {if(saved.size()>=300)return false;saved.add(login);}
        preferences.edit().putString("saved_channels",String.join(",",saved)).apply();
        return saved.contains(login);
    }
    List<String> recent(){
        List<String> out=new ArrayList<>();
        for(String s:preferences.getString("recent","").split(",")) {
            try {out.add(ChannelInput.parse(s));}catch(IllegalArgumentException ignored){}
        }
        return out;
    }
}
