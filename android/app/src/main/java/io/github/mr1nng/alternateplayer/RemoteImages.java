package io.github.mr1nng.alternateplayer;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;
import java.io.*;
import java.net.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Small, bounded image loader. No credentials; strict HTTPS host allowlist. */
final class RemoteImages implements AutoCloseable {
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ThreadPoolExecutor workers=new ThreadPoolExecutor(3,3,10,TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(96),new ThreadPoolExecutor.DiscardOldestPolicy());
    private final LruCache<String,Bitmap> cache=new LruCache<String,Bitmap>(12*1024*1024){
        @Override protected int sizeOf(String k,Bitmap b){return b.getAllocationByteCount();}
    };
    private volatile boolean closed;
    static boolean permitted(URL u) {
        String h=u.getHost();
        return "https".equals(u.getProtocol())&&u.getUserInfo()==null&&u.getPort()==-1&&
            (h.equals("static-cdn.jtvnw.net")||h.endsWith(".jtvnw.net")||h.equals("clips-media-assets2.twitch.tv")||
             h.equals("cdn.betterttv.net")||h.equals("cdn.frankerfacez.com")||h.equals("cdn.7tv.app"));
    }
    void into(ImageView target,String url){target.setTag(url);get(url,b->{if(url.equals(target.getTag()))target.setImageBitmap(b);});}
    void get(String url,Consumer<Bitmap> consumer){
        if(closed||url==null||url.isEmpty())return;
        Bitmap cached=cache.get(url);if(cached!=null){consumer.accept(cached);return;}
        workers.execute(()->{
            try {
                URL u=new URL(url);if(!permitted(u))return;
                HttpURLConnection c=(HttpURLConnection)u.openConnection();
                c.setConnectTimeout(6000);c.setReadTimeout(6000);c.setInstanceFollowRedirects(false);
                try {
                    if(c.getResponseCode()!=200)return;
                    ByteArrayOutputStream out=new ByteArrayOutputStream();
                    try(InputStream in=c.getInputStream()){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(out.size()+n>1_500_000)return;out.write(b,0,n);}}
                    byte[] data=out.toByteArray();BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;
                    BitmapFactory.decodeByteArray(data,0,data.length,opts);
                    if(opts.outWidth<=0||opts.outHeight<=0||opts.outWidth>2048||opts.outHeight>2048)return;
                    opts.inJustDecodeBounds=false;while(opts.outWidth/Math.max(1,opts.inSampleSize)>640)opts.inSampleSize=Math.max(2,opts.inSampleSize*2);
                    Bitmap bitmap=BitmapFactory.decodeByteArray(data,0,data.length,opts);if(bitmap==null||closed)return;
                    cache.put(url,bitmap);main.post(()->{if(!closed)consumer.accept(bitmap);});
                } finally {c.disconnect();}
            } catch(Exception ignored){}
        });
    }
    @Override public void close(){closed=true;workers.shutdownNow();cache.evictAll();main.removeCallbacksAndMessages(null);}
}
