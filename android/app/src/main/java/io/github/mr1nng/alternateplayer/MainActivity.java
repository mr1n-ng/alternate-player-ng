package io.github.mr1nng.alternateplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PictureInPictureParams;
import android.content.Intent;
import android.content.ComponentName;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.util.Rational;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.*;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.hls.HlsMediaSource;
import androidx.media3.ui.PlayerView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

@UnstableApi
public final class MainActivity extends Activity {
    private static final int BG = 0xff101619, PANEL = 0xff202b30, INK = 0xffeff5f5, MUTED = 0xffa4b7b9, ACCENT = 0xff67e8cc;
    private static final String[] BUFFER_LABELS = {"Low latency", "Balanced", "Stable"};
    private final ExecutorService resolver = Executors.newSingleThreadExecutor();
    private Future<?> pending;
    private int requestId;
    private SharedPreferences prefs;
    private String deviceId, channel = "", chatChannel = "";
    private ExoPlayer player;
    private PlayerView playerView;
    private LinearLayout root, header, content, chatPanel;
    private FrameLayout videoFrame;
    private HorizontalScrollView actions;
    private EditText input;
    private TextView status, details;
    private Button expand, chatButton, saveButton, audioButton, miniPause;
    private LinearLayout miniBar; private TextView miniTitle;
    private ChannelLibrary library; private ChannelProfile profile; private RemoteImages images; private ChatEmotes chatEmotes;
    private Uri resolvedUri; private boolean audioOnly, thirdParty, backgroundHandOff;
    private int reconnectAttempts; private boolean chatSendBusy;
    private final Runnable reconnect = this::reconnectChatIfVisible;
    private WebView chat;
    private TwitchAccount account;
    private BrowsePanel browse;
    private LinearLayout navigation, nativeChat, messages, watchHeader;
    private ScrollView messageScroll;
    private EditText chatInput;
    private TextView chatStatus;
    private Button sendChat, accountButton;
    private TwitchChat irc;
    private String screen = "Watch";
    private final ExecutorService authWorker = Executors.newSingleThreadExecutor();
    private final ExecutorService chatSender = Executors.newSingleThreadExecutor();
    private final android.os.Handler authTimer = new android.os.Handler(android.os.Looper.getMainLooper());
    private volatile int authGeneration;
    private AlertDialog loginDialog;
    private boolean loginPending;
    private final Runnable validation = new Runnable() {
        public void run() {
            if (isDestroyed()) return;
            if (account.current() != null) authWorker.execute(() -> {
                try { account.validate(); } catch (Exception ignored) {}
                runOnUiThread(() -> { if (!isDestroyed()) {updateAccount(); if(account.current()==null&&irc!=null){disconnectChat();if(chatOpen&&screen.equals("Watch"))loadChat();}} });
            });
            authTimer.postDelayed(this, 3600000);
        }
    };
    private boolean chatOpen, full, pip, foreground, resumeOnStart, failed;
    private boolean hevc;
    private int bufferMode;
    private final LinkedHashSet<String> recent = new LinkedHashSet<>();

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        // Media3 exceptions can include signed manifest URLs; do not emit its internal logs.
        androidx.media3.common.util.Log.setLogLevel(androidx.media3.common.util.Log.LOG_LEVEL_OFF);
        prefs = getSharedPreferences("settings", MODE_PRIVATE);
        deviceId = prefs.getString("device", "");
        if (deviceId.isEmpty()) {
            deviceId = UUID.randomUUID().toString().replace("-", "");
            prefs.edit().putString("device", deviceId).apply();
        }
        bufferMode = Math.max(0, Math.min(2, prefs.getInt("buffer", 1)));
        hevc = prefs.getBoolean("hevc", false);
        thirdParty=prefs.getBoolean("thirdPartyEmotes",false);
        library=new ChannelLibrary(this);images=new RemoteImages();chatEmotes=new ChatEmotes(this,images);
        for (String item : prefs.getString("recent", "").split(",")) if (!item.isEmpty()) recent.add(item);
        account = new TwitchAccount(this);
        profile=new ChannelProfile(this,account,library,images,this::openChannel,this::openUrl,this::showAccount);
        buildUi();
        authTimer.post(validation);
        if (state != null) {
            chatOpen=state.getBoolean("chatOpen",false);audioOnly=state.getBoolean("audioOnly",false);audioButton.setText(audioOnly?"Video":"Audio");
            input.setText(state.getString("input", ""));
            String restored = state.getString("channel", "");
            if (!restored.isEmpty()&&!AudioPlaybackService.active)openChannel(restored);else if(!restored.isEmpty()){channel=restored;status.setText("Background audio · "+channel);}
            String tab=state.getString("screen","Discover");if(!tab.equals("Watch"))navigate(tab);
        } else if (!handleIntent(getIntent())) {
            input.setText(prefs.getString("lastChannel", ""));
            if(AudioPlaybackService.active&&!AudioPlaybackService.activeChannel.isEmpty()){channel=AudioPlaybackService.activeChannel;input.setText(channel);status.setText("Background audio · "+channel);details.setText("Tap Watch to return to video.");saveButton.setText(library.contains(channel)?"Saved ★":"Save ☆");}else navigate("Discover");
        }
    }

    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private LinearLayout column() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private LinearLayout row() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.HORIZONTAL); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    private TextView text(String value, int sp, int color) {
        TextView t = new TextView(this); t.setText(value); t.setTextSize(sp); t.setTextColor(color); return t;
    }
    private Button button(String label,Runnable action) { return Ui.button(this,label,action); }
    private void addAction(LinearLayout row, String label, Runnable action) { Ui.addSpaced(row,button(label,action),-2,-2,0,6); }

    private void buildUi() {
        root = column(); root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            if (pip || full) v.setPadding(0, 0, 0, 0);
            else v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        setContentView(root);

        header = column(); header.setPadding(dp(12), dp(6), dp(12), dp(6));
        LinearLayout titleRow = row();
        TextView title = text("Alternate Player NG", 18, INK); title.setTypeface(null, Typeface.BOLD); title.setMaxLines(1);
        titleRow.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        accountButton = button("Sign in", this::showAccount); Ui.addSpaced(titleRow,accountButton,-2,-2,0,6);
        titleRow.addView(button("Settings", this::showSettings));
        header.addView(titleRow);
        header.setBackgroundColor(Ui.BG);
        LinearLayout entry = row();
        input = new EditText(this);
        input.setSingleLine(true); input.setTextColor(INK); input.setHintTextColor(MUTED);
        input.setHint("Twitch channel or link"); input.setTextSize(15);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        input.setImeOptions(EditorInfo.IME_ACTION_GO);
        input.setOnEditorActionListener((t, id, event) -> { if (id == EditorInfo.IME_ACTION_GO) { openChannel(input.getText().toString()); return true; } return false; });
        entry.addView(input, new LinearLayout.LayoutParams(0, dp(52), 1));
        entry.addView(button("Watch", () -> openChannel(input.getText().toString())));
        watchHeader = column(); watchHeader.addView(entry);
        status = text("Enter a channel to watch live.", 15, ACCENT);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        details = text("", 12, MUTED);
        watchHeader.addView(status); watchHeader.addView(details);
        LinearLayout channelActions=row();channelActions.setPadding(0,dp(6),0,0);
        saveButton=button("Save ☆",this::toggleSaved);Ui.addSpaced(channelActions,saveButton,-2,-2,0,6);
        Ui.addSpaced(channelActions,button("Channel info",()->{if(hasChannel())profile.show(channel);}),-2,-2,0,6);
        channelActions.addView(button("Share",this::shareChannel));watchHeader.addView(channelActions);
        header.addView(watchHeader);
        root.addView(header, new LinearLayout.LayoutParams(-1, -2));

        content = new LinearLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        videoFrame = new FrameLayout(this); videoFrame.setBackgroundColor(Color.BLACK);
        playerView = new PlayerView(this);
        playerView.setShowNextButton(false); playerView.setShowPreviousButton(false);
        playerView.setShowFastForwardButton(false);
        playerView.setControllerShowTimeoutMs(3500);
        playerView.setKeepContentOnPlayerReset(false);
        videoFrame.addView(playerView, new FrameLayout.LayoutParams(-1, -1));
        expand = button("Full screen", this::toggleFull);
        expand.setBackgroundColor(0xcc232334); expand.setTextSize(12);
        FrameLayout.LayoutParams floatParams = new FrameLayout.LayoutParams(-2, dp(48), Gravity.TOP | Gravity.END);
        floatParams.setMargins(0, dp(6), dp(6), 0);
        videoFrame.addView(expand, floatParams);

        chatPanel = column(); chatPanel.setBackgroundColor(PANEL);
        LinearLayout chatHeader = row();
        TextView chatLabel = text("Twitch chat", 14, INK);
        chatLabel.setPadding(dp(12),0,0,0);
        chatHeader.addView(chatLabel,new LinearLayout.LayoutParams(0,-2,1));
        Ui.addSpaced(chatHeader,button("Account",this::showAccount),-2,-2,0,6);
        chatHeader.addView(button("Reconnect", () -> { disconnectChat(); reconnectAttempts=0; loadChat(); }));
        chatPanel.addView(chatHeader);
        chat = new WebView(this);
        WebSettings settings = chat.getSettings();
        settings.setJavaScriptEnabled(true); settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false); settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setJavaScriptCanOpenWindowsAutomatically(false); settings.setSupportMultipleWindows(false);
        CookieManager.getInstance().setAcceptCookie(false);
        CookieManager.getInstance().setAcceptThirdPartyCookies(chat, false);
        chat.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                if (!req.isForMainFrame()) return false;
                Uri uri = req.getUrl();
                return !("https".equals(uri.getScheme()) && "www.twitch.tv".equals(uri.getHost()) &&
                        uri.getPort() == -1 && uri.getUserInfo() == null &&
                        ("/popout/" + channel + "/chat").equals(uri.getPath()));
            }
        });
        chatPanel.addView(chat, new LinearLayout.LayoutParams(-1, 0, 1));
        nativeChat = column();
        chatStatus = text("Sign in to chat", 12, ACCENT); chatStatus.setPadding(dp(10),dp(4),dp(10),dp(4));
        nativeChat.addView(chatStatus);
        messageScroll = new ScrollView(this); messages = column();
        messages.setPadding(dp(10),0,dp(10),0);
        messageScroll.addView(messages); nativeChat.addView(messageScroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout composer = row(); chatInput = new EditText(this);
        chatInput.setSingleLine(true); chatInput.setHint("Send a message");chatInput.setTextColor(INK);
        chatInput.setTextSize(15);chatInput.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(450)});
        chatInput.setImeOptions(EditorInfo.IME_ACTION_SEND);
        chatInput.setOnEditorActionListener((v,id,event)->{if(id==EditorInfo.IME_ACTION_SEND){sendMessage();return true;}return false;});
        composer.addView(chatInput,new LinearLayout.LayoutParams(0,dp(52),1));
        sendChat=button("Send",this::sendMessage);sendChat.setEnabled(false);composer.addView(sendChat);
        nativeChat.addView(composer);chatPanel.addView(nativeChat,new LinearLayout.LayoutParams(-1,0,1));
        nativeChat.setVisibility(View.GONE);

        actions = new HorizontalScrollView(this);
        actions.setHorizontalScrollBarEnabled(false);
        LinearLayout tools = row();tools.setPadding(dp(8),dp(6),dp(8),dp(6));
        addAction(tools, "−15s", this::replay);
        addAction(tools, "Live", this::goLive);
        addAction(tools, "Quality", this::quality);
        chatButton = button("Chat", this::toggleChat); Ui.addSpaced(tools,chatButton,-2,-2,0,6);
        audioButton=button("Audio",this::toggleAudioOnly);Ui.addSpaced(tools,audioButton,-2,-2,0,6);
        addAction(tools, "PiP", this::enterPip);
        addAction(tools, "More", this::showPlayerMenu);
        actions.addView(tools);
        root.addView(actions, new LinearLayout.LayoutParams(-1, -2));
        browse = new BrowsePanel(this,account,library,images,this::openChannel,profile::show,this::showAccount);
        root.addView(browse.view, 1, new LinearLayout.LayoutParams(-1,0,1));
        browse.view.setVisibility(View.GONE);
        miniBar=row();miniBar.setPadding(dp(12),dp(6),dp(12),dp(6));miniBar.setBackgroundColor(Ui.PANEL);
        miniTitle=text("",14,INK);miniTitle.setMaxLines(2);miniBar.addView(miniTitle,new LinearLayout.LayoutParams(0,-2,1));
        miniPause=button("Pause",()->{if(player!=null){if(player.getPlayWhenReady())player.pause();else player.play();}});Ui.addSpaced(miniBar,miniPause,-2,-2,0,6);
        Ui.addSpaced(miniBar,button("Watch",()->navigate("Watch")),-2,-2,0,6);
        miniBar.addView(button("Stop",()->{++requestId;if(pending!=null)pending.cancel(true);releasePlayer();stopBackground();channel="";status.setText("Enter a channel to watch live.");details.setText("");updateMini();}));root.addView(miniBar);
        navigation = row(); navigation.setPadding(dp(6),dp(4),dp(6),dp(6));navigation.setBackgroundColor(PANEL);
        for(String name : new String[]{"Discover","Following","Saved","Watch"}) {
            Button nav=button(name,()->navigate(name)); nav.setTextSize(12);nav.setPadding(dp(4),0,dp(4),0);Ui.addSpaced(navigation,nav,0,dp(48),1,4);
        }
        root.addView(navigation);
        updateAccount(); layoutContent();
    }

    private void layoutContent() {
        content.removeAllViews();
        boolean landscape = getResources().getConfiguration().screenWidthDp>=680 || getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        boolean showChat = chatOpen && !full && !pip;
        content.setOrientation(landscape ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        if (!showChat) content.addView(videoFrame, new LinearLayout.LayoutParams(-1, -1));
        else if (landscape) {
            content.addView(videoFrame, new LinearLayout.LayoutParams(0, -1, 2));
            content.addView(chatPanel, new LinearLayout.LayoutParams(0, -1, 1));
        } else {
            content.addView(videoFrame, new LinearLayout.LayoutParams(-1, 0, 1));
            content.addView(chatPanel, new LinearLayout.LayoutParams(-1, 0, 1.3f));
        }
        header.setVisibility(full || pip ? View.GONE : View.VISIBLE);
        actions.setVisibility(full || pip ? View.GONE : View.VISIBLE);
        expand.setVisibility(pip ? View.GONE : View.VISIBLE);
        expand.setText(full ? "Exit full screen" : "Full screen");
        chatButton.setText(chatOpen ? "Hide chat" : "Chat");
        playerView.setUseController(!pip);
        boolean watching = screen.equals("Watch") || full || pip;
        navigation.setVisibility(full||pip?View.GONE:View.VISIBLE);
        content.setVisibility(watching?View.VISIBLE:View.GONE);
        actions.setVisibility(watching&&!full&&!pip?View.VISIBLE:View.GONE);
        browse.view.setVisibility(watching?View.GONE:View.VISIBLE);
        watchHeader.setVisibility(watching?View.VISIBLE:View.GONE);
        for(int i=0;i<navigation.getChildCount();i++){Button b=(Button)navigation.getChildAt(i);boolean active=b.getText().toString().equals(screen);b.setTextColor(active?ACCENT:MUTED);b.setBackground(Ui.ripple(this,active?Ui.RAISED:Ui.PANEL,10));}
        if (showChat && watching) { chat.onResume(); loadChat(); } else { chat.onPause(); disconnectChat(); }
        updateMini();root.requestApplyInsets();
    }

    private boolean handleIntent(Intent intent) {
        String audio=intent.getStringExtra("resume_audio");if(audio!=null){openChannel(audio);return true;}
        String value = Intent.ACTION_VIEW.equals(intent.getAction()) ? intent.getDataString() :
                Intent.ACTION_SEND.equals(intent.getAction()) ? intent.getStringExtra(Intent.EXTRA_TEXT) : null;
        if (value == null) return false;
        openChannel(value);
        return true;
    }
    @Override protected void onNewIntent(Intent intent) { super.onNewIntent(intent); setIntent(intent); handleIntent(intent); }
    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("input", input.getText().toString());out.putString("channel",channel);out.putString("screen",screen);out.putBoolean("chatOpen",chatOpen);out.putBoolean("audioOnly",audioOnly);
    }
    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config); layoutContent();browse.reflow();
    }

    private void openChannel(String raw) {
        final String next;
        try { next = ChannelInput.parse(raw); }
        catch (IllegalArgumentException ex) { status.setText(ex.getMessage()); Toast.makeText(this,ex.getMessage(),Toast.LENGTH_LONG).show();return; }
        input.setText(next);
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(input.getWindowToken(), 0);
        input.clearFocus();
        stopBackground();disconnectChat();chatEmotes.reset();messages.removeAllViews();channel=next;reconnectAttempts=0;
        saveButton.setText(library.contains(channel)?"Saved ★":"Save ☆");
        chatChannel = "";
        screen="Watch"; layoutContent();
        remember(next);
        if (chatOpen) loadChat();
        startPlayback();
    }
    private void remember(String next) {
        recent.remove(next); LinkedHashSet<String> ordered = new LinkedHashSet<>(); ordered.add(next); ordered.addAll(recent);
        recent.clear();
        for (String item : ordered) { if (recent.size() == 12) break; recent.add(item); }
        prefs.edit().putString("lastChannel", next).putString("recent", String.join(",", recent)).apply();
    }
    private void startPlayback() {
        int id = ++requestId;
        if (pending != null) pending.cancel(true);
        stopBackground();releasePlayer();resolvedUri=null;
        resumeOnStart = false; failed = false;
        status.setText("Connecting to " + channel + "…"); details.setText("Anonymous playback");
        String current = channel; boolean useHevc = hevc;
        pending = resolver.submit(() -> {
            try {
                Uri uri = TwitchStream.resolve(current, deviceId, useHevc);
                runOnUiThread(() -> { if (id == requestId && !isDestroyed()) { play(uri); } });
            } catch (Exception ex) {
                String message = ex instanceof TwitchStream.StreamException ? ex.getMessage() :
                        "Could not connect to Twitch. Check the connection and retry.";
                runOnUiThread(() -> {
                    if (id != requestId || isDestroyed()) return;
                    failed = true; status.setText(message);
                    details.setText("Retry or open the channel in Twitch.");
                });
            }
        });
    }

    private void play(Uri uri) {
        resolvedUri=uri;
        int[][] buffers = {{5000, 15000, 1000, 2000}, {15000, 50000, 1500, 3000}, {30000, 60000, 2500, 5000}};
        int[] b = buffers[bufferMode];
        DefaultLoadControl loadControl = new DefaultLoadControl.Builder()
                .setBufferDurationsMs(b[0], b[1], b[2], b[3]).build();
        player = new ExoPlayer.Builder(this).setLoadControl(loadControl).build();
        player.setAudioAttributes(AudioAttributes.DEFAULT, true);
        player.setHandleAudioBecomingNoisy(true);
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO,audioOnly).build());
        playerView.setPlayer(player);
        player.addListener(new Player.Listener() {
            @Override public void onPlaybackStateChanged(int state) { updateStatus(); }
            @Override public void onIsPlayingChanged(boolean isPlaying) { updateStatus(); }
            @Override public void onTracksChanged(Tracks tracks) { updateStatus(); }
            @Override public void onPlayerError(PlaybackException error) {
                failed = true;
                status.setText("Playback failed • " + error.getErrorCodeName());
                details.setText("Retry, disable HEVC in Settings, or open in Twitch.");
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            }
        });
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setUserAgent("AlternatePlayerNG-Android/0.3")
                .setConnectTimeoutMs(15000).setReadTimeoutMs(15000);
        MediaItem item = new MediaItem.Builder().setUri(uri).setMimeType(MimeTypes.APPLICATION_M3U8)
                .setLiveConfiguration(new MediaItem.LiveConfiguration.Builder()
                        .setTargetOffsetMs(new long[]{4000, 8000, 15000}[bufferMode]).build()).build();
        player.setMediaSource(new HlsMediaSource.Factory(http).createMediaSource(item));
        player.prepare();
        if (foreground || pip) player.play(); else resumeOnStart = true;updateMini();
    }
    private void updateStatus() {
        if (player == null || failed) return;
        String display;
        switch (player.getPlaybackState()) {
            case Player.STATE_BUFFERING: display = "Buffering"; break;
            case Player.STATE_READY: display = player.isPlaying() ? "Playing" : "Paused"; break;
            case Player.STATE_ENDED: display = "Stream ended"; break;
            default: display = "Preparing";
        }
        status.setText(display + "  •  " + channel);
        Format format = player.getVideoFormat();
        details.setText((audioOnly?"Audio mode":format == null ? "Adaptive quality" : format.height + "p" +
                (format.frameRate > 0 ? " · " + Math.round(format.frameRate) + " fps" : "")) +
                "  ·  " + BUFFER_LABELS[bufferMode]);
        if (player.isPlaying()&&screen.equals("Watch")&&!audioOnly) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        updateMini();
    }
    private void releasePlayer() {
        if (player != null) { playerView.setPlayer(null); player.release(); player = null; }
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    private boolean hasChannel() {
        if (!channel.isEmpty()) return true;
        Toast.makeText(this, "Open a channel first", Toast.LENGTH_SHORT).show(); return false;
    }
    private void retry() { if (hasChannel()) startPlayback(); }
    private void replay() {
        if (player == null || !player.isCurrentMediaItemSeekable()) {
            Toast.makeText(this, "Replay is not available for this stream", Toast.LENGTH_SHORT).show(); return;
        }
        player.seekTo(Math.max(0, player.getCurrentPosition() - 15000));
    }
    private void goLive() {
        if (player != null) { player.seekToDefaultPosition(); player.play(); }
    }
    private void quality() {
        if (audioOnly){Toast.makeText(this,"Disable audio mode to select video quality",Toast.LENGTH_SHORT).show();return;}
        if (player == null || player.getCurrentTracks().isEmpty()) { Toast.makeText(this, "Quality is available after loading a stream", Toast.LENGTH_SHORT).show(); return; }
        ArrayList<String> labels = new ArrayList<>();
        ArrayList<TrackSelectionOverride> overrides = new ArrayList<>();
        labels.add("Auto (adaptive)"); overrides.add(null);
        int selected = 0;
        for (Tracks.Group group : player.getCurrentTracks().getGroups()) {
            if (group.getType() != C.TRACK_TYPE_VIDEO) continue;
            for (int i = 0; i < group.length; i++) {
                if (!group.isTrackSupported(i)) continue;
                Format f = group.getTrackFormat(i);
                String label = (f.height > 0 ? f.height + "p" : "Video") +
                        (f.frameRate > 0 ? " " + Math.round(f.frameRate) + "fps" : "") +
                        (f.bitrate > 0 ? String.format(Locale.US, " · %.1f Mbps", f.bitrate / 1000000.0) : "") +
                        (f.codecs == null ? "" : " · " + f.codecs);
                TrackSelectionOverride override = new TrackSelectionOverride(group.getMediaTrackGroup(), i);
                labels.add(label); overrides.add(override);
                if (override.equals(player.getTrackSelectionParameters().overrides.get(group.getMediaTrackGroup()))) selected = labels.size() - 1;
            }
        }
        ExoPlayer current = player;
        new AlertDialog.Builder(this).setTitle("Video quality")
                .setSingleChoiceItems(labels.toArray(new String[0]), selected, (dialog, index) -> {
                    if (player == current) {
                        var builder = current.getTrackSelectionParameters().buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO);
                        if (overrides.get(index) != null) builder.addOverride(overrides.get(index));
                        current.setTrackSelectionParameters(builder.build());
                    }
                    dialog.dismiss();
                }).setNegativeButton("Cancel", null).show();
    }

    private void toggleChat() {
        if (!hasChannel()) return;
        chatOpen = !chatOpen; reconnectAttempts=0; layoutContent();
    }
    private void loadChat() {
        if (channel.isEmpty()) return;
        TwitchAccount.Session session=account.current();
        nativeChat.setVisibility(session==null?View.GONE:View.VISIBLE);
        chat.setVisibility(session==null?View.VISIBLE:View.GONE);
        if(session==null) {
            disconnectChat();
            if(!channel.equals(chatChannel)){chatChannel=channel;chat.loadUrl("https://www.twitch.tv/popout/"+channel+"/chat?no-mobile-redirect=true");}
            return;
        }
        if(irc!=null)return;
        chat.stopLoading();chat.loadUrl("about:blank");chatChannel="";
        chatStatus.setText("Connecting as "+session.login+"…");sendChat.setEnabled(false);chatSendBusy=false;
        final TwitchChat[] reference=new TwitchChat[1];
        reference[0]=new TwitchChat(session,channel,new TwitchChat.Listener(){
            public void status(String s,boolean ready){runOnUiThread(()->{
                if(irc!=reference[0]||isDestroyed())return;chatStatus.setText(s);sendChat.setEnabled(ready&&!chatSendBusy);
                if(ready){reconnectAttempts=0;return;}
                irc=null;chatSendBusy=false;
                if(reconnectAttempts==1&&account.current()!=null)authWorker.execute(()->{try{account.validate();}catch(Exception ignored){}});
                if(foreground&&chatOpen&&screen.equals("Watch")&&!full&&!pip&&reconnectAttempts<6){
                    int delay=Math.min(60,2<<reconnectAttempts++);chatStatus.setText("Reconnecting in "+delay+"s…");
                    authTimer.removeCallbacks(reconnect);authTimer.postDelayed(reconnect,delay*1000L);
                }
            });}
            public void message(ChatMessage message){runOnUiThread(()->{
                if(irc!=reference[0]||isDestroyed())return;
                boolean nearBottom=messageScroll.getScrollY()+messageScroll.getHeight()>=messages.getHeight()-dp(48);
                TextView line=text("",14,INK);line.setPadding(0,dp(4),0,dp(4));
                messages.addView(line);chatEmotes.render(line,message,thirdParty);
                if(messages.getChildCount()>180)messages.removeViewAt(0);
                if(nearBottom)messageScroll.post(()->messageScroll.fullScroll(View.FOCUS_DOWN));
            });}
        });
        irc=reference[0];irc.start();
    }
    private void reconnectChatIfVisible(){if(foreground&&chatOpen&&screen.equals("Watch")&&!full&&!pip&&!isDestroyed()&&account.current()!=null)loadChat();}
    private void disconnectChat(){authTimer.removeCallbacks(reconnect);if(irc!=null){irc.close();irc=null;}chatSendBusy=false;if(sendChat!=null)sendChat.setEnabled(false);}
    private void sendMessage(){
        TwitchChat current=irc;String value=chatInput.getText().toString();
        if(current==null||value.trim().isEmpty()||chatSendBusy)return;
        chatSendBusy=true;sendChat.setEnabled(false);
        chatSender.execute(()->{boolean ok=current.send(value);runOnUiThread(()->{if(isDestroyed()||irc!=current)return;chatSendBusy=false;if(ok&&chatInput.getText().toString().equals(value))chatInput.setText("");else if(!ok)Toast.makeText(this,"Message not sent. Wait a moment or reconnect.",Toast.LENGTH_SHORT).show();sendChat.setEnabled(current.ready());});});
    }
    private void navigate(String name){
        if(!java.util.Arrays.asList("Discover","Following","Saved","Watch").contains(name))name="Discover";
        screen=name;layoutContent();if(player!=null)updateStatus();if(!name.equals("Watch"))browse.show(name);
    }
    private void updateAccount(){
        TwitchAccount.Session s=account.current(); accountButton.setText(s==null?"Sign in":"Account");
    }
    private void showAccount(){
        TwitchAccount.Session s=account.current();
        if(s!=null){new AlertDialog.Builder(this).setTitle("Twitch account").setMessage("Signed in as "+s.login+"\nFollowed channels and chat use your Twitch account. Playback remains anonymous.")
            .setPositiveButton("Sign out",(d,w)->{authGeneration++;account.clear();disconnectChat();messages.removeAllViews();chatEmotes.reset();updateAccount();if(!screen.equals("Watch"))browse.refresh();else if(chatOpen)loadChat();authWorker.execute(()->{try{account.revoke(s);}catch(Exception ignored){}});})
            .setNegativeButton("Close",null).show();return;}
        if(loginPending){Toast.makeText(this,"Authorization already in progress",Toast.LENGTH_SHORT).show();return;}
        if(TwitchAccount.validClient(account.clientId())){new AlertDialog.Builder(this).setTitle("Connect Twitch").setMessage("Authorize this app in Twitch. Your password never enters Alternate Player NG.").setPositiveButton("Continue",(d,w)->beginLogin(account.clientId())).setNeutralButton("Change Client ID",(d,w)->showClientSetup()).setNegativeButton("Cancel",null).show();return;}
        showClientSetup();
    }
    private void showClientSetup(){
        EditText id=new EditText(this);id.setSingleLine(true);id.setText(account.clientId());id.setHint("Public Twitch Client ID");
        new AlertDialog.Builder(this).setTitle("Sign in to Twitch").setMessage("Enter this app’s public Twitch Client ID. Create a Public client in the Twitch Developer Console. Never enter a client secret or password here.")
            .setView(id).setNeutralButton("Developer console",(d,w)->openUrl("https://dev.twitch.tv/console/apps"))
            .setNegativeButton("Cancel",null).setPositiveButton("Continue",(d,w)->{
                String client=id.getText().toString().trim();if(!TwitchAccount.validClient(client)){Toast.makeText(this,"Invalid public Client ID",Toast.LENGTH_LONG).show();return;}
                account.setClient(client);beginLogin(client);
            }).show();
    }
    private void beginLogin(String client){
        final int request=++authGeneration;loginPending=true;
        loginDialog=new AlertDialog.Builder(this).setTitle("Twitch authorization").setMessage("Requesting a device code…").setNegativeButton("Cancel",(d,w)->cancelLogin()).setPositiveButton("Open Twitch",null).create();
        loginDialog.setOnCancelListener(d->cancelLogin());loginDialog.show();loginDialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        authWorker.execute(()->{try{
            org.json.JSONObject device=account.begin(client);
            String code=device.getString("user_code"), secret=device.getString("device_code");
            String uri=device.getString("verification_uri");Uri verified=Uri.parse(uri);
            if(!"https".equals(verified.getScheme())||!("www.twitch.tv".equals(verified.getHost())||"twitch.tv".equals(verified.getHost()))||verified.getPort()!=-1||verified.getUserInfo()!=null)throw new java.io.IOException("Unexpected authorization address");
            int interval=Math.max(5,device.optInt("interval",5));
            long expires=android.os.SystemClock.elapsedRealtime()+Math.min(1800,device.getInt("expires_in"))*1000L;
            runOnUiThread(()->{
                if(request!=authGeneration||isDestroyed())return;
                loginDialog.setMessage("Code: "+code+"\nAuthorize in your browser, then return to the app. Waiting for Twitch…");
                loginDialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                loginDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->openUrl(uri));
                openUrl(uri);
            });
            while(request==authGeneration&&android.os.SystemClock.elapsedRealtime()<expires){
                Thread.sleep(interval*1000L);if(request!=authGeneration)return;
                try{
                    org.json.JSONObject token=account.poll(client,secret);
                    if(request!=authGeneration)return;
                    account.authorize(client,token);
                    if(request!=authGeneration){account.clear();return;}
                    runOnUiThread(()->{if(request!=authGeneration||isDestroyed())return;loginPending=false;loginDialog.dismiss();updateAccount();disconnectChat();if(screen.equals("Watch")&&chatOpen)loadChat();else navigate("Following");});return;
                }catch(TwitchAccount.Failure e){if("authorization_pending".equals(e.reason))continue;if("slow_down".equals(e.reason)){interval+=5;continue;}throw e;}
            }
            throw new java.io.IOException("Authorization expired");
        }catch(Exception e){runOnUiThread(()->{if(request!=authGeneration||isDestroyed())return;loginPending=false;loginDialog.dismiss();new AlertDialog.Builder(this).setTitle("Sign-in incomplete").setMessage("Twitch authorization failed, was denied, or expired. Check your public Client ID and retry.").setPositiveButton("OK",null).show();});}});
    }
    private void cancelLogin(){authGeneration++;loginPending=false;}
    private void openChatBrowser() { if (hasChannel()) openUrl("https://www.twitch.tv/popout/" + channel + "/chat"); }
    private void openTwitch() {
        if (!hasChannel()) return;
        openUrl("https://www.twitch.tv/" + channel);
    }
    private void openUrl(String address) {
        Uri url=Uri.parse(address);if(!"https".equals(url.getScheme())||url.getUserInfo()!=null)return;
        Intent target = new Intent(Intent.ACTION_VIEW,url);
        Intent chooser = Intent.createChooser(target, "Open with")
                .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, new ComponentName[]{new ComponentName(this, MainActivity.class)});
        try { startActivity(chooser); } catch (Exception ex) { Toast.makeText(this, "No browser available", Toast.LENGTH_SHORT).show(); }
    }
    private void shareChannel() {
        if (!hasChannel()) return;
        startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, "https://www.twitch.tv/" + channel), "Share channel"));
    }
    private void showRecent() {
        if (recent.isEmpty()) { Toast.makeText(this, "No recent channels", Toast.LENGTH_SHORT).show(); return; }
        String[] channels = recent.toArray(new String[0]);
        new AlertDialog.Builder(this).setTitle("Recent channels").setItems(channels, (dialog, i) -> openChannel(channels[i]))
                .setNeutralButton("Clear", (d,w) -> { recent.clear(); prefs.edit().remove("recent").remove("lastChannel").apply(); })
                .setNegativeButton("Cancel", null).show();
    }
    private void showSettings() {
        String[] options={"Buffer: "+BUFFER_LABELS[bufferMode],"Request HEVC: "+(hevc?"On":"Off"),
            "Third-party chat emotes: "+(thirdParty?"On":"Off"),"Twitch Client ID","Clear recent history","About, privacy & license"};
        new AlertDialog.Builder(this).setTitle("Settings").setItems(options,(dialog,i)->{
            if(i==0)new AlertDialog.Builder(this).setTitle("Buffer profile").setSingleChoiceItems(BUFFER_LABELS,bufferMode,(d,index)->{bufferMode=index;prefs.edit().putInt("buffer",index).apply();d.dismiss();if(player!=null)startPlayback();}).setNegativeButton("Cancel",null).show();
            else if(i==1){hevc=!hevc;prefs.edit().putBoolean("hevc",hevc).apply();if(player!=null)startPlayback();}
            else if(i==2){if(thirdParty){thirdParty=false;prefs.edit().putBoolean("thirdPartyEmotes",false).apply();chatEmotes.reset();}
                else new AlertDialog.Builder(this).setTitle("External emotes").setMessage("Load static emotes from BetterTTV, FrankerFaceZ and 7TV. Their servers receive your IP address and the public Twitch channel ID, but not your Twitch credentials.").setPositiveButton("Enable",(d,w)->{thirdParty=true;prefs.edit().putBoolean("thirdPartyEmotes",true).apply();}).setNegativeButton("Cancel",null).show();}
            else if(i==3){if(account.current()!=null)Toast.makeText(this,"Sign out before changing the Client ID",Toast.LENGTH_LONG).show();else showClientSetup();}
            else if(i==4)new AlertDialog.Builder(this).setTitle("Clear recent channels?").setPositiveButton("Clear",(d,w)->{recent.clear();prefs.edit().remove("recent").remove("lastChannel").apply();if(!screen.equals("Watch"))browse.refresh();}).setNegativeButton("Cancel",null).show();
            else showAbout();
        }).setNegativeButton("Close",null).show();
    }
    private void toggleSaved(){
        if(!hasChannel())return;library.toggle(channel);saveButton.setText(library.contains(channel)?"Saved ★":"Save ☆");
    }
    private void updateMini(){
        if(miniBar==null)return;boolean visible=!screen.equals("Watch")&&!full&&!pip&&player!=null;
        miniBar.setVisibility(visible?View.VISIBLE:View.GONE);
        if(visible){miniTitle.setText(channel+"  ·  "+(player.getPlayWhenReady()?"Playing":"Paused"));miniPause.setText(player.getPlayWhenReady()?"Pause":"Play");}
    }
    private void toggleAudioOnly(){
        if(player==null){Toast.makeText(this,"Open a live stream first",Toast.LENGTH_SHORT).show();return;}
        audioOnly=!audioOnly;audioButton.setText(audioOnly?"Video":"Audio");player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO,audioOnly).build());updateStatus();
    }
    private void showPlayerMenu(){
        String[] labels={"Background listening","Retry stream","Recent channels","Share channel","Open Twitch","Playback settings"};
        new AlertDialog.Builder(this).setTitle("Player controls").setItems(labels,(d,i)->{switch(i){case 0:backgroundAudio();break;case 1:retry();break;case 2:showRecent();break;case 3:shareChannel();break;case 4:openTwitch();break;default:showSettings();}}).setNegativeButton("Close",null).show();
    }
    private void backgroundAudio(){
        if(player==null||resolvedUri==null||channel.isEmpty()){Toast.makeText(this,"Open a live stream first",Toast.LENGTH_SHORT).show();return;}
        new AlertDialog.Builder(this).setTitle("Listen in background").setMessage("Switch to audio-only playback with an Android media notification. Tap the notification to return to video.")
            .setPositiveButton("Start",(d,w)->{
                try {Intent intent=new Intent(this,AudioPlaybackService.class).setAction(AudioPlaybackService.START).setData(resolvedUri).putExtra("channel",channel);
                    startForegroundService(intent);backgroundHandOff=true;releasePlayer();status.setText("Background audio · "+channel);details.setText("Tap Watch or the media notification to return to video.");
                    input.setText(channel);updateMini();
                }catch(Exception e){Toast.makeText(this,"Background audio unavailable",Toast.LENGTH_LONG).show();}
            }).setNegativeButton("Cancel",null).show();
    }
    private void stopBackground(){if(backgroundHandOff||AudioPlaybackService.active){stopService(new Intent(this,AudioPlaybackService.class));backgroundHandOff=false;}}
    private void showAbout() {
        String license;
        try (InputStream in = getAssets().open("LICENSE"); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096]; int n; while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            license = new String(out.toByteArray(), StandardCharsets.UTF_8);
            for (String name : new String[]{"THIRD_PARTY_NOTICES", "Apache-2.0.txt"}) {
                try (InputStream additional = getAssets().open(name)) {
                    ByteArrayOutputStream data = new ByteArrayOutputStream();
                    while ((n = additional.read(buf)) != -1) data.write(buf, 0, n);
                    license += "\n\n" + new String(data.toByteArray(), StandardCharsets.UTF_8);
                }
            }
        } catch (Exception ex) { license = "BSD 3-Clause; see the repository LICENSE."; }
        new AlertDialog.Builder(this).setTitle("Alternate Player NG • 0.3 alpha")
                .setMessage("Independent community player, not affiliated with Twitch.\n\n" +
                    "Anonymous playback sends the channel, a locally generated device ID, and network information to Twitch. " +
                    "Saved and recent channels and playback settings stay on this device. No app analytics or crash uploads. Optional account tokens are encrypted on this device. " +
                    "Signed-in chat connects directly to Twitch; guest chat loads Twitch web content. Optional external emotes contact third-party services without account credentials. Playback is subject to Twitch access restrictions.\n\n" + license)
                .setNeutralButton("Repository", (d,w) -> openUrl("https://github.com/mr1n-ng/alternate-player-ng"))
                .setPositiveButton("Close", null).show();
    }

    private void toggleFull() {
        full = !full;
        int flags = full ? View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN |
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN |
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION : 0;
        getWindow().getDecorView().setSystemUiVisibility(flags); layoutContent();
    }
    private void enterPip() {
        if (audioOnly||player == null || !getPackageManager().hasSystemFeature("android.software.picture_in_picture")) {
            Toast.makeText(this, "Picture-in-picture is unavailable", Toast.LENGTH_SHORT).show(); return;
        }
        try { enterPictureInPictureMode(new PictureInPictureParams.Builder().setAspectRatio(new Rational(16, 9)).build()); }
        catch (IllegalStateException ex) { Toast.makeText(this, "Picture-in-picture is unavailable", Toast.LENGTH_SHORT).show(); }
    }
    @Override public void onPictureInPictureModeChanged(boolean inPip, Configuration config) {
        super.onPictureInPictureModeChanged(inPip, config); pip = inPip; layoutContent();
    }
    @Override public void onBackPressed() {
        if (full) toggleFull(); else if (!screen.equals("Watch")) navigate("Watch"); else if (chatOpen) toggleChat(); else super.onBackPressed();
    }
    @Override protected void onStart() {
        super.onStart(); foreground = true; reconnectAttempts=0;if(chatOpen&&screen.equals("Watch")){chat.onResume();loadChat();}
        if (resumeOnStart && player != null) { player.play(); resumeOnStart = false; }
    }
    @Override protected void onStop() {
        foreground = false; disconnectChat();chat.onPause();
        if (player != null && !isInPictureInPictureMode()) {
            resumeOnStart = player.getPlayWhenReady(); player.pause();
        }
        super.onStop();
    }
    @Override protected void onDestroy() {
        authGeneration++;if(loginDialog!=null&&loginDialog.isShowing())loginDialog.dismiss();authTimer.removeCallbacksAndMessages(null);authWorker.shutdownNow();chatSender.shutdownNow();disconnectChat();browse.close();profile.close();chatEmotes.close();images.close();
        ++requestId; if (pending != null) pending.cancel(true); resolver.shutdownNow();
        releasePlayer();
        chatPanel.removeView(chat); chat.stopLoading(); chat.destroy();
        super.onDestroy();
    }
}
