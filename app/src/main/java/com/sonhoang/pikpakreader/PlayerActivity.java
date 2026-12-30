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
        view.setShowSubtitleButton(false);      // our own CC button opens the panel both players have
        if (Fragma.part(this, Fragma.PLAYER)) fragmaControls();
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
        // PikPak's AI subtitles (Premium): speech to text, optionally translated, while the video plays
        aiBtn = toolText("", mp);
        Ui.lead(aiBtn, R.drawable.ic_subtitles, 0xFFFFFFFF, 16, "AI");
        aiBtn.setContentDescription("Phụ đề AI");
        aiBtn.setOnClickListener(this::aiMenu);
        tools.addView(aiBtn, toolLp(mp));
        aiText = new SubText(this);
        aiText.setTextSize(18);
        aiText.setGravity(android.view.Gravity.CENTER);
        aiText.setPadding(mp, mp / 2, mp, mp / 2);
        aiText.setMaxLines(3);
        aiText.setVisibility(View.GONE);
        android.widget.FrameLayout.LayoutParams al = new android.widget.FrameLayout.LayoutParams(-2, -2,
                android.view.Gravity.BOTTOM | android.view.Gravity.CENTER_HORIZONTAL);
        al.setMargins(mp * 3, 0, mp * 3, mp * 9);
        root.addView(aiText, al);
        aiBottom = mp * 9;
        // the film's own words in the same letters: Android's SubtitleView has only an outline or a shadow
        filmText = new SubText(this);
        filmText.setPadding(mp, mp / 2, mp, mp / 2);
        filmText.setVisibility(View.GONE);
        android.widget.FrameLayout.LayoutParams fl = new android.widget.FrameLayout.LayoutParams(-2, -2,
                android.view.Gravity.BOTTOM | android.view.Gravity.CENTER_HORIZONTAL);
        fl.setMargins(mp * 3, 0, mp * 3, mp * 2);
        root.addView(filmText, 1, fl);
        deck = new SubDeck(this, root, 1, deckHost);
        ccButton();
        swapBtn = toolText("Đổi A / B", mp);
        swapBtn.setVisibility(View.GONE);
        swapBtn.setOnClickListener(v -> deck.swap());
        tools.addView(swapBtn, toolLp(mp));
        aiText.post(this::applyLook);
        android.widget.ImageView lock = new android.widget.ImageView(this);
        lock.setImageResource(R.drawable.ic_lock);
        lock.setImageTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
        lock.setBackgroundResource(R.drawable.bg_badge_dark);
        lock.setPadding(mp, mp, mp, mp);
        lock.setContentDescription("Khoá màn hình");
        tools.addView(lock, toolLp(mp));
        loop = new AbLoop(this, new AbLoop.Host() {
            @Override public long at() { return player == null ? -1 : player.getCurrentPosition(); }
            @Override public void seek(long ms) { if (player != null) player.seekTo(ms); }
            @Override public void say(String t) { gestures.flash(t); }
        });
        android.widget.FrameLayout.LayoutParams ll = new android.widget.FrameLayout.LayoutParams(-2, mp * 4,
                android.view.Gravity.BOTTOM | android.view.Gravity.END);
        ll.setMargins(mp, mp, mp * 2, mp * 9);
        root.addView(loop.button, ll);
        lock.setOnClickListener(v -> {
            boolean on = !gestures.isLocked();
            gestures.setLocked(on);
            lock.setImageResource(on ? R.drawable.ic_lock : R.drawable.ic_lock_open);
            if (on) {
                view.hideController();
                loop.button.setVisibility(View.GONE);
                for (int k = 0; k < tools.getChildCount(); k++) tools.getChildAt(k).setVisibility(tools.getChildAt(k) == lock ? View.VISIBLE : View.GONE);
                gestures.flash("Đã khoá màn hình · chạm ổ khoá để mở");
                lock.postDelayed(() -> { if (gestures.isLocked()) lock.animate().alpha(0.25f).setDuration(400).start(); }, 2500);
            } else {
                lock.setAlpha(1f);
                for (int k = 0; k < tools.getChildCount(); k++) tools.getChildAt(k).setVisibility(View.VISIBLE);
                swapBtn.setVisibility(deck.compares() ? View.VISIBLE : View.GONE);
                view.showController();
            }
        });
        gestures.setOnLockedTouch(() -> lock.animate().alpha(1f).setDuration(150).withEndAction(() ->
                lock.postDelayed(() -> { if (gestures.isLocked()) lock.animate().alpha(0.25f).setDuration(400).start(); }, 2000)).start());
        final View linkRef = linkView;
        view.setControllerVisibilityListener((PlayerView.ControllerVisibilityListener) vis -> {
            if (gestures.isLocked()) return;
            tools.setVisibility(vis);
            loop.button.setVisibility(vis);
            if (linkRef != null) linkRef.setVisibility(vis);
        });
        setContentView(root);
        TorrentHint.attach(this);   // torrent being watched: what the player waits for
        pipReceiver = Pip.listen(this, () -> {
            if (player == null) return;
            if (player.isPlaying()) player.pause(); else player.play();
        });

        url = getIntent().getStringExtra("url");
        fallback = getIntent().getStringExtra("fallback");
        fileId = getIntent().getStringExtra("fileId");
        movieKey = getIntent().getStringExtra("movieKey");
        LocalSubs.forPlayer(this, getIntent(), movieKey, getIntent().getStringExtra("name"));
        subUrls = getIntent().getStringArrayListExtra("subUrls");
        subNames = getIntent().getStringArrayListExtra("subNames");
        deck.set(subUrls, subNames, !getIntent().getBooleanExtra("subsQuiet", false));
        resumeAt = getIntent().getLongExtra("resume", 0);
        if (savedInstanceState == null) aiTarget = getIntent().getStringExtra("ai");   // carried over from VLC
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

    /** Headphones, calls and the lock screen; made with the first film. */
    private MediaKeys keys;
    private AbLoop loop;
    /** The phone was locked: the player is kept, without a picture ({@link PlayService}). */
    private boolean behindLock, playAfterLock;

    private final MediaKeys.Host keysHost = new MediaKeys.Host() {
        @Override public boolean playing() { return player != null && player.getPlayWhenReady() && player.getPlaybackState() != Player.STATE_ENDED; }
        @Override public void play() { if (player != null) player.play(); }
        @Override public void pause() { if (player != null) player.pause(); }
        @Override public void seek(long ms) { if (player != null) player.seekTo(ms); }
        @Override public long at() { return player == null ? resumeAt : player.getCurrentPosition(); }
        @Override public long length() { return player == null ? -1 : player.getDuration(); }
        @Override public float speed() { return player == null ? 1f : player.getPlaybackParameters().speed; }
        @Override public String title() { return getIntent().getStringExtra("name"); }
        @Override public void letGo() {
            behindLock = false;
            release();
            if (keys != null) { keys.close(); keys = null; }
        }
    };

    private void keysChanged() { if (keys != null) keys.changed(); }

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
        if (behindLock) return;         // nobody is looking: the next one waits for Sơn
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
        catSub = null;
        if (subUrls != null) {   // found for the file before, not for this one
            subUrls = null;
            subNames = null;
            getIntent().removeExtra("subUrls");
            getIntent().removeExtra("subNames");
        }
        resumeAt = Prefs.resumeMs(this, fileId);
        String n = qNames != null && i < qNames.size() ? qNames.get(i) : null;
        getIntent().putExtra("url", url).putExtra("fileId", fileId).putExtra("name", n);
        LocalSubs.forPlayer(this, getIntent(), movieKey, n);
        subUrls = getIntent().getStringArrayListExtra("subUrls");
        subNames = getIntent().getStringArrayListExtra("subNames");
        deck.set(subUrls, subNames);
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

    /** A page's list being set up through HlsProxy: start() waits for it. */
    private boolean wrapping, wrapped;

    private void start() {
        if (behindLock && player != null) {     // back from the lock: the same film, with its picture
            behindLock = false;
            PlayService.end(this);
            pictures(true);
            if (playAfterLock) player.play();
            keysChanged();
            return;
        }
        behindLock = false;
        if (player != null || url == null || wrapping) return;
        // a list taken from the page (kept on the phone): its pieces go through HlsProxy, which asks for them as the
        // page does and through the packet-splitting proxy when it is on (straight: "connection failed", Sơn 26/12)
        if (!wrapped && WebBrowserActivity.pageList(url)) {
            wrapping = true;
            String list = url, ref = getIntent().getStringExtra("referer"), ua = getIntent().getStringExtra("ua"),
                    ck = getIntent().getStringExtra("cookie");
            App.bg(() -> HlsProxy.wrap(this, list, ref, ua, ck), local -> {
                wrapping = false;
                wrapped = true;
                if (isFinishing() || isDestroyed()) return;
                if (local != null) url = local;
                start();
            }, e -> {
                wrapping = false;
                wrapped = true;
                if (!isFinishing() && !isDestroyed()) start();
            });
            return;
        }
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
        player = new ExoPlayer.Builder(this, aiRenderers())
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
                if (ai != null) { if (playing) ai.resume(); else ai.pause(); }
                keysChanged();
            }

            @Override public void onPlayWhenReadyChanged(boolean yes, int reason) { keysChanged(); }

            @Override public void onPlaybackParametersChanged(@NonNull androidx.media3.common.PlaybackParameters p) { keysChanged(); }

            @Override
            public void onCues(@NonNull androidx.media3.common.text.CueGroup g) { filmCues(g.cues); }

            @Override
            public void onPositionDiscontinuity(@NonNull Player.PositionInfo oldPos, @NonNull Player.PositionInfo newPos, int reason) {
                if (ai != null && reason == Player.DISCONTINUITY_REASON_SEEK) ai.seeked(newPos.positionMs);
                if (reason == Player.DISCONTINUITY_REASON_SEEK) keysChanged();
            }

            @Override
            public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_READY) keysChanged();     // its length is known now
                if (state != Player.STATE_ENDED) return;
                if (loop.ended()) return;
                keysChanged();
                if (behindLock) return;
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
                if (SubDeck.readable(n)) continue;      // drawn by the app (SubDeck)
                subs.add(new MediaItem.SubtitleConfiguration.Builder(Uri.parse(subUrls.get(i)))
                        .setMimeType(subtitleMime(n))
                        .setLabel(AutoSub.subLabel(n))
                        .setSelectionFlags(i == 0 ? C.SELECTION_FLAG_DEFAULT : 0)
                        .build());
            }
            item.setSubtitleConfigurations(subs);
        }
        player.setMediaItem(item.build());
        textOff(deck.on());
        if (resumeAt > 0) player.seekTo(resumeAt);
        if (keys == null) keys = new MediaKeys(this, keysHost);
        player.setPlayWhenReady(true);
        player.prepare();
        if (aiTarget != null) startAi();
    }

    // ------------------------------------------------------------------ AI subtitles (PikPak Premium, or on the phone)

    private SubEngine ai;
    /**
     * null = off; else {@link AiSubtitle#DETECT} or a language for PikPak's, or an {@link AutoSub} target
     * ("local:…") for the phone's own. Kept for the next file.
     */
    private String aiTarget;
    private android.widget.TextView aiText, aiBtn;
    /** Last audio format the player reported, for a subtitle session started mid-playback. */
    private volatile int[] aiFmt;
    private final androidx.media3.exoplayer.audio.TeeAudioProcessor.AudioBufferSink aiTee =
            new androidx.media3.exoplayer.audio.TeeAudioProcessor.AudioBufferSink() {
                @Override public void flush(int rate, int ch, int enc) {
                    aiFmt = new int[]{rate, ch, enc};
                    SubEngine a = ai;
                    if (a != null) a.audioSink().flush(rate, ch, enc);
                }

                @Override public void handleBuffer(@NonNull java.nio.ByteBuffer b) {
                    SubEngine a = ai;
                    if (a != null) a.audioSink().handleBuffer(b);
                }
            };

    /** Default renderers, with a tap on the audio for the AI subtitles (passes the sound through unchanged). */
    private androidx.media3.exoplayer.RenderersFactory aiRenderers() {
        return new androidx.media3.exoplayer.DefaultRenderersFactory(this) {
            @Override
            protected androidx.media3.exoplayer.audio.AudioSink buildAudioSink(@NonNull android.content.Context c,
                    boolean enableFloatOutput, boolean enableAudioTrackPlaybackParams) {
                return new androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(c)
                        .setEnableFloatOutput(enableFloatOutput)
                        .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                        .setAudioProcessors(new androidx.media3.common.audio.AudioProcessor[]{
                                new androidx.media3.exoplayer.audio.TeeAudioProcessor(aiTee)})
                        .build();
            }
        };
    }

    /** PikPak file ids are plain letters and digits; local, NAS, Telegram and web ids aren't. */
    private static boolean isPikPakId(String id) {
        return id != null && id.matches("[A-Za-z0-9_-]{12,64}");
    }

    private void aiMenu(View anchor) {
        PopMenu m = new PopMenu(this);
        String q = ai != null ? ai.statusText() : "";
        boolean pp = isPikPakId(fileId);
        m.header("Phụ đề AI", q.isEmpty() ? (pp ? "Của PikPak (cần Premium) hoặc máy tự nghe" : "Máy tự nghe tiếng phim") : q);
        m.item(R.drawable.ic_close, 0, "Tắt", null, aiTarget == null, false, () -> setAi(null));
        if (pp) {
            m.section("PikPak · cần Premium");
            m.item(R.drawable.ic_subtitles, 0, "Tự nhận ngôn ngữ", "Giữ tiếng gốc của phim", AiSubtitle.DETECT.equals(aiTarget), false,
                    () -> setAi(AiSubtitle.DETECT));
            m.item(R.drawable.ic_translate, 0, "Dịch sang tiếng Việt", null, "vi".equals(aiTarget), false, () -> setAi("vi"));
            m.item(R.drawable.ic_translate, 0, "Dịch sang tiếng Anh", null, "en".equals(aiTarget), false, () -> setAi("en"));
        }
        AutoSubUi.addItems(m, aiTarget, this::setAi, this::restartAi, AutoSub.filmKey(url, fileId != null && !fileId.isEmpty() ? fileId : url));
        m.item(R.drawable.ic_subtitles, 0, "Chỉnh phụ đề", "Sớm muộn, cỡ chữ, vị trí, tên riêng", false, false,
                () -> SubAdjust.show(this, adjust));
        m.item(R.drawable.ic_settings, 0, "Cài đặt phụ đề trên máy", null, false, false, () -> AutoSubUi.openSettings(this));
        m.show(anchor, false, false);
    }

    /** The subtitle files, drawn by the app. */
    private SubDeck deck;

    /** Our CC button in the place of the player's own, which is dead when the film has no subtitle inside. */
    private void ccButton() {
        float d = getResources().getDisplayMetrics().density;
        android.widget.ImageView cc = new android.widget.ImageView(this);
        cc.setImageResource(R.drawable.ic_cc);
        cc.setImageTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
        cc.setContentDescription("Phụ đề");
        int p = Math.round(11 * d);
        cc.setPadding(p, p, p, p);
        cc.setOnClickListener(v -> deck.show());
        View own = view.findViewById(androidx.media3.ui.R.id.exo_subtitle);
        if (own != null && own.getParent() instanceof android.widget.LinearLayout) {
            android.widget.LinearLayout row = (android.widget.LinearLayout) own.getParent();
            row.addView(cc, row.indexOfChild(own), new android.widget.LinearLayout.LayoutParams(Math.round(48 * d), Math.round(48 * d)));
        } else if (aiBtn != null && aiBtn.getParent() instanceof android.widget.LinearLayout) {
            android.widget.LinearLayout row = (android.widget.LinearLayout) aiBtn.getParent();
            cc.setBackgroundResource(R.drawable.bg_badge_dark);
            row.addView(cc, row.indexOfChild(aiBtn), toolLp(Math.round(10 * d)));
        }
    }

    /** ExoPlayer's own subtitles (inside the film) off or on. */
    private void textOff(boolean off) {
        if (player != null) player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, off).build());
    }

    private final SubDeck.Host deckHost = new SubDeck.Host() {
        @Override public long position() { return player == null ? -1 : player.getCurrentPosition(); }

        @Override public List<SubDeck.Track> tracks() {
            List<SubDeck.Track> out = new ArrayList<>();
            if (player == null) return out;
            for (androidx.media3.common.Tracks.Group g : player.getCurrentTracks().getGroups()) {
                if (g.getType() != C.TRACK_TYPE_TEXT) continue;
                for (int i = 0; i < g.length; i++) {
                    if (!g.isTrackSupported(i)) continue;
                    androidx.media3.common.Format f = g.getTrackFormat(i);
                    out.add(new SubDeck.Track(SubDeck.trackLabel(f.label, f.language, out.size() + 1), g.isTrackSelected(i),
                            new androidx.media3.common.TrackSelectionOverride(g.getMediaTrackGroup(), i)));
                }
            }
            return out;
        }

        @Override public void useTrack(SubDeck.Track t) {
            if (player == null) return;
            if (t == null) { textOff(true); return; }
            player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .setOverrideForType((androidx.media3.common.TrackSelectionOverride) t.ref).build());
        }

        @Override public void filesOn(boolean on) { textOff(on); }

        @Override public boolean aiWords() { return aiShown; }

        @Override public void chosen() { if (aiTarget != null) setAi(null); }

        @Override public void searchWeb() { findSub(); }

        @Override public void pickFile() {
            try { subPick.launch(new String[]{"*/*"}); }
            catch (Exception e) { Toast.makeText(PlayerActivity.this, "Máy không có trình chọn file", Toast.LENGTH_SHORT).show(); }
        }

        @Override public void adjust() { SubAdjust.show(PlayerActivity.this, adjust); }

        @Override public String film() { return AutoSub.filmKey(url, fileId != null && !fileId.isEmpty() ? fileId : url); }

        @Override public void compared(boolean two) { if (swapBtn != null) swapBtn.setVisibility(two ? View.VISIBLE : View.GONE); }
    };

    private final androidx.activity.result.ActivityResultLauncher<String[]> subPick = registerForActivityResult(
            new androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
            u -> { if (deck != null) deck.bring(u, movieKey, getIntent().getStringExtra("name")); });

    /** "A / B" while two subtitles are compared. */
    private android.widget.TextView swapBtn;

    /** A file from SubtitleCat being translated as the film plays: not shown by itself. */
    private PikPakApi.PFile catSub;
    private boolean catNow;

    /** Looks for a subtitle on SubtitleCat without leaving the film (Sơn 28/12). */
    private void findSub() {
        SubCat.ask(this, getIntent().getStringExtra("name"), movieKey, NameList.key(movieKey, url), this::addSub);
    }

    private void addSub(PikPakApi.PFile f, boolean translate) {
        if (isFinishing() || isDestroyed()) return;
        if (!translate) { deck.picked(f); return; }
        catSub = f;
        catNow = true;
        AutoSubUi.pickSub(fileId != null && !fileId.isEmpty() ? fileId : url, f.name);
        if (AutoSub.SUB_VI.equals(aiTarget)) restartAi();
        else setAi(AutoSub.SUB_VI);
        catNow = false;
    }

    private void setAi(String target) {
        if (java.util.Objects.equals(target, aiTarget) && (target == null || ai != null)) return;
        // "phụ đề đang xem": the file on the screen, without asking which
        if (AutoSub.fromSubs(target) && !catNow && deck != null && deck.name() != null)
            AutoSubUi.pickSub(fileId != null && !fileId.isEmpty() ? fileId : url, deck.name());
        stopAi();
        aiTarget = target;
        if (target == null) { Toast.makeText(this, "Đã tắt Phụ đề AI", Toast.LENGTH_SHORT).show(); return; }
        if (AutoSub.isLocal(target) && !AutoSubUi.canStart(this, target)) { aiTarget = null; return; }
        startAi();
    }

    private void stopAi() {
        aiShown = false;
        if (!filmPlain && view != null && view.getSubtitleView() != null) view.getSubtitleView().setVisibility(View.VISIBLE);
        SubEngine a = ai;
        ai = null;
        aiSubLoading = null;
        if (a != null) a.close();
        if (aiText != null) aiText.setVisibility(View.GONE);
    }

    private void startAi() {
        if (ai != null || aiTarget == null || player == null) return;
        if (AutoSub.isLocal(aiTarget)) { startAutoSub(); return; }
        if (!isPikPakId(fileId)) return;
        final String id = fileId, target = aiTarget, playing = url;
        Toast.makeText(this, "Đang bật Phụ đề AI…", Toast.LENGTH_SHORT).show();
        PikPakApi api = App.api(this);
        App.bg(() -> {
            PikPakApi.PFile f = api.getFile(id);
            if (f.hash == null || f.hash.isEmpty()) throw new java.io.IOException("PikPak không cho mã nội dung của phim này");
            return new Object[]{f.hash, api.aiSubtitleNode(f.hash), api.accessToken()};
        }, r -> {
            if (isFinishing() || player == null || ai != null || !target.equals(aiTarget) || !id.equals(fileId)) return;
            String gcid = (String) r[0];
            String media = null;
            try { media = Uri.parse(playing).getQueryParameter("g"); } catch (Exception ignored) { }
            AiSubtitle a = new AiSubtitle(api, aiView, id, gcid,
                    media != null && media.matches("[0-9A-Fa-f]{40}") ? media.toUpperCase(Locale.ROOT) : gcid, target);
            int[] fm = aiFmt;
            if (fm != null) a.audioSink().flush(fm[0], fm[1], fm[2]);
            a.setPosition(player.getCurrentPosition());
            if (!player.isPlaying()) a.pause();
            ai = a;
            a.connect((org.json.JSONObject) r[1], (String) r[2]);
            String q = a.quotaText();
            Toast.makeText(this, "Đã bật Phụ đề AI" + (q.isEmpty() ? "" : "\n" + q), Toast.LENGTH_LONG).show();
        }, e -> {
            if (!target.equals(aiTarget)) return;
            aiTarget = null;
            String reason = e instanceof PikPakApi.ApiException ? ((PikPakApi.ApiException) e).reason : "";
            Toast.makeText(this, reason != null && !reason.isEmpty() ? AiSubtitle.errorText(reason, e.getMessage())
                    : "Không bật được Phụ đề AI: " + App.errorText(e), Toast.LENGTH_LONG).show();
        });
    }

    /** Restarts the subtitles that are on (another translator was picked, or another subtitle to translate). */
    private void restartAi() {
        String t = aiTarget;
        if (t == null) return;
        stopAi();
        aiSubLoading = null;
        aiTarget = t;
        startAi();
    }

    /** The subtitle being found and read for {@link AutoSub#SUB_VI}/{@link AutoSub#SUB_EN}, while it loads. */
    private Object aiSubLoading;

    /** Translating the film's own subtitles: pick one, read its lines, then translate them as the film plays. */
    private void startSubTranslate() {
        if (aiSubLoading != null) return;
        final String target = aiTarget;
        final Object token = new Object();
        aiSubLoading = token;
        final String key = fileId != null && !fileId.isEmpty() ? fileId : url;
        ArrayList<String> names = getIntent().getStringArrayListExtra("subNames");
        AutoSubUi.startFromSubs(this, url, AutoSubUi.with(subUrls, catSub == null ? null : catSub.webContentLink),
                AutoSubUi.with(names, catSub == null ? null : catSub.name), key, movieKey,
                () -> !isFinishing() && aiSubLoading == token && ai == null && target.equals(aiTarget),
                (src, cues) -> {
                    aiSubLoading = null;
                    AutoSub a = new AutoSub(this, aiView, target, cues, url, key + "#" + src.id, movieKey,
                            getIntent().getStringExtra("name"), player.getCurrentPosition());
                    ai = a;
                    a.setOffset(SubLook.offset(this, aiKey()));
                    Toast.makeText(this, "Đang dịch phụ đề \"" + src.name + "\" (" + cues.size()
                            + " câu)", Toast.LENGTH_LONG).show();
                },
                () -> {
                    if (aiSubLoading != token) return;
                    aiSubLoading = null;
                    if (target.equals(aiTarget) && ai == null) aiTarget = null;
                });
    }

    /** The phone's own subtitles: hears the film ahead when it is a file here, else the sound being played. */
    private void startAutoSub() {
        if (AutoSub.fromSubs(aiTarget)) { startSubTranslate(); return; }
        // a film with two sound tracks (dubbed and original): read ahead the one being played
        String alang = "";
        int aidx = -1, k = 0;
        for (androidx.media3.common.Tracks.Group g : player.getCurrentTracks().getGroups()) {
            if (g.getType() != C.TRACK_TYPE_AUDIO) continue;
            if (g.isSelected()) {
                aidx = k;
                for (int i = 0; i < g.length; i++) {
                    if (!g.isTrackSelected(i)) continue;
                    androidx.media3.common.Format f = g.getTrackFormat(i);
                    if (f.language != null) alang = f.language;
                    else if (f.label != null && !AutoSub.iso2(f.label).isEmpty()) alang = AutoSub.iso2(f.label);
                }
            }
            k++;
        }
        aiTarget = AutoSub.byTrack(this, aiTarget, alang);
        if (!AutoSub.pack(this, aiTarget).ready(this)) { aiTarget = null; return; }
        java.util.Map<String, String> hdr = new java.util.HashMap<>();
        String ua = getIntent().getStringExtra("ua");
        if (ua != null && !ua.isEmpty()) hdr.put("User-Agent", ua);
        String ref = getIntent().getStringExtra("referer");
        if (ref != null && !ref.isEmpty()) hdr.put("Referer", ref);
        String ck = getIntent().getStringExtra("cookie");
        if (ck != null && !ck.isEmpty()) hdr.put("Cookie", ck);
        String key = fileId != null && !fileId.isEmpty() ? fileId : url;
        // a PikPak film: read the sound ahead from PikPak's smallest copy, so lines go to Gemini 50 at a time
        AudioAhead.Link link = isPikPakId(fileId) ? AutoSubUi.pikpakSound(this, fileId,
                (PikPakApi.Share) getIntent().getSerializableExtra("share")) : null;
        AutoSub a = new AutoSub(this, aiView, aiTarget, url, link, hdr, key, movieKey,
                getIntent().getStringExtra("name"), player.getCurrentPosition(), true);
        int[] fm = aiFmt;
        if (fm != null) a.audioSink().flush(fm[0], fm[1], fm[2]);
        a.preferAudio(alang, aidx);
        ai = a;
        a.setOffset(SubLook.offset(this, aiKey()));
        Toast.makeText(this, a.isAhead() ? "Đã bật phụ đề trên máy · đọc trước tiếng phim"
                : "Đã bật phụ đề trên máy · câu hiện sau lời nói một chút", Toast.LENGTH_LONG).show();
    }

    private int aiBottom;

    private String aiKey() {
        return SubLook.key(AutoSub.filmKey(url, fileId != null && !fileId.isEmpty() ? fileId : url), "ai:" + aiTarget);
    }

    /** The AI has shown words since it was turned on. */
    private boolean aiShown;
    private boolean filmPlain = true;

    /** The film's own subtitle words, drawn by the app. */
    private SubText filmText;

    /** The words ExoPlayer shows now: plain lines go to {@link #filmText}, pictures and placed words stay with its own view. */
    private void filmCues(List<androidx.media3.common.text.Cue> cues) {
        androidx.media3.ui.SubtitleView sv = view != null ? view.getSubtitleView() : null;
        if (filmText == null) return;
        StringBuilder b = new StringBuilder();
        boolean plain = true;
        for (androidx.media3.common.text.Cue c : cues) {
            if (c.text == null || c.line != androidx.media3.common.text.Cue.DIMEN_UNSET) { plain = false; break; }
            String t = c.text.toString().trim();
            if (!t.isEmpty()) b.append(b.length() > 0 ? "\n" : "").append(t);
        }
        filmPlain = plain;
        // while the AI's words show, the film's own stay away, or the two lie over each other
        if (sv != null) sv.setVisibility(plain || aiShown ? View.INVISIBLE : View.VISIBLE);
        SubLook.show(filmText, plain && !aiShown ? b.toString() : "", null);
    }

    /** Size and height for the app's own subtitles and ExoPlayer's (the film's own, a file). */
    private void applyLook() {
        SubLook.place(aiText, 18, aiBottom);
        if (filmText != null) {
            android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            int h = view != null && view.getHeight() > 0 ? view.getHeight() : dm.heightPixels;
            // as big and as high as ExoPlayer has them: parts of the screen's height
            float px = Math.min(h, dm.widthPixels) * androidx.media3.ui.SubtitleView.DEFAULT_TEXT_SIZE_FRACTION;
            SubLook.place(filmText, px / android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 1, dm),
                    Math.round(h * androidx.media3.ui.SubtitleView.DEFAULT_BOTTOM_PADDING_FRACTION));
            filmText.setMaxLines(6);
        }
        androidx.media3.ui.SubtitleView sv = view != null ? view.getSubtitleView() : null;
        if (sv != null) {
            // still used for words with a place of their own on the picture
            sv.setApplyEmbeddedStyles(false);
            sv.setStyle(new androidx.media3.ui.CaptionStyleCompat(SubLook.color(this), Math.round(255 * SubLook.box(this) / 100f) << 24, 0,
                    SubLook.outline(this) > 0 ? androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_OUTLINE
                            : SubLook.shadow(this) > 0 ? androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
                            : androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_NONE,
                    0xFF000000, SubLook.face(this)));
            sv.setFractionalTextSize(androidx.media3.ui.SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * SubLook.size(this) / 100f);
            sv.setBottomPaddingFraction(androidx.media3.ui.SubtitleView.DEFAULT_BOTTOM_PADDING_FRACTION + SubLook.lift(this) / 100f);
        }
    }

    private final SubAdjust.Host adjust = new SubAdjust.Host() {
        @Override public String offsetKey() { return !(ai instanceof AutoSub) && deck.on() ? deck.offsetKey() : aiKey(); }

        @Override public void offsetChanged(long ms) {
            if (ai instanceof AutoSub) ((AutoSub) ai).setOffset(ms);
            else if (deck.on()) deck.setOffset(ms);
        }

        @Override public void lookChanged() { applyLook(); deck.look(); }

        @Override public AutoSub translator() { return ai instanceof AutoSub ? (AutoSub) ai : null; }

        @Override public String offsetNote() {
            if (deck.compares()) return "Áp cho bản A đang so sánh.";
            if (deck.on() || ai instanceof AutoSub) return "Áp cho phụ đề đang hiện.";
            return "Áp cho file phụ đề và phụ đề AI. ExoPlayer chưa dời giờ được phụ đề có sẵn trong phim: "
                    + "cần thì xem bằng VLC.";
        }
    };

    private final AiSubtitle.View aiView = new AiSubtitle.View() {
        @Override public void show(String text) { show(text, null); }

        @Override public void show(String text, String original) {
            if (aiText == null) return;
            if (!aiShown && text != null && !text.isEmpty()) {
                aiShown = true;
                if (filmText != null) filmText.setVisibility(View.GONE);
                if (view != null && view.getSubtitleView() != null) view.getSubtitleView().setVisibility(View.INVISIBLE);
            }
            SubLook.show(aiText, text, original);
        }

        @Override public void note(String msg) { Toast.makeText(PlayerActivity.this, msg, Toast.LENGTH_LONG).show(); }

        @Override public void hold(boolean pause) {
            if (pause) { if (player != null) player.pause(); } else { if (player != null) player.play(); }
        }

        @Override public android.view.ViewGroup overlay() {
            return aiText != null && aiText.getParent() instanceof android.view.ViewGroup ? (android.view.ViewGroup) aiText.getParent() : null;
        }

        @Override public long position() { return player != null ? player.getCurrentPosition() : 0; }
    };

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

    /** The picture off (sound only, behind the lock) or on again. */
    private void pictures(boolean on) {
        if (player == null) return;
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !on).build());
    }

    private void release() {
        if (loop != null) loop.clear();
        stopAi();
        if (player != null) {
            resumeAt = player.getCurrentPosition();
            if (fileId != null) Prefs.saveResume(this, fileId, movieKey, resumeAt, player.getDuration());
            view.setPlayer(null);
            if (filmText != null) filmText.setVisibility(View.GONE);
            player.release();
            player = null;
        }
    }

    @Override protected void onStart() { super.onStart(); start(); deck.start(); }

    @Override protected void onStop() {
        super.onStop();
        deck.stop();
        if (player != null && keys != null && player.isPlaying() && MediaKeys.locked(this)) {
            // locked while watching: paused, and ready for the lock screen's buttons
            behindLock = true;
            if (PlayService.begin(this)) {
                playAfterLock = true;
                player.pause();
                pictures(false);
                resumeAt = player.getCurrentPosition();
                if (fileId != null) Prefs.saveResume(this, fileId, movieKey, resumeAt, player.getDuration());
                return;
            }
            behindLock = false;
        }
        release();
        if (keys != null) { keys.close(); keys = null; }        // the headphones' buttons are another app's now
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
        if (player != null) { behindLock = false; release(); }      // was kept behind the lock
        if (keys != null) { keys.close(); keys = null; }
        if (wrapped) HlsProxy.stop();   // the film went through HlsProxy: no more pieces fetched ahead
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

    /**
     * Giao diện Fragma (Mist Player): the controller's play button becomes a solid circle in the set's colour,
     * previous/next round glass buttons, the time bar in the set's colour. ExoPlayer gives no chapter list, so the
     * chapter strip is VLC only.
     */
    private void fragmaControls() {
        try {
            android.widget.ImageView play = view.findViewById(androidx.media3.ui.R.id.exo_play_pause);
            View prev = view.findViewById(androidx.media3.ui.R.id.exo_prev);
            View next = view.findViewById(androidx.media3.ui.R.id.exo_next);
            FragmaPlayer.style(this, prev, play, next, null);
            for (int id : new int[]{androidx.media3.ui.R.id.exo_rew_with_amount, androidx.media3.ui.R.id.exo_ffwd_with_amount}) {
                View b = view.findViewById(id);
                if (b != null) Fragma.press(b);
            }
            View bar = view.findViewById(androidx.media3.ui.R.id.exo_progress);
            if (bar instanceof androidx.media3.ui.DefaultTimeBar) {
                androidx.media3.ui.DefaultTimeBar tb = (androidx.media3.ui.DefaultTimeBar) bar;
                tb.setPlayedColor(Fragma.accent(this));
                tb.setScrubberColor(Fragma.accent(this));
                tb.setBufferedColor(0x88FFFFFF);
                tb.setUnplayedColor(0x44FFFFFF);
            }
        } catch (Throwable ignored) {
            // a controller without these views: keep its own look
        }
    }
}
