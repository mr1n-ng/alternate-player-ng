package io.github.mr1nng.alternateplayer;

import android.app.Activity;
import android.graphics.Color;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Native directory plus offline local bookmarks/history. */
final class BrowsePanel {
    private final Activity host;
    private final TwitchAccount account;
    private final ChannelLibrary library;
    private final Consumer<String> watch, profile;
    private final Runnable signIn;
    private final RemoteImages images;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    final LinearLayout view, results;
    private final TextView title,status;
    private final EditText search;
    private final Button mode,more,refresh;
    private final LinearLayout entry, options;
    private final ScrollView scroll;
    private String tab="Discover",endpoint="streams",query="",game="",cursor="";
    private int generation;
    private boolean loading,allFollows,closed;
    private final List<JSONObject> displayed=new ArrayList<>();
    private LinearLayout currentRow;
    private int columns, column;
    BrowsePanel(Activity h,TwitchAccount a,ChannelLibrary lib,RemoteImages remote,Consumer<String> open,Consumer<String> profileAction,Runnable login) {
        host=h;account=a;library=lib;images=remote;watch=open;profile=profileAction;signIn=login;
        view=Ui.column(h);view.setPadding(dp(16),dp(10),dp(16),dp(8));view.setBackgroundColor(Ui.BG);
        title=Ui.heading(h,"Discover",27);view.addView(title);
        entry=Ui.row(h);entry.setPadding(0,dp(8),0,dp(8));
        search=new EditText(h); search.setSingleLine(true);search.setHint("Channel name or URL");search.setHintTextColor(Ui.MUTED);
        search.setTextColor(Color.WHITE);search.setTextSize(15);search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setOnEditorActionListener((v,id,event)->{if(id==EditorInfo.IME_ACTION_SEARCH){search();return true;}return false;});
        entry.addView(search,new LinearLayout.LayoutParams(0,dp(48),1));entry.addView(Ui.button(h,"Search",this::search));view.addView(entry);
        options=Ui.row(h);mode=Ui.button(h,"Categories",this::changeMode);Ui.addSpaced(options,mode,-2,-2,0,8);
        refresh=Ui.button(h,"Refresh",this::reset);options.addView(refresh);view.addView(options);
        status=Ui.text(h,"",13,Ui.MUTED);status.setPadding(0,dp(7),0,dp(8));status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);view.addView(status);
        scroll=new ScrollView(h);scroll.setFillViewport(false);results=Ui.column(h);scroll.addView(results);view.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        more=Ui.button(h,"Load more",()->load(true));more.setVisibility(View.GONE);view.addView(more);
    }
    private int dp(int x){return Ui.dp(host,x);}
    void show(String name){
        tab=name;allFollows=false;endpoint=name.equals("Following")?"streams/followed":"streams";query="";game="";search.setText("");
        entry.setVisibility(name.equals("Discover")?View.VISIBLE:View.GONE);
        options.setVisibility(name.equals("Saved")?View.GONE:View.VISIBLE);
        mode.setText(name.equals("Following")?"All followed":"Categories");title.setText(name);
        reset();
    }
    void refresh(){show(tab);}
    void reflow(){if(!displayed.isEmpty()){results.removeAllViews();resetGrid();for(JSONObject item:displayed)addCard(item,endpoint);}}
    private void changeMode(){
        if(account.current()==null){signIn.run();return;}
        if(tab.equals("Following")){allFollows=!allFollows;endpoint=allFollows?"channels/followed":"streams/followed";mode.setText(allFollows?"Live now":"All followed");title.setText(allFollows?"All followed":"Following · live now");}
        else {boolean cats=endpoint.equals("games/top")||endpoint.equals("search/categories");endpoint=cats?"streams":"games/top";query="";game="";search.setText("");mode.setText(cats?"Categories":"Live channels");title.setText(cats?"Discover":"Categories");}
        reset();
    }
    private void search(){
        query=search.getText().toString().trim();game="";
        ((android.view.inputmethod.InputMethodManager)host.getSystemService(Activity.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(search.getWindowToken(),0);
        if(account.current()==null||query.startsWith("https://")){
            try {watch.accept(ChannelInput.parse(query));}catch(IllegalArgumentException e){status.setText("Enter a Twitch channel name or link to watch, or sign in to search.");}return;
        }
        if(query.isEmpty()){endpoint="streams";title.setText("Discover");}
        else {endpoint=(endpoint.equals("games/top")||endpoint.equals("search/categories"))?"search/categories":"search/channels";title.setText("Search results");}
        reset();
    }
    private void reset(){generation++;loading=false;cursor="";displayed.clear();results.removeAllViews();resetGrid();scroll.scrollTo(0,0);more.setVisibility(View.GONE);load(false);}
    private void resetGrid(){columns=Math.max(1,Math.min(3,host.getResources().getConfiguration().screenWidthDp/340));column=0;currentRow=null;}
    private void section(String heading,List<String> names){
        if(names.isEmpty())return;
        TextView t=Ui.heading(host,heading,18);t.setPadding(0,dp(16),0,dp(8));results.addView(t);
        for(String name:names){
            LinearLayout row=Ui.row(host);row.setPadding(dp(12),dp(8),dp(8),dp(8));row.setBackground(Ui.ripple(host,Ui.PANEL,10));
            TextView label=Ui.heading(host,name,16);row.addView(label,new LinearLayout.LayoutParams(0,dp(44),1));
            label.setGravity(Gravity.CENTER_VERTICAL);label.setOnClickListener(v->watch.accept(name));row.setOnClickListener(v->watch.accept(name));
            Ui.addSpaced(row,Ui.button(host,"Profile",()->profile.accept(name)),-2,-2,0,6);
            row.addView(Ui.button(host,library.contains(name)?"★":"☆",()->{library.toggle(name);reset();}));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(6);results.addView(row,lp);
        }
    }
    private void load(boolean append){
        if(loading||closed)return;
        if(tab.equals("Saved")){
            status.setText("Stored on this device. These are separate from Twitch follows.");
            section("Saved channels",library.saved());section("Recently watched",library.recent());
            if(library.saved().isEmpty()&&library.recent().isEmpty())results.addView(Ui.text(host,"Open a channel from Discover, then tap Save.",15,Ui.MUTED));return;
        }
        if(account.current()==null){
            status.setText(tab.equals("Following")?"Sign in to sync your Twitch follows.":"Watch by entering a Twitch channel name or link above.");
            results.addView(Ui.button(host,"Connect Twitch account",signIn));
            section("Saved channels",library.saved());section("Recently watched",library.recent());return;
        }
        loading=true;more.setEnabled(false);status.setText("Loading…");
        final int request=generation;final String ep=endpoint,q=query,g=game,c=append?cursor:"";
        final TwitchAccount.Session session=account.current();
        worker.execute(()->{
            try{
                ArrayList<String> params=new ArrayList<>();Collections.addAll(params,"first","30");
                if(ep.endsWith("/followed"))Collections.addAll(params,"user_id",session.user);
                if(ep.startsWith("search/"))Collections.addAll(params,"query",q);
                if(!g.isEmpty())Collections.addAll(params,"game_id",g);
                if(!c.isEmpty())Collections.addAll(params,"after",c);
                JSONObject response=account.helix(ep,params.toArray(new String[0]));
                host.runOnUiThread(()->{
                    if(request!=generation||host.isDestroyed()||closed)return;loading=false;more.setEnabled(true);
                    JSONArray list=response.optJSONArray("data");int n=list==null?0:list.length();
                    status.setText(n==0&&!append?"No channels or categories found.":"");
                    for(int i=0;i<n;i++){JSONObject item=list.optJSONObject(i);if(item!=null){displayed.add(item);addCard(item,ep);}}
                    JSONObject page=response.optJSONObject("pagination");cursor=page==null?"":page.optString("cursor");more.setVisibility(cursor.isEmpty()?View.GONE:View.VISIBLE);
                });
            }catch(Exception e){host.runOnUiThread(()->{if(request!=generation||host.isDestroyed()||closed)return;loading=false;more.setEnabled(true);status.setText(account.current()==null?"Session ended. Sign in again.":"Could not load Twitch. Refresh to retry.");if(account.current()==null){results.removeAllViews();results.addView(Ui.button(host,"Sign in",signIn));}});}
        });
    }
    private void addCard(JSONObject item,String ep){
        boolean cat=ep.equals("games/top")||ep.equals("search/categories"), follow=ep.equals("channels/followed");
        boolean live=ep.startsWith("streams")||item.optBoolean("is_live");
        String login=item.optString("user_login",item.optString("broadcaster_login"));
        String name=cat?item.optString("name"):item.optString("user_name",item.optString("broadcaster_name",item.optString("display_name",login)));
        String desc=item.optString("title"),gameName=item.optString("game_name");
        if(column==0){currentRow=Ui.row(host);currentRow.setGravity(Gravity.TOP);results.addView(currentRow,new LinearLayout.LayoutParams(-1,-2));}
        LinearLayout card=Ui.column(host);card.setPadding(dp(10),dp(10),dp(10),dp(10));card.setBackground(Ui.ripple(host,Ui.PANEL,12));
        LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(0,-2,1);cp.setMargins(0,0,dp(8),dp(8));currentRow.addView(card,cp);
        if(++column>=columns)column=0;
        FrameLayout thumbFrame=new FrameLayout(host);thumbFrame.setBackground(Ui.bg(host,Ui.RAISED,8));thumbFrame.setClipToOutline(true);
        ImageView image=new ImageView(host);image.setScaleType(ImageView.ScaleType.CENTER_CROP);thumbFrame.addView(image,new FrameLayout.LayoutParams(-1,-1));
        String thumb=item.optString("thumbnail_url",item.optString("box_art_url"));
        if(!thumb.isEmpty()){
            card.addView(thumbFrame,new LinearLayout.LayoutParams(-1,dp(cat?148:166)));
            images.into(image,thumb.replace("{width}",cat?"144":"480").replace("{height}",cat?"192":"270"));
        }
        TextView nameView=Ui.heading(host,name,17);nameView.setMaxLines(1);nameView.setPadding(0,dp(8),0,0);card.addView(nameView);
        if(!cat){String line=live?"● LIVE":(follow?"FOLLOWED":"OFFLINE");if(item.has("viewer_count"))line+="  ·  "+item.optInt("viewer_count")+" viewers";card.addView(Ui.text(host,line,12,live?Ui.LIVE:Ui.MUTED));}
        if(!desc.isEmpty()){TextView t=Ui.text(host,desc,13,Ui.INK);t.setMaxLines(2);card.addView(t);}if(!gameName.isEmpty())card.addView(Ui.text(host,gameName,12,Ui.MUTED));
        if(!cat&&!login.isEmpty()){
            LinearLayout action=Ui.row(host);action.setPadding(0,dp(8),0,0);
            Ui.addSpaced(action,Ui.button(host,live?"Watch":"Profile",()->{if(live)watch.accept(login);else profile.accept(login);}),0,-2,1,6);
            if(live)Ui.addSpaced(action,Ui.button(host,"Info",()->profile.accept(login)),-2,-2,0,6);
            Button save=Ui.button(host,library.contains(login)?"★":"☆",()->{});save.setContentDescription("Toggle saved channel");
            save.setOnClickListener(v->{library.toggle(login);save.setText(library.contains(login)?"★":"☆");});action.addView(save);card.addView(action);
        }
        card.setContentDescription(name+(live?", live":"")+(cat?", browse category":""));
        card.setOnClickListener(v->{if(cat){game=item.optString("id");endpoint="streams";query="";title.setText(name);mode.setText("Categories");reset();}else if(!login.isEmpty()){if(live)watch.accept(login);else profile.accept(login);}});
    }
    void close(){closed=true;generation++;worker.shutdownNow();}
}
