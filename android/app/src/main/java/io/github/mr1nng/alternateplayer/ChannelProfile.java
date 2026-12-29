package io.github.mr1nng.alternateplayer;

import android.app.Activity;
import android.app.Dialog;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Profile and public video/clip catalogue. Playback of archives stays in Twitch. */
final class ChannelProfile implements AutoCloseable {
    private final Activity host;
    private final TwitchAccount account;
    private final ChannelLibrary library;
    private final RemoteImages images;
    private final Consumer<String> watch, browser;
    private final Runnable signIn;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private Dialog dialog;
    private int generation;
    private String login="",userId="",kind="videos",cursor="";
    private LinearLayout results;
    private TextView status, description, display;
    private ImageView avatar;
    private Button more;
    ChannelProfile(Activity h,TwitchAccount a,ChannelLibrary lib,RemoteImages i,Consumer<String> open,Consumer<String> external,Runnable sign){
        host=h;account=a;library=lib;images=i;watch=open;browser=external;signIn=sign;
    }
    void show(String raw){
        try{login=ChannelInput.parse(raw);}catch(IllegalArgumentException e){return;}
        if(dialog!=null)dialog.dismiss();generation++;userId="";cursor="";
        String channel=login;Dialog d=new Dialog(host);dialog=d;
        LinearLayout root=Ui.column(host);root.setPadding(Ui.dp(host,16),Ui.dp(host,14),Ui.dp(host,16),Ui.dp(host,12));root.setBackgroundColor(Ui.BG);
        LinearLayout title=Ui.row(host);avatar=new ImageView(host);avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);avatar.setBackground(Ui.bg(host,Ui.RAISED,12));avatar.setClipToOutline(true);
        title.addView(avatar,new LinearLayout.LayoutParams(Ui.dp(host,62),Ui.dp(host,62)));display=Ui.heading(host,channel,23);display.setPadding(Ui.dp(host,12),0,0,0);title.addView(display,new LinearLayout.LayoutParams(0,-2,1));title.addView(Ui.button(host,"Close",d::dismiss));root.addView(title);
        description=Ui.text(host,"Twitch channel",14,Ui.MUTED);description.setMaxLines(5);description.setPadding(0,Ui.dp(host,8),0,Ui.dp(host,8));root.addView(description);
        LinearLayout actions=Ui.row(host);
        Ui.addSpaced(actions,Ui.button(host,"Watch live",()->{d.dismiss();watch.accept(channel);}),0,-2,1,6);
        Button save=Ui.button(host,library.contains(channel)?"Saved ★":"Save ☆",()->{});save.setOnClickListener(v->{library.toggle(channel);save.setText(library.contains(channel)?"Saved ★":"Save ☆");});
        Ui.addSpaced(actions,save,0,-2,1,6);actions.addView(Ui.button(host,"Twitch",()->browser.accept("https://www.twitch.tv/"+channel)));root.addView(actions);
        LinearLayout tabs=Ui.row(host);tabs.setPadding(0,Ui.dp(host,10),0,0);Ui.addSpaced(tabs,Ui.button(host,"Videos",()->switchKind("videos")),0,-2,1,6);Ui.addSpaced(tabs,Ui.button(host,"Clips",()->switchKind("clips")),0,-2,1,0);root.addView(tabs);
        status=Ui.text(host,"",13,Ui.MUTED);status.setPadding(0,Ui.dp(host,8),0,Ui.dp(host,8));root.addView(status);
        ScrollView scroll=new ScrollView(host);results=Ui.column(host);scroll.addView(results);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        more=Ui.button(host,"Load more",()->load(true));more.setVisibility(View.GONE);root.addView(more);
        d.setContentView(root);d.setOnDismissListener(x->{if(dialog==d){generation++;dialog=null;}});d.show();
        Window w=d.getWindow();if(w!=null){w.setLayout(Math.min(host.getResources().getDisplayMetrics().widthPixels,Ui.dp(host,680)),Math.min(host.getResources().getDisplayMetrics().heightPixels-Ui.dp(host,48),Ui.dp(host,800)));w.setBackgroundDrawableResource(android.R.color.transparent);}
        kind="videos";
        if(account.current()==null){status.setText("Sign in to browse videos and clips here.");results.addView(Ui.button(host,"Connect Twitch account",()->{d.dismiss();signIn.run();}));return;}
        loadProfile();
    }
    private void loadProfile(){
        final int request=++generation;final String name=login;status.setText("Loading channel…");
        worker.execute(()->{try{
            JSONObject response=account.helix("users","login",name);JSONArray list=response.optJSONArray("data");JSONObject user=list==null?null:list.optJSONObject(0);
            if(user==null)throw new java.io.IOException();
            host.runOnUiThread(()->{if(!active(request))return;userId=user.optString("id");display.setText(user.optString("display_name",name));description.setText(user.optString("description","Twitch channel"));images.into(avatar,user.optString("profile_image_url"));switchKind(kind);});
        }catch(Exception e){host.runOnUiThread(()->{if(active(request))status.setText("Could not load profile. Open the channel on Twitch.");});}});
    }
    private boolean active(int request){return dialog!=null&&dialog.isShowing()&&!host.isDestroyed()&&request==generation;}
    private void switchKind(String k){kind=k;cursor="";results.removeAllViews();more.setVisibility(View.GONE);if(account.current()==null)return;if(userId.isEmpty())return;load(false);}
    private void load(boolean append){
        if(userId.isEmpty())return;
        int request=++generation;String k=kind,id=userId,cursorAtStart=append?cursor:"";
        status.setText("Loading "+k+"…");more.setEnabled(false);
        worker.execute(()->{try{
            java.util.ArrayList<String> params=new java.util.ArrayList<>();java.util.Collections.addAll(params,k.equals("videos")?"user_id":"broadcaster_id",id,"first","20");
            if(!cursorAtStart.isEmpty())java.util.Collections.addAll(params,"after",cursorAtStart);
            JSONObject response=account.helix(k,params.toArray(new String[0]));JSONArray list=response.optJSONArray("data");
            host.runOnUiThread(()->{if(!active(request))return;int n=list==null?0:list.length();status.setText(n==0&&!append?"No public "+k+" available.":"Choose a "+(k.equals("videos")?"video":"clip")+" to open in Twitch.");
                for(int i=0;i<n;i++){JSONObject item=list.optJSONObject(i);if(item!=null)add(item,k);}
                JSONObject page=response.optJSONObject("pagination");cursor=page==null?"":page.optString("cursor");more.setEnabled(true);more.setVisibility(cursor.isEmpty()?View.GONE:View.VISIBLE);});
        }catch(Exception e){host.runOnUiThread(()->{if(active(request)){status.setText("Could not load "+k+". Switch tabs to retry.");more.setEnabled(true);}});}});
    }
    private void add(JSONObject item,String k){
        String address=item.optString("url");Uri u=Uri.parse(address);
        if(!"https".equals(u.getScheme())||u.getUserInfo()!=null||u.getPort()!=-1||!("www.twitch.tv".equals(u.getHost())||"clips.twitch.tv".equals(u.getHost())))return;
        LinearLayout card=Ui.row(host);card.setPadding(Ui.dp(host,8),Ui.dp(host,8),Ui.dp(host,8),Ui.dp(host,8));card.setBackground(Ui.ripple(host,Ui.PANEL,10));
        ImageView thumb=new ImageView(host);thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);card.addView(thumb,new LinearLayout.LayoutParams(Ui.dp(host,108),Ui.dp(host,64)));
        LinearLayout words=Ui.column(host);words.setPadding(Ui.dp(host,10),0,0,0);card.addView(words,new LinearLayout.LayoutParams(0,-2,1));TextView t=Ui.heading(host,item.optString("title"),15);t.setMaxLines(2);words.addView(t);
        String duration=k.equals("videos")?item.optString("duration"):Math.round(item.optDouble("duration",0))+"s";
        words.addView(Ui.text(host,duration+" · "+item.optInt("view_count")+" views",12,Ui.MUTED));
        card.setOnClickListener(v->browser.accept(address));card.setContentDescription(item.optString("title")+", open on Twitch");
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=Ui.dp(host,8);results.addView(card,p);
        images.into(thumb,item.optString("thumbnail_url").replace("%{width}","320").replace("%{height}","180").replace("{width}","320").replace("{height}","180"));
    }
    @Override public void close(){generation++;if(dialog!=null)dialog.dismiss();worker.shutdownNow();}
}
