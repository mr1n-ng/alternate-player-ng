package io.github.mr1nng.alternateplayer;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import org.json.JSONObject;
import org.json.JSONArray;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

/** Official Twitch public-client device authorization and Helix. Never logs tokens. */
final class TwitchAccount {
    static final String SCOPES = "user:read:follows chat:read chat:edit";
    static final String ID = "https://id.twitch.tv/oauth2/";
    private final SharedPreferences prefs;
    private static final String KEY = "apng-twitch-session-v1";
    private volatile Session session;
    private long epoch;
    private final Object refreshLock=new Object();
    TwitchAccount(Context context) {
        prefs = context.getSharedPreferences("twitch_account", Context.MODE_PRIVATE);
        try {
            String saved = prefs.getString("session", "");
            if (!saved.isEmpty()) {
                byte[] blob = Base64.decode(saved, Base64.NO_WRAP);
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, blob, 0, 12));
                session = Session.from(new JSONObject(new String(cipher.doFinal(blob,12,blob.length-12), StandardCharsets.UTF_8)));
            }
        } catch (Exception e) { prefs.edit().remove("session").apply(); }
    }
    static final class Session {
        final String client, access, refresh, login, user;
        Session(String c,String a,String r,String l,String u) {client=c;access=a;refresh=r;login=l;user=u;}
        static Session from(JSONObject j) throws Exception {
            return new Session(j.getString("client"),j.getString("access"),j.getString("refresh"),j.getString("login"),j.getString("user"));
        }
        JSONObject json() throws Exception {
            return new JSONObject().put("client",client).put("access",access).put("refresh",refresh).put("login",login).put("user",user);
        }
    }
    static final class Failure extends IOException {
        final int status; final String reason;
        Failure(int s,String r) {super(s == 401 ? "Twitch session needs attention. Sign in again." : "Twitch request failed (HTTP "+s+").");status=s;reason=r;}
    }
    Session current() {return session;}
    String clientId() {return prefs.getString("client", BuildConfig.TWITCH_CLIENT_ID);}
    static boolean validClient(String s) {return s != null && s.matches("[A-Za-z0-9]{20,80}");}
    void setClient(String c) {prefs.edit().putString("client",c).apply();}
    synchronized void clear() {epoch++;session=null;prefs.edit().remove("session").apply();}
    void revoke(Session old) throws Exception { if(old != null) request(ID+"revoke",form("client_id",old.client,"token",old.access),null,null); }
    private javax.crypto.SecretKey key() throws Exception {
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if (!ks.containsAlias(KEY)) {
            KeyGenerator gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
            gen.init(new KeyGenParameterSpec.Builder(KEY,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
            return gen.generateKey();
        }
        return (javax.crypto.SecretKey)ks.getKey(KEY,null);
    }
    private synchronized void save(Session next) throws Exception {
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key());
        byte[] iv=cipher.getIV(), encrypted=cipher.doFinal(next.json().toString().getBytes(StandardCharsets.UTF_8));
        if(iv.length!=12) throw new IOException("Unexpected key format");
        byte[] blob=new byte[iv.length+encrypted.length];System.arraycopy(iv,0,blob,0,iv.length);System.arraycopy(encrypted,0,blob,iv.length,encrypted.length);
        if (!prefs.edit().putString("session",Base64.encodeToString(blob,Base64.NO_WRAP)).commit()) throw new IOException("Could not save account");
        session=next;
    }
    JSONObject begin(String client) throws Exception {
        if(!validClient(client)) throw new IOException("Enter a valid public Twitch Client ID.");
        return request(ID+"device",form("client_id",client,"scopes",SCOPES),null,null);
    }
    JSONObject poll(String client,String code) throws Exception {
        return request(ID+"token",form("client_id",client,"scopes",SCOPES,"device_code",code,"grant_type","urn:ietf:params:oauth:grant-type:device_code"),null,null);
    }
    Session authorize(String client,JSONObject token) throws Exception {
        long version; synchronized(this){version=epoch;}
        Session next=check(client,token.getString("access_token"),token.getString("refresh_token"));
        synchronized(this){if(version!=epoch)throw new IOException("Authorization canceled.");save(next);}
        return next;
    }
    private Session check(String client,String access,String refresh) throws Exception {
        JSONObject v=request(ID+"validate",null,"OAuth "+access,null);
        if(!client.equals(v.optString("client_id"))||v.optString("user_id").isEmpty()||!v.optString("login").matches("[a-z0-9_]{1,25}"))
            throw new IOException("Invalid Twitch account.");
        JSONArray scopes=v.optJSONArray("scopes");
        for(String scope:SCOPES.split(" ")) {
            boolean found=false;
            if(scopes!=null) for(int i=0;i<scopes.length();i++) if(scope.equals(scopes.optString(i)))found=true;
            if(!found) throw new IOException("Required permissions were not granted.");
        }
        return new Session(client,access,refresh,v.getString("login"),v.getString("user_id"));
    }
    Session validate() throws Exception {
        Session old=session;if(old==null)throw new IOException("Sign in to Twitch first.");
        try {Session next=check(old.client,old.access,old.refresh);synchronized(this){if(session==old)session=next;return session;}}
        catch(Failure e){if(e.status!=401)throw e;return refresh(old);}
    }
    private Session refresh(Session old) throws Exception {
        synchronized(refreshLock){
            long version;Session current;
            synchronized(this){current=session;version=epoch;}
            if(current==null||!current.client.equals(old.client)||!current.user.equals(old.user))throw new IOException("Signed out.");
            if(!current.access.equals(old.access))return current;
            try {
                JSONObject t=request(ID+"token",form("client_id",old.client,"grant_type","refresh_token","refresh_token",old.refresh),null,null);
                Session next=check(old.client,t.getString("access_token"),t.optString("refresh_token",old.refresh));
                synchronized(this){if(epoch!=version||session==null)throw new IOException("Signed out.");save(next);return next;}
            }catch(Failure e){if(e.status==400||e.status==401)synchronized(this){if(epoch==version)clear();}throw e;}
        }
    }
    JSONObject helix(String path,String... query) throws Exception {
        Session old=session;if(old==null)throw new IOException("Sign in to Twitch first.");
        String url="https://api.twitch.tv/helix/"+path+"?"+form(query);
        try{return request(url,null,"Bearer "+old.access,old.client);}
        catch(Failure e){if(e.status!=401)throw e;Session next=refresh(old);return request(url,null,"Bearer "+next.access,next.client);}
    }
    private static String encode(String s) { try {return URLEncoder.encode(s,"UTF-8");} catch(java.io.UnsupportedEncodingException e){throw new AssertionError(e);} }
    static String form(String... pairs) {
        StringBuilder b=new StringBuilder();for(int i=0;i<pairs.length;i+=2){
            if(i>0)b.append('&');b.append(encode(pairs[i])).append('=').append(encode(pairs[i+1]));
        }return b.toString();
    }
    private static JSONObject request(String url,String form,String auth,String client) throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setConnectTimeout(12000);c.setReadTimeout(15000);c.setInstanceFollowRedirects(false);
        c.setRequestProperty("Accept","application/json");
        if(auth!=null)c.setRequestProperty("Authorization",auth);
        if(client!=null)c.setRequestProperty("Client-Id",client);
        try {
            if(form!=null){c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/x-www-form-urlencoded");try(OutputStream o=c.getOutputStream()){o.write(form.getBytes(StandardCharsets.UTF_8));}}
            int s=c.getResponseCode();
            InputStream raw=s>=200&&s<300?c.getInputStream():c.getErrorStream();
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            if(raw!=null)try(InputStream in=raw){byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){if(out.size()+n>2_000_000)throw new IOException("Twitch response too large.");out.write(buf,0,n);}}
            JSONObject j;try{j=new JSONObject(out.toString("UTF-8"));}catch(Exception e){j=new JSONObject();}
            if(s<200||s>=300)throw new Failure(s,j.optString("message",j.optString("error","")));
            return j;
        }finally{c.disconnect();}
    }
}
