package io.github.mr1nng.alternateplayer;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import org.json.*;
import java.net.*;
import java.io.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Native directory and followed-channel views, backed by official Helix endpoints. */
final class BrowsePanel {
    private final Activity host;
    private final TwitchAccount account;
    private final Consumer<String> watch;
    private final Runnable signIn;
    private final ExecutorService worker=Executors.newSingleThreadExecutor(), images=Executors.newFixedThreadPool(3);
    final LinearLayout view, results;
    private final TextView title, status;
    private final EditText search;
    private final Button mode, more;
    private String tab="Discover", endpoint="streams", query="", game="", cursor="";
    private int generation;
    private boolean loading, allFollows;
    BrowsePanel(Activity h,TwitchAccount a,Consumer<String> open,Runnable login) {
        host=h;account=a;watch=open;signIn=login;
        view=column();view.setPadding(dp(16),dp(8),dp(16),dp(8));view.setBackgroundColor(0xff101619);
        title=text("Discover",24,0xffeff5f5);title.setTypeface(null,android.graphics.Typeface.BOLD);view.addView(title);
        LinearLayout row=new LinearLayout(h);row.setGravity(Gravity.CENTER_VERTICAL);
        search=new EditText(h); search.setSingleLine(true);search.setHint("Search channels or category");search.setTextColor(Color.WHITE);
        search.setTextSize(15);search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setOnEditorActionListener((v,id,event)->{if(id==EditorInfo.IME_ACTION_SEARCH){search();return true;}return false;});
        row.addView(search,new LinearLayout.LayoutParams(0,dp(52),1));row.addView(button("Search",this::search));view.addView(row);
        LinearLayout options=new LinearLayout(h);mode=button("Categories",this::changeMode);options.addView(mode);options.addView(button("Refresh",()->reset()));view.addView(options);
        status=text("",14,0xffa4b7b9);status.setPadding(0,dp(5),0,dp(8));view.addView(status);
        ScrollView scroll=new ScrollView(h);results=column();scroll.addView(results);view.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        more=button("Load more",()->load(true));more.setVisibility(View.GONE);view.addView(more);
    }
    private int dp(int x){return Math.round(x*host.getResources().getDisplayMetrics().density);}
    private LinearLayout column(){LinearLayout l=new LinearLayout(host);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private TextView text(String s,int size,int color){TextView t=new TextView(host);t.setText(s);t.setTextSize(size);t.setTextColor(color);return t;}
    private Button button(String s,Runnable r){Button b=new Button(host);b.setText(s);b.setAllCaps(false);b.setOnClickListener(v->r.run());return b;}
    void show(String name){tab=name;allFollows=false;endpoint=name.equals("Following")?"streams/followed":"streams";query="";game="";search.setText("");search.setVisibility(name.equals("Following")?View.GONE:View.VISIBLE);((View)search.getParent()).setVisibility(name.equals("Following")?View.GONE:View.VISIBLE);mode.setText(name.equals("Following")?"All followed channels":"Categories");title.setText(name);reset();}
    void refresh(){show(tab);}
    private void changeMode(){
        if(tab.equals("Following")){allFollows=!allFollows;endpoint=allFollows?"channels/followed":"streams/followed";mode.setText(allFollows?"Live now":"All followed channels");title.setText(allFollows?"All followed channels":"Following · live now");}
        else {boolean categories=endpoint.equals("games/top")||endpoint.equals("search/categories");endpoint=categories?"streams":"games/top";query="";game="";search.setText("");mode.setText(categories?"Categories":"Live channels");title.setText(categories?"Discover":"Categories");}reset();
    }
    private void search(){
        query=search.getText().toString().trim();game="";
        if(query.isEmpty()){endpoint="streams";title.setText("Discover");}
        else {endpoint=(endpoint.equals("games/top")||endpoint.equals("search/categories"))?"search/categories":"search/channels";title.setText("Search results");}
        ((android.view.inputmethod.InputMethodManager)host.getSystemService(Activity.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(search.getWindowToken(),0);reset();
    }
    private void reset(){generation++;loading=false;cursor="";results.removeAllViews();more.setVisibility(View.GONE);load(false);}
    private void load(boolean append){
        if(loading)return;
        if(account.current()==null){status.setText("Sign in to browse Twitch and see your followed channels.");results.removeAllViews();results.addView(button("Sign in to Twitch",signIn));return;}
        loading=true;more.setEnabled(false);status.setText("Loading…");
        final int request=generation;final String ep=endpoint,q=query,g=game,c=append?cursor:"";
        worker.execute(()->{
            try{
                java.util.ArrayList<String> params=new java.util.ArrayList<>();java.util.Collections.addAll(params,"first","30");
                if(ep.endsWith("/followed"))java.util.Collections.addAll(params,"user_id",account.current().user);
                if(ep.startsWith("search/"))java.util.Collections.addAll(params,"query",q);
                if(!g.isEmpty())java.util.Collections.addAll(params,"game_id",g);
                if(!c.isEmpty())java.util.Collections.addAll(params,"after",c);
                JSONObject response=account.helix(ep,params.toArray(new String[0]));
                host.runOnUiThread(()->{
                    if(request!=generation||host.isDestroyed())return;loading=false;more.setEnabled(true);
                    JSONArray list=response.optJSONArray("data");int n=list==null?0:list.length();
                    if(n==0&&!append)status.setText("No channels or categories found.");else status.setText("");
                    for(int i=0;i<n;i++){JSONObject item=list.optJSONObject(i);if(item!=null)addCard(item,ep,request);}
                    JSONObject page=response.optJSONObject("pagination");cursor=page==null?"":page.optString("cursor");more.setVisibility(cursor.isEmpty()?View.GONE:View.VISIBLE);
                });
            }catch(Exception e){host.runOnUiThread(()->{if(request!=generation||host.isDestroyed())return;loading=false;more.setEnabled(true);status.setText(account.current()==null?"Session ended. Sign in again.":"Could not load Twitch. Refresh to retry.");if(account.current()==null){results.removeAllViews();results.addView(button("Sign in",signIn));}});}
        });
    }
    private void addCard(JSONObject item,String ep,int request){
        boolean cat=ep.equals("games/top")||ep.equals("search/categories"), follow=ep.equals("channels/followed");
        boolean live=ep.startsWith("streams")||item.optBoolean("is_live");
        String login=item.optString("user_login",item.optString("broadcaster_login"));
        String name=cat?item.optString("name"):item.optString("user_name",item.optString("broadcaster_name",item.optString("display_name",login)));
        String desc=item.optString("title"), gameName=item.optString("game_name");
        LinearLayout card=new LinearLayout(host);card.setGravity(Gravity.CENTER_VERTICAL);card.setPadding(dp(8),dp(8),dp(8),dp(8));card.setBackgroundColor(0xff202b30);
        LinearLayout.LayoutParams cardParams=new LinearLayout.LayoutParams(-1,-2);cardParams.bottomMargin=dp(8);results.addView(card,cardParams);
        ImageView image=new ImageView(host);image.setScaleType(ImageView.ScaleType.CENTER_CROP);image.setBackgroundColor(0xff34434a);card.addView(image,new LinearLayout.LayoutParams(dp(112),dp(68)));
        LinearLayout words=column();words.setPadding(dp(12),0,0,0);card.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        TextView nameView=text(name,17,0xfff0f7f6);nameView.setTypeface(null,android.graphics.Typeface.BOLD);nameView.setMaxLines(1);words.addView(nameView);
        if(!cat){String line=live?"● LIVE":(follow?"FOLLOWED":"OFFLINE");if(item.has("viewer_count"))line+="  ·  "+item.optInt("viewer_count")+" viewers";words.addView(text(line,12,live?0xff67e8cc:0xffa4b7b9));}
        if(!desc.isEmpty()){TextView t=text(desc,13,0xffd0dedf);t.setMaxLines(2);words.addView(t);}if(!gameName.isEmpty())words.addView(text(gameName,12,0xff9aafb3));
        card.setContentDescription(name+(live?", live":"")+(cat?", browse category":", watch channel"));
        card.setOnClickListener(v->{if(cat){game=item.optString("id");endpoint="streams";query="";title.setText(name);mode.setText("Categories");reset();}else if(!login.isEmpty())watch.accept(login);});
        String thumb=item.optString("thumbnail_url",item.optString("box_art_url"));if(!thumb.isEmpty())loadImage(image,thumb,request);
    }
    private void loadImage(ImageView target,String url,int request){
        images.execute(()->{try{
            URL u=new URL(url.replace("{width}","320").replace("{height}","180"));String h=u.getHost();
            if(!u.getProtocol().equals("https")||!(h.equals("static-cdn.jtvnw.net")||h.endsWith(".jtvnw.net")||h.equals("static-cdn.jtvnw.net"))||u.getUserInfo()!=null||u.getPort()!=-1)return;
            HttpURLConnection c=(HttpURLConnection)u.openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(5000);c.setReadTimeout(5000);
            try{if(c.getResponseCode()!=200)return;ByteArrayOutputStream bytes=new ByteArrayOutputStream();try(InputStream in=c.getInputStream()){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(bytes.size()+n>1000000)return;bytes.write(b,0,n);}}byte[] data=bytes.toByteArray();BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(data,0,data.length,opts);if(opts.outWidth<=0||opts.outHeight<=0||opts.outWidth>2000||opts.outHeight>2000)return;opts.inJustDecodeBounds=false;Bitmap bitmap=BitmapFactory.decodeByteArray(data,0,data.length,opts);host.runOnUiThread(()->{if(request==generation&&!host.isDestroyed())target.setImageBitmap(bitmap);});}finally{c.disconnect();}
        }catch(Exception ignored){}});
    }
    void close(){generation++;worker.shutdownNow();images.shutdownNow();}
}
