package io.github.mr1nng.alternateplayer;

import android.app.*;
import android.content.*;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.IBinder;
import androidx.media3.common.*;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.hls.HlsMediaSource;

/** Explicit listen-in-background mode, using a private media playback foreground service. */
@UnstableApi
public final class AudioPlaybackService extends Service {
    static final String START="apng.audio.START",STOP="apng.audio.STOP",TOGGLE="apng.audio.TOGGLE";
    private static final String NOTIFICATION_CHANNEL="audio_playback";
    private static final int ID=27;
    private ExoPlayer player;
    private MediaSession media;
    private String channel="";
    private final java.util.concurrent.ExecutorService resolver=java.util.concurrent.Executors.newSingleThreadExecutor();
    private final android.os.Handler main=new android.os.Handler(android.os.Looper.getMainLooper());
    private int generation;
    static volatile boolean active;
    static volatile String activeChannel="";
    @Override public void onCreate(){
        super.onCreate();
        NotificationManager manager=getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(NOTIFICATION_CHANNEL,"Live audio playback",NotificationManager.IMPORTANCE_LOW));
        media=new MediaSession(this,"AlternatePlayerNG");
        media.setCallback(new MediaSession.Callback(){
            @Override public void onPlay(){if(player!=null)player.play();}
            @Override public void onPause(){if(player!=null)player.pause();}
            @Override public void onStop(){stopSelf();}
        });
        media.setActive(true);
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent==null||STOP.equals(intent.getAction())){stopSelf();return START_NOT_STICKY;}
        if(TOGGLE.equals(intent.getAction())){if(player!=null){if(player.getPlayWhenReady())player.pause();else player.play();}return START_NOT_STICKY;}
        if(!START.equals(intent.getAction())){stopSelf();return START_NOT_STICKY;}
        try{channel=ChannelInput.parse(intent.getStringExtra("channel"));}catch(Exception e){stopSelf();return START_NOT_STICKY;}
        startForeground(ID,notification(false));activeChannel=channel;active=true;
        if(player!=null){player.release();player=null;}
        int request=++generation;String name=channel;
        android.content.SharedPreferences prefs=getSharedPreferences("settings",MODE_PRIVATE);
        String device=prefs.getString("device","");boolean hevc=prefs.getBoolean("hevc",false);
        resolver.execute(()->{try{
            Uri source=TwitchStream.resolve(name,device,hevc);
            main.post(()->{if(generation==request&&active)play(source);});
        }catch(Exception e){main.post(()->{if(generation==request)stopSelf();});}});
        return START_NOT_STICKY;
    }
    private void play(Uri source){
        androidx.media3.common.util.Log.setLogLevel(androidx.media3.common.util.Log.LOG_LEVEL_OFF);
        player=new ExoPlayer.Builder(this).build();player.setAudioAttributes(AudioAttributes.DEFAULT,true);player.setHandleAudioBecomingNoisy(true);player.setWakeMode(C.WAKE_MODE_LOCAL);
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO,true).build());
        player.addListener(new Player.Listener(){
            @Override public void onIsPlayingChanged(boolean playing){update();}
            @Override public void onPlaybackStateChanged(int state){update();if(state==Player.STATE_ENDED)stopSelf();}
            @Override public void onPlayWhenReadyChanged(boolean ready,int reason){update();}
            @Override public void onPlayerError(PlaybackException error){stopSelf();}
        });
        media.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,channel).putString(MediaMetadata.METADATA_KEY_ARTIST,"Alternate Player NG").build());
        DefaultHttpDataSource.Factory http=new DefaultHttpDataSource.Factory().setUserAgent("AlternatePlayerNG-Android/0.3").setConnectTimeoutMs(15000).setReadTimeoutMs(15000);
        player.setMediaSource(new HlsMediaSource.Factory(http).createMediaSource(new MediaItem.Builder().setUri(source).setMimeType(MimeTypes.APPLICATION_M3U8).build()));
        player.prepare();player.play();update();
    }
    private PendingIntent command(String action,int request){return PendingIntent.getService(this,request,new Intent(this,AudioPlaybackService.class).setAction(action),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);}
    private Notification notification(boolean playing){
        Intent open=new Intent(this,MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
        open.putExtra("resume_audio",channel);
        PendingIntent launch=PendingIntent.getActivity(this,0,open,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this,NOTIFICATION_CHANNEL).setSmallIcon(android.R.drawable.ic_media_play).setContentTitle(channel)
            .setContentText("Live audio · Alternate Player NG").setContentIntent(launch).setOnlyAlertOnce(true).setOngoing(playing)
            .addAction(new Notification.Action.Builder(playing?android.R.drawable.ic_media_pause:android.R.drawable.ic_media_play,playing?"Pause":"Play",command(TOGGLE,1)).build())
            .addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,"Stop",command(STOP,2)).build())
            .setStyle(new Notification.MediaStyle().setMediaSession(media.getSessionToken()).setShowActionsInCompactView(0,1)).build();
    }
    // Android exempts active MediaSession MediaStyle notifications from POST_NOTIFICATIONS.
    // https://developer.android.com/develop/ui/views/notifications/notification-permission#exemptions
    @android.annotation.SuppressLint("NotificationPermission")
    private void update(){
        if(player==null||!active)return;boolean playing=player.getPlayWhenReady();
        int state=player.getPlaybackState()==Player.STATE_BUFFERING?PlaybackState.STATE_BUFFERING:playing?PlaybackState.STATE_PLAYING:PlaybackState.STATE_PAUSED;
        media.setPlaybackState(new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PAUSE|PlaybackState.ACTION_PLAY_PAUSE|PlaybackState.ACTION_STOP).setState(state,PlaybackState.PLAYBACK_POSITION_UNKNOWN,playing?1:0).build());
        getSystemService(NotificationManager.class).notify(ID,notification(playing));
    }
    @Override public void onTaskRemoved(Intent rootIntent){if(player!=null&&!player.getPlayWhenReady())stopSelf();super.onTaskRemoved(rootIntent);}
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public void onDestroy(){generation++;resolver.shutdownNow();main.removeCallbacksAndMessages(null);active=false;activeChannel="";if(player!=null){player.release();player=null;}media.setActive(false);media.release();stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();}
}
