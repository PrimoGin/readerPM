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
    private PlayerRotate rotate;
    /** Files of the same phone folder (local playback): the player's next / previous buttons walk them. */
    private ArrayList<String> qUrls, qNames;
    private int qIdx = -1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // players and the picture viewer stay dark in the light theme too
        getDelegate().setLocalNightMode(androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES);
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        rotate = new PlayerRotate(this);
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
            link.setTextColor(0xFFFFFFFF);
            Ui.lead(link, R.drawable.ic_link, 0xFFFFFFFF, 16, "Link");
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
        // the top-left tools: mini player, speed, picture fit, sleep timer, lock
        android.widget.LinearLayout tools = new android.widget.LinearLayout(this);
        tools.setGravity(android.view.Gravity.CENTER_VERTICAL);
        android.widget.FrameLayout.LayoutParams tl = new android.widget.FrameLayout.LayoutParams(-2, -2,
                android.view.Gravity.TOP | android.view.Gravity.START);
        tl.setMargins(mp * 2, mp * 2, mp, mp);
        root.addView(tools, tl);
        tools.addView(mini, new android.widget.LinearLayout.LayoutParams(mp * 4, mp * 4));
        mini.setOnClickListener(v -> {
            long pos = player != null ? player.getCurrentPosition() : resumeAt;
            MiniPlayer.start(this, new android.content.Intent(getIntent()).putExtra("url", url), pos);
            finish();
            overridePendingTransition(0, 0);
        });
        View speed = gestures.speedButton();
        speed.setPadding(mp, 0, mp, 0);
        tools.addView(speed, toolLp(mp));
        android.widget.TextView fit = toolText("", mp);
        Ui.lead(fit, R.drawable.ic_aspect, 0xFFFFFFFF, 18, "");
        fit.setContentDescription("Khung hình");
        fit.setOnClickListener(v -> {
            int[] modes = {androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT,
                    androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
                    androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL};
            String[] names = {"Vừa khung", "Lấp đầy (cắt viền)", "Kéo giãn"};
            fitMode = (fitMode + 1) % modes.length;
            view.setResizeMode(modes[fitMode]);
            gestures.flash(names[fitMode]);
        });
        tools.addView(fit, toolLp(mp));
        android.widget.TextView turn = toolText("", mp);
        Ui.lead(turn, R.drawable.ic_rotate, 0xFFFFFFFF, 18, "");
        turn.setContentDescription("Xoay màn hình");
        turn.setOnClickListener(v -> gestures.flash(rotate.flip()));
        tools.addView(turn, toolLp(mp));
        android.widget.TextView sleep = toolText("", mp);
        Ui.lead(sleep, R.drawable.ic_timer, 0xFFFFFFFF, 18, "");
        sleep.setContentDescription("Hẹn giờ tắt");
        sleep.setOnClickListener(v -> {
            int[] mins = {0, 15, 30, 45, 60, 90};
            sleepIdx = (sleepIdx + 1) % mins.length;
            handler.removeCallbacks(sleepStop);
            if (mins[sleepIdx] > 0) {
                handler.postDelayed(sleepStop, mins[sleepIdx] * 60_000L);
                Ui.lead(sleep, R.drawable.ic_timer, 0xFFFFFFFF, 16, mins[sleepIdx] + "'");
                gestures.flash("Tự dừng sau " + mins[sleepIdx] + " phút");
            } else {
                Ui.lead(sleep, R.drawable.ic_timer, 0xFFFFFFFF, 18, "");
                gestures.flash("Tắt hẹn giờ");
            }
        });
        tools.addView(sleep, toolLp(mp));
        android.widget.ImageView lock = new android.widget.ImageView(this);
        lock.setImageResource(R.drawable.ic_lock);
        lock.setImageTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
        lock.setBackgroundResource(R.drawable.bg_badge_dark);
        lock.setPadding(mp, mp, mp, mp);
        lock.setContentDescription("Khoá màn hình");
        tools.addView(lock, toolLp(mp));
        lock.setOnClickListener(v -> {
            boolean on = !gestures.isLocked();
            gestures.setLocked(on);
            lock.setImageResource(on ? R.drawable.ic_lock : R.drawable.ic_lock_open);
            if (on) {
                view.hideController();
                for (int k = 0; k < tools.getChildCount(); k++) tools.getChildAt(k).setVisibility(tools.getChildAt(k) == lock ? View.VISIBLE : View.GONE);
                gestures.flash("Đã khoá màn hình · chạm ổ khoá để mở");
                lock.postDelayed(() -> { if (gestures.isLocked()) lock.animate().alpha(0.25f).setDuration(400).start(); }, 2500);
            } else {
                lock.setAlpha(1f);
                for (int k = 0; k < tools.getChildCount(); k++) tools.getChildAt(k).setVisibility(View.VISIBLE);
                view.showController();
            }
        });
        gestures.setOnLockedTouch(() -> lock.animate().alpha(1f).setDuration(150).withEndAction(() ->
                lock.postDelayed(() -> { if (gestures.isLocked()) lock.animate().alpha(0.25f).setDuration(400).start(); }, 2000)).start());
        final View linkRef = linkView;
        view.setControllerVisibilityListener((PlayerView.ControllerVisibilityListener) vis -> {
            if (gestures.isLocked()) return;
            tools.setVisibility(vis);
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
        qUrls = getIntent().getStringArrayListExtra("queueUrls");
        qNames = getIntent().getStringArrayListExtra("queueNames");
        qIdx = savedInstanceState != null ? savedInstanceState.getInt("qIdx", -1) : getIntent().getIntExtra("queueIndex", -1);
        if (qUrls == null || qUrls.size() < 2 || qIdx < 0 || qIdx >= qUrls.size()) { qUrls = null; qIdx = -1; }
        String name = getIntent().getStringExtra("name");
        if (name != null) Toast.makeText(this, name, Toast.LENGTH_SHORT).show();
        hideBars();
    }

    private int fitMode, sleepIdx;
    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable sleepStop = () -> { if (player != null) player.pause(); };
    private boolean nextShown;

    private android.widget.LinearLayout.LayoutParams toolLp(int mp) {
        android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(-2, mp * 4);
        lp.setMarginStart(mp);
        if (lp.width == -2) lp.width = android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
        return lp;
    }

    private android.widget.TextView toolText(String s, int mp) {
        android.widget.TextView t = new android.widget.TextView(this);
        t.setText(s);
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(15);
        t.setGravity(android.view.Gravity.CENTER);
        t.setBackgroundResource(R.drawable.bg_badge_dark);
        t.setMinWidth(mp * 4);
        t.setPadding(mp, 0, mp, 0);
        return t;
    }

    /** The movie's next version / episode, when this one ends: a card with a 5-second countdown. */
    private void offerNext() {
        java.util.ArrayList<String> ids = getIntent().getStringArrayListExtra("nextIds");
        java.util.ArrayList<String> names = getIntent().getStringArrayListExtra("nextNames");
        if (ids == null || ids.isEmpty() || nextShown) return;
        nextShown = true;
        String id = ids.get(0), name = names != null && !names.isEmpty() ? names.get(0) : "";
        float d = getResources().getDisplayMetrics().density;
        android.widget.TextView card = new android.widget.TextView(this);
        card.setTextColor(0xFFFFFFFF);
        card.setTextSize(14);
        card.setTypeface(null, android.graphics.Typeface.BOLD);
        card.setBackgroundResource(R.drawable.bg_badge_dark);
        card.setPadding((int) (16 * d), (int) (12 * d), (int) (16 * d), (int) (12 * d));
        card.setMaxWidth((int) (320 * d));
        card.setMaxLines(3);
        android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(-2, -2,
                android.view.Gravity.BOTTOM | android.view.Gravity.END);
        lp.setMargins(0, 0, (int) (24 * d), (int) (90 * d));
        ((android.widget.FrameLayout) view.getParent().getParent()).addView(card, lp);
        int[] left = {5};
        Runnable[] tick = new Runnable[1];
        tick[0] = () -> {
            if (card.getParent() == null) return;
            if (left[0] <= 0) { card.setVisibility(View.GONE); playNext(id, name, ids, names); return; }
            Ui.lead(card, R.drawable.ic_play_fill, 0xFFFFFFFF, 16, "Bản tiếp theo sau " + left[0] + " giây\n" + name + "\nChạm để phát ngay · vuốt đi để bỏ");
            left[0]--;
            handler.postDelayed(tick[0], 1000);
        };
        card.setOnClickListener(v -> { left[0] = 0; handler.removeCallbacks(tick[0]); tick[0].run(); });
        card.setOnLongClickListener(v -> { ((android.view.ViewGroup) card.getParent()).removeView(card); return true; });
        card.setOnTouchListener(new View.OnTouchListener() {
            float x0;
            @Override public boolean onTouch(View v, android.view.MotionEvent e) {
                if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) x0 = e.getRawX();
                if (e.getActionMasked() == android.view.MotionEvent.ACTION_UP && Math.abs(e.getRawX() - x0) > 60 * d) {
                    ((android.view.ViewGroup) card.getParent()).removeView(card);
                    return true;
                }
                return false;
            }
        });
        tick[0].run();
    }

    private void playNext(String id, String name, java.util.ArrayList<String> ids, java.util.ArrayList<String> names) {
        PikPakApi.Share sh = (PikPakApi.Share) getIntent().getSerializableExtra("share");
        App.bg(() -> sh == null ? App.api(this).getFile(id) : App.api(this).shareFile(sh, id), f -> {
            if (isFinishing()) return;
            String link = f.bestLink(true);
            if (link == null || link.isEmpty()) { Toast.makeText(this, "PikPak chưa cấp link cho bản tiếp theo", Toast.LENGTH_LONG).show(); return; }
            ids.remove(0);
            if (names != null && !names.isEmpty()) names.remove(0);
            getIntent().putStringArrayListExtra("nextIds", ids).putStringArrayListExtra("nextNames", names);
            nextShown = false;
            release();
            url = link;
            fallback = f.bestLink(false);
            fileId = f.id;
            getIntent().putExtra("orig", f.originalLink());
            resumeAt = Prefs.resumeMs(this, f.id);
            triedFallback = false;
            start();
            Toast.makeText(this, name, Toast.LENGTH_SHORT).show();
        }, e -> Toast.makeText(this, "Không mở được bản tiếp theo: " + App.errorText(e), Toast.LENGTH_LONG).show());
    }

    /** Switch to file {@code i} of the folder queue. */
    private void playQueue(int i) {
        if (qUrls == null || i < 0 || i >= qUrls.size()) return;
        release();
        qIdx = i;
        url = qUrls.get(i);
        fallback = null;
        triedFallback = false;
        fileId = "local:" + url;
        resumeAt = Prefs.resumeMs(this, fileId);
        String n = qNames != null && i < qNames.size() ? qNames.get(i) : null;
        getIntent().putExtra("url", url).putExtra("fileId", fileId).putExtra("name", n);
        nextShown = false;
        start();
        if (n != null) Toast.makeText(this, n, Toast.LENGTH_SHORT).show();
    }

    /** Lets the player's own next / previous buttons move through the folder queue. */
    @OptIn(markerClass = UnstableApi.class)
    private class QueuePlayer extends androidx.media3.common.ForwardingPlayer {
        QueuePlayer(Player p) { super(p); }

        private boolean qHasNext() { return qUrls != null && qIdx + 1 < qUrls.size(); }
        private boolean qHasPrev() { return qUrls != null && qIdx > 0; }

        @Override public boolean isCommandAvailable(int c) {
            if (c == COMMAND_SEEK_TO_NEXT || c == COMMAND_SEEK_TO_NEXT_MEDIA_ITEM) return qHasNext();
            if (c == COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM) return qHasPrev();
            if (c == COMMAND_SEEK_TO_PREVIOUS) return true;
            return super.isCommandAvailable(c);
        }

        @NonNull @Override public Commands getAvailableCommands() {
            Commands.Builder b = super.getAvailableCommands().buildUpon()
                    .removeAll(COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    .add(COMMAND_SEEK_TO_PREVIOUS);
            if (qHasNext()) b.addAll(COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_NEXT_MEDIA_ITEM);
            if (qHasPrev()) b.add(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM);
            return b.build();
        }

        @Override public boolean hasNextMediaItem() { return qHasNext(); }
        @Override public boolean hasPreviousMediaItem() { return qHasPrev(); }
        @Override public void seekToNext() { if (qHasNext()) playQueue(qIdx + 1); }
        @Override public void seekToNextMediaItem() { seekToNext(); }
        @Override public void seekToPreviousMediaItem() { if (qHasPrev()) playQueue(qIdx - 1); }
        @Override public void seekToPrevious() {
            // like a music player: past the first 3 seconds, go back to the start of this file
            if (!qHasPrev() || getCurrentPosition() > 3000) seekTo(0);
            else playQueue(qIdx - 1);
        }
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
        view.setPlayer(qUrls != null ? new QueuePlayer(player) : player);
        player.addListener(new Player.Listener() {
            @Override
            public void onIsPlayingChanged(boolean playing) {
                int[] s = videoSize();
                Pip.update(PlayerActivity.this, playing, s[0], s[1]);
            }

            @Override
            public void onPlaybackStateChanged(int state) {
                if (state != Player.STATE_ENDED) return;
                if (qUrls != null && qIdx + 1 < qUrls.size()) playQueue(qIdx + 1);
                else offerNext();
            }

            @Override
            public void onVideoSizeChanged(@NonNull androidx.media3.common.VideoSize v) {
                int w = Math.round(v.width * (v.pixelWidthHeightRatio > 0 ? v.pixelWidthHeightRatio : 1f)), h = v.height;
                if (v.unappliedRotationDegrees == 90 || v.unappliedRotationDegrees == 270) { int t = w; w = h; h = t; }
                rotate.video(w, h);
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
        handler.removeCallbacksAndMessages(null);
        Pip.stop(this, pipReceiver);
        super.onDestroy();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putLong("pos", player != null ? player.getCurrentPosition() : resumeAt);
        out.putString("url", url);
        out.putBoolean("fb", triedFallback);
        out.putInt("qIdx", qIdx);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideBars();
    }
}
