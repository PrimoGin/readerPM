package com.sonhoang.pikpakreader;

import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.PlayerView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Built-in ExoPlayer: light and smooth; external subtitles (srt/vtt/ass), resume position. */
@OptIn(markerClass = UnstableApi.class)
public class PlayerActivity extends AppCompatActivity {

    private ExoPlayer player;
    private PlayerView view;
    private String url, fallback, fileId, movieKey;
    private ArrayList<String> subUrls, subNames;
    private boolean triedFallback = false;
    private long resumeAt = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // players and the picture viewer stay dark in the light theme too
        getDelegate().setLocalNightMode(androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES);
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        view = new PlayerView(this);
        view.setBackgroundColor(0xFF000000);
        view.setShowSubtitleButton(true);
        android.widget.FrameLayout root = new android.widget.FrameLayout(this);
        // brightness / volume drags and the speed ring
        PlayerGestures gestures = new PlayerGestures(this, () -> player, view);
        gestures.addView(view, 0, new android.widget.FrameLayout.LayoutParams(-1, -1));
        root.addView(gestures, new android.widget.FrameLayout.LayoutParams(-1, -1));
        if (getIntent().getBooleanExtra("web", false)) {
            // "Link" for videos coming from the browser: copy the stream or open it in another player
            android.widget.TextView link = new android.widget.TextView(this);
            link.setText("🔗 Link");
            link.setTextColor(0xFFFFFFFF);
            link.setTextSize(14);
            link.setBackgroundResource(R.drawable.bg_badge_dark);
            int p = Math.round(10 * getResources().getDisplayMetrics().density);
            link.setPadding(p + p / 2, p, p + p / 2, p);
            android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(-2, -2,
                    android.view.Gravity.TOP | android.view.Gravity.END);
            lp.setMargins(p, p * 2, p * 2, p);
            root.addView(link, lp);
            link.setOnClickListener(v -> {
                if (player != null) player.pause();
                PlayerLauncher.linkMenu(this, url, getIntent().getStringExtra("name"),
                        getIntent().getStringExtra("referer"), getIntent().getStringExtra("ua"),
                        getIntent().getStringExtra("cookie"));
            });
            linkView = link;
        }
        // #347: keep watching in a small window over the rest of the app
        android.widget.ImageView mini = new android.widget.ImageView(this);
        mini.setImageResource(R.drawable.ic_pip);
        mini.setImageTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
        mini.setBackgroundResource(R.drawable.bg_badge_dark);
        int mp = Math.round(10 * getResources().getDisplayMetrics().density);
        mini.setPadding(mp, mp, mp, mp);
        mini.setContentDescription("Thu nhỏ, xem tiếp trong app");
        android.widget.FrameLayout.LayoutParams ml = new android.widget.FrameLayout.LayoutParams(mp * 4, mp * 4,
                android.view.Gravity.TOP | android.view.Gravity.START);
        ml.setMargins(mp * 2, mp * 2, mp, mp);
        root.addView(mini, ml);
        mini.setOnClickListener(v -> {
            long pos = player != null ? player.getCurrentPosition() : resumeAt;
            MiniPlayer.start(this, new android.content.Intent(getIntent()).putExtra("url", url), pos);
            finish();
            overridePendingTransition(0, 0);
        });
        View speed = gestures.speedButton();
        android.widget.FrameLayout.LayoutParams sl = new android.widget.FrameLayout.LayoutParams(-2, mp * 4,
                android.view.Gravity.TOP | android.view.Gravity.START);
        sl.setMargins(mp * 7, mp * 2, mp, mp);
        speed.setPadding(mp, 0, mp, 0);
        root.addView(speed, sl);
        final View linkRef = linkView;
        view.setControllerVisibilityListener((PlayerView.ControllerVisibilityListener) vis -> {
            mini.setVisibility(vis);
            speed.setVisibility(vis);
            if (linkRef != null) linkRef.setVisibility(vis);
        });
        setContentView(root);
        pipReceiver = Pip.listen(this, () -> {
            if (player == null) return;
            if (player.isPlaying()) player.pause(); else player.play();
        });

        url = getIntent().getStringExtra("url");
        fallback = getIntent().getStringExtra("fallback");
        fileId = getIntent().getStringExtra("fileId");
        movieKey = getIntent().getStringExtra("movieKey");
        subUrls = getIntent().getStringArrayListExtra("subUrls");
        subNames = getIntent().getStringArrayListExtra("subNames");
        resumeAt = getIntent().getLongExtra("resume", 0);
        if (savedInstanceState != null) {
            resumeAt = savedInstanceState.getLong("pos", resumeAt);
            url = savedInstanceState.getString("url", url);
            triedFallback = savedInstanceState.getBoolean("fb", false);
        }
        String name = getIntent().getStringExtra("name");
        if (name != null) Toast.makeText(this, name, Toast.LENGTH_SHORT).show();
        hideBars();
    }

    private void hideBars() {
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        WindowInsetsControllerCompat c = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        c.hide(WindowInsetsCompat.Type.systemBars());
        c.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
    }

    private void start() {
        if (player != null || url == null) return;
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setUserAgent(PikPakApi.USER_AGENT)
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(20000)
                .setReadTimeoutMs(30000);
        String ua = getIntent().getStringExtra("ua");
        if (ua != null && !ua.isEmpty()) http.setUserAgent(ua);
        java.util.Map<String, String> hdr = new java.util.HashMap<>();
        String ref = getIntent().getStringExtra("referer");
        if (ref != null && !ref.isEmpty()) {
            hdr.put("Referer", ref);
            Uri r = Uri.parse(ref);
            if (r.getScheme() != null && r.getHost() != null) hdr.put("Origin", r.getScheme() + "://" + r.getHost());
        }
        String ck = getIntent().getStringExtra("cookie");
        if (ck != null && !ck.isEmpty()) hdr.put("Cookie", ck);
        if (!hdr.isEmpty()) http.setDefaultRequestProperties(hdr);
        // PikPak files go through the on-phone cache (keyed by file id); web streams don't
        androidx.media3.datasource.DataSource.Factory source = null;
        if (fileId != null && !url.startsWith("file:") && !getIntent().getBooleanExtra("noCache", false))
            source = MediaCache.factory(this, http);
        if (source == null) source = new androidx.media3.datasource.DefaultDataSource.Factory(this, http);
        player = new ExoPlayer.Builder(this)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(this).setDataSourceFactory(source))
                .setLoadControl(loadControl())
                .setSeekBackIncrementMs(10_000)
                .setSeekForwardIncrementMs(10_000)
                .build();
        view.setPlayer(player);
        player.addListener(new Player.Listener() {
            @Override
            public void onIsPlayingChanged(boolean playing) {
                int[] s = videoSize();
                Pip.update(PlayerActivity.this, playing, s[0], s[1]);
            }

            @Override
            public void onPlayerError(@NonNull PlaybackException error) {
                if (!triedFallback && fallback != null && !fallback.isEmpty() && !fallback.equals(url)) {
                    triedFallback = true;
                    resumeAt = player.getCurrentPosition();
                    url = fallback;
                    release();
                    start();
                    return;
                }
                Toast.makeText(PlayerActivity.this,
                        "ExoPlayer không phát được (" + error.getErrorCodeName()
                                + ").\nThử \"Phát bằng…\" → VLC.",
                        Toast.LENGTH_LONG).show();
            }
        });

        MediaItem.Builder item = new MediaItem.Builder().setUri(Uri.parse(url));
        // cache key: original file = file id (same as "Tải tạm"); PikPak's transcoded stream gets its own key
        if (fileId != null) {
            String orig = getIntent().getStringExtra("orig");
            item.setCustomCacheKey(url.equals(orig) ? fileId : fileId + "#m");
        }
        if (url.contains(".m3u8")) item.setMimeType(MimeTypes.APPLICATION_M3U8);
        else if (url.contains(".mpd")) item.setMimeType(MimeTypes.APPLICATION_MPD);
        if (subUrls != null && !subUrls.isEmpty()) {
            List<MediaItem.SubtitleConfiguration> subs = new ArrayList<>();
            for (int i = 0; i < subUrls.size(); i++) {
                String n = subNames != null && i < subNames.size() ? subNames.get(i) : "Phụ đề " + (i + 1);
                subs.add(new MediaItem.SubtitleConfiguration.Builder(Uri.parse(subUrls.get(i)))
                        .setMimeType(subtitleMime(n))
                        .setLabel(n)
                        .setSelectionFlags(i == 0 ? C.SELECTION_FLAG_DEFAULT : 0)
                        .build());
            }
            item.setSubtitleConfigurations(subs);
        }
        player.setMediaItem(item.build());
        if (resumeAt > 0) player.seekTo(resumeAt);
        player.setPlayWhenReady(true);
        player.prepare();
    }

    /** Bigger read-ahead so short signal drops don't stop playback. */
    private androidx.media3.exoplayer.LoadControl loadControl() {
        int ahead = Prefs.bufferSeconds(this) * 1000;
        int bytes = Prefs.bufferBytes(this);
        androidx.media3.exoplayer.DefaultLoadControl.Builder b = new androidx.media3.exoplayer.DefaultLoadControl.Builder()
                .setBufferDurationsMs(Math.min(ahead, Math.max(15_000, ahead / 2)), ahead, 2_500, 5_000)
                .setBackBuffer(Math.min(ahead / 2, 120_000), true);   // keep some already-played video for quick rewinds
        if (bytes > 0) b.setTargetBufferBytes(bytes).setPrioritizeTimeOverSizeThresholds(false);
        return b.build();
    }

    static String subtitleMime(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        if (n.endsWith(".vtt")) return MimeTypes.TEXT_VTT;
        if (n.endsWith(".ass") || n.endsWith(".ssa")) return MimeTypes.TEXT_SSA;
        return MimeTypes.APPLICATION_SUBRIP;
    }

    private void release() {
        if (player != null) {
            resumeAt = player.getCurrentPosition();
            if (fileId != null) Prefs.saveResume(this, fileId, movieKey, resumeAt, player.getDuration());
            view.setPlayer(null);
            player.release();
            player = null;
        }
    }

    @Override protected void onStart() { super.onStart(); start(); }

    @Override protected void onStop() {
        super.onStop();
        release();
        // the small window was closed: end playback instead of leaving a hidden player around
        if (Pip.active(this)) finish();
    }

    private android.content.BroadcastReceiver pipReceiver;
    private View linkView;

    private int[] videoSize() {
        if (player == null) return new int[]{0, 0};
        androidx.media3.common.VideoSize v = player.getVideoSize();
        return new int[]{v.width, v.height};
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (player != null && player.isPlaying() && android.os.Build.VERSION.SDK_INT < 31) {
            int[] s = videoSize();
            Pip.enter(this, true, s[0], s[1]);
        }
    }

    @Override
    public void onPictureInPictureModeChanged(boolean inPip, @NonNull android.content.res.Configuration cfg) {
        super.onPictureInPictureModeChanged(inPip, cfg);
        view.setUseController(!inPip);
        if (linkView != null) linkView.setVisibility(inPip ? View.GONE : View.VISIBLE);
    }

    @Override
    protected void onDestroy() {
        Pip.stop(this, pipReceiver);
        super.onDestroy();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putLong("pos", player != null ? player.getCurrentPosition() : resumeAt);
        out.putString("url", url);
        out.putBoolean("fb", triedFallback);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideBars();
    }
}
