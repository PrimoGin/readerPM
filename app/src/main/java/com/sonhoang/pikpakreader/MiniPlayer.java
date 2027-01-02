package com.sonhoang.pikpakreader;

// Lucian UX/UI Prompt #347 · MIT License (c) 2026 Seokwoooo · https://lucianlabs.dev/uxui-prompt/#347
// Ported to Android: the film keeps playing in a small window over every screen of the app. Drag it
// and throw it into a corner (it springs there); throw it against the side and it hides as a tab.
// Tap it for play/pause, back to full screen, or close.

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class MiniPlayer {

    private MiniPlayer() { }

    private static ExoPlayer exo;
    private static Intent original;      // the full-screen player that was minimised
    private static Class<?> playerClass;
    private static String fileId, movieKey;
    private static Window window;
    private static boolean hooked;
    // where the window rests: corner (0 left / 1 right, 0 top / 1 bottom) or stashed against a side
    private static int cx = 1, cy = 1;
    private static boolean stashed;
    private static int stashSide = 1;

    public static boolean active() { return exo != null; }

    /** {@link HlsProxy}'s address the small player reads, null when it reads the film itself. */
    private static String proxied;

    /**
     * Called by a full-screen player: keep playing {@code from}'s video small, at {@code posMs}.
     * @param readyUrl the film as {@link HlsProxy} serves it now, or null for the intent's own address
     */
    public static void start(Activity from, Intent intent, String readyUrl, long posMs, float speed) {
        stop(from);
        proxied = readyUrl;
        String url = readyUrl != null ? readyUrl : intent.getStringExtra("url");
        if (url == null) return;
        original = new Intent(intent).putExtra("rate", speed);
        playerClass = from.getClass();
        fileId = intent.getStringExtra("fileId");
        movieKey = intent.getStringExtra("movieKey");
        // read as in the big player: the page's headers, the cache on the phone (also a film kept by "Tải tạm")
        android.content.Context app = from.getApplicationContext();
        exo = new ExoPlayer.Builder(app).setMediaSourceFactory(new androidx.media3.exoplayer.source.DefaultMediaSourceFactory(app)
                .setDataSourceFactory(PlayerActivity.source(app, intent, url, fileId))).build();
        // a call or pulled-out headphones pause it, as in the big players
        exo.setAudioAttributes(new androidx.media3.common.AudioAttributes.Builder().setUsage(androidx.media3.common.C.USAGE_MEDIA)
                .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MOVIE).build(), true);
        exo.setHandleAudioBecomingNoisy(true);
        exo.setMediaItem(PlayerActivity.item(intent, url, fileId).build());
        if (speed != 1f) exo.setPlaybackParameters(new androidx.media3.common.PlaybackParameters(speed));
        if (posMs > 0) exo.seekTo(posMs);
        exo.setPlayWhenReady(true);
        exo.addListener(new Player.Listener() {
            @Override public void onPlayerError(@NonNull PlaybackException error) {
                // the small player is ExoPlayer; a file only VLC can play goes back to full screen
                android.content.Context c = App.MAIN_CONTEXT;
                String line = "cửa sổ nhỏ: " + error.getErrorCodeName() + " (" + error.errorCode + ") · " + PlayLog.from(url) + " · " + PlayLog.why(error);
                App.bg(() -> { PlayLog.add(c, line); return null; }, x -> { }, x -> { });
                android.widget.Toast.makeText(c, "Cửa sổ nhỏ không phát được phim này, mở lại toàn màn hình", android.widget.Toast.LENGTH_SHORT).show();
                expand(null);
            }
            @Override public void onIsPlayingChanged(boolean playing) { if (window != null) window.paintPlay(); }
            @Override public void onPlaybackStateChanged(int state) { if (state == Player.STATE_ENDED) stop(null); }
        });
        exo.prepare();
        stashed = false;
        hook(from.getApplication());
        App.MAIN.post(tick);
    }

    private static final Runnable tick = new Runnable() {
        @Override public void run() {
            if (exo == null) return;
            if (window != null) window.paintProgress();
            if (fileId != null && exo.getDuration() > 0 && System.currentTimeMillis() % 5000 < 500) {
                Prefs.saveResume(App.MAIN_CONTEXT, fileId, movieKey, exo.getCurrentPosition(), exo.getDuration());
            }
            App.MAIN.postDelayed(this, 500);
        }
    };

    /** Back to the full-screen player, at the same moment. */
    public static void expand(Activity from) {
        if (exo == null) return;
        long pos = exo.getCurrentPosition();
        Intent i = new Intent(original).setClass(App.MAIN_CONTEXT, playerClass).putExtra("resume", pos)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        stop(null);
        App.MAIN_CONTEXT.startActivity(i);
    }

    public static void stop(@Nullable Activity a) {
        if (exo != null) {
            if (fileId != null && exo.getDuration() > 0) {
                Prefs.saveResume(App.MAIN_CONTEXT, fileId, movieKey, exo.getCurrentPosition(), exo.getDuration());
            }
            exo.release();
            exo = null;
        }
        HlsProxy.stop(proxied);
        proxied = null;
        App.MAIN.removeCallbacks(tick);
        if (window != null) { window.remove(); window = null; }
    }

    private static void hook(Application app) {
        if (hooked) return;
        hooked = true;
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(@NonNull Activity a) {
                if (exo == null) return;
                if (a instanceof PlayerActivity || a instanceof VlcPlayerActivity) { stop(a); return; }
                if (window != null && window.activity == a) return;
                if (window != null) window.remove();
                window = new Window(a);
            }
            @Override public void onActivityPaused(@NonNull Activity a) {
                if (window != null && window.activity == a) { window.remove(); window = null; }
            }
            @Override public void onActivityCreated(@NonNull Activity a, @Nullable Bundle b) { }
            @Override public void onActivityStarted(@NonNull Activity a) { }
            @Override public void onActivityStopped(@NonNull Activity a) { }
            @Override public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle b) { }
            @Override public void onActivityDestroyed(@NonNull Activity a) { }
        });
    }

    /** The floating view on one activity. */
    private static final class Window {
        final Activity activity;
        final FrameLayout host, card;
        final TextureView video;
        final View progress, overlay;
        final ImageView playBtn;
        PlayPauseDrawable playIcon;
        final TextView tab;
        final float d;
        final int w, h;
        float x, y, vx, vy;
        boolean running, dragging, moved;
        float sx, sy, ox, oy;
        final double[][] hist = new double[6][3];
        int histN;

        Window(Activity a) {
            activity = a;
            d = a.getResources().getDisplayMetrics().density;
            int sw = a.getResources().getDisplayMetrics().widthPixels;
            w = (int) Math.min(sw * 0.5f, 220 * d);
            h = w * 9 / 16;
            host = a.findViewById(android.R.id.content);
            card = new FrameLayout(a);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xFF000000);
            bg.setCornerRadius(16 * d);
            card.setBackground(bg);
            card.setClipToOutline(true);
            card.setElevation(14 * d);
            video = new TextureView(a);
            card.addView(video, new FrameLayout.LayoutParams(-1, -1));
            FrameLayout bar = new FrameLayout(a);
            bar.setBackgroundColor(0x40FFFFFF);
            progress = new View(a);
            progress.setBackgroundColor(0xFFFF4D4F);
            progress.setPivotX(0);
            bar.addView(progress, new FrameLayout.LayoutParams(-1, -1));
            card.addView(bar, new FrameLayout.LayoutParams(-1, (int) (3 * d), Gravity.BOTTOM));
            FrameLayout ov = new FrameLayout(a);
            ov.setBackgroundColor(0x73000000);
            ov.setAlpha(0f);
            ov.setVisibility(View.GONE);
            playBtn = button(a, R.drawable.ic_pause, "Phát / tạm dừng");
            playIcon = new PlayPauseDrawable(a, 0xFFFFFFFF);
            playBtn.setImageTintList(null);
            playBtn.setImageDrawable(playIcon);
            ImageView full = button(a, R.drawable.ic_fullscreen, "Toàn màn hình");
            ImageView close = button(a, R.drawable.ic_close, "Đóng");
            int bs = (int) (40 * d);
            ov.addView(playBtn, new FrameLayout.LayoutParams(bs, bs, Gravity.CENTER));
            FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams((int) (32 * d), (int) (32 * d), Gravity.BOTTOM | Gravity.START);
            fl.setMargins((int) (6 * d), 0, 0, (int) (8 * d));
            ov.addView(full, fl);
            FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams((int) (32 * d), (int) (32 * d), Gravity.TOP | Gravity.END);
            cl.setMargins(0, (int) (6 * d), (int) (6 * d), 0);
            ov.addView(close, cl);
            card.addView(ov, new FrameLayout.LayoutParams(-1, -1));
            overlay = ov;
            hideOverlay = () -> ov.animate().alpha(0f).setDuration(250).withEndAction(() -> ov.setVisibility(View.GONE)).start();
            playBtn.setOnClickListener(v -> { if (exo != null) { if (exo.isPlaying()) exo.pause(); else exo.play(); } showOverlay(); });
            full.setOnClickListener(v -> expand(activity));
            close.setOnClickListener(v -> stop(activity));
            tab = new TextView(a);
            tab.setTextColor(0xFF0B0B0F);
            tab.setTextSize(18);
            tab.setGravity(Gravity.CENTER);
            tab.setVisibility(View.GONE);
            tab.setOnClickListener(v -> { stashed = false; cx = stashSide > 0 ? 1 : 0; settle(); });
            host.addView(card, new FrameLayout.LayoutParams(w, h));
            host.addView(tab, new FrameLayout.LayoutParams((int) (26 * d), (int) (56 * d)));
            if (exo != null) exo.setVideoTextureView(video);
            card.setOnTouchListener(this::touch);
            float[] t = target();
            x = t[0];
            y = t[1];
            place();
            host.post(() -> { float[] t2 = target(); x = t2[0]; y = t2[1]; place(); });
            paintPlay();
            card.setScaleX(.6f);
            card.setScaleY(.6f);
            card.setAlpha(0f);
            card.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(350).setInterpolator(Fx.spring()).start();
        }

        ImageView button(Activity a, int icon, String desc) {
            ImageView b = new ImageView(a);
            b.setImageResource(icon);
            b.setImageTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(0x2EFFFFFF);
            b.setBackground(g);
            int p = (int) (7 * d);
            b.setPadding(p, p, p, p);
            b.setContentDescription(desc);
            return b;
        }

        /** Corners leave room for the toolbar at the top and the bottom bar. */
        float[] target() {
            int W = host.getWidth() > 0 ? host.getWidth() : activity.getResources().getDisplayMetrics().widthPixels;
            int H = host.getHeight() > 0 ? host.getHeight() : activity.getResources().getDisplayMetrics().heightPixels;
            float m = 12 * d, top = 76 * d, bottom = H - h - 112 * d;
            float ty = cy == 0 ? top : Math.max(top, bottom);
            if (stashed) return new float[]{stashSide < 0 ? -w + 26 * d : W - 26 * d, ty};
            return new float[]{cx == 0 ? m : W - w - m, ty};
        }

        void place() {
            card.setTranslationX(x);
            card.setTranslationY(y);
            float[] t = target();
            int W = host.getWidth();
            tab.setVisibility(stashed && !dragging ? View.VISIBLE : View.GONE);
            tab.setText(stashSide < 0 ? "›" : "‹");
            GradientDrawable tb = new GradientDrawable();
            tb.setColor(0xFFF4F0E8);
            float r = 12 * d;
            tb.setCornerRadii(stashSide < 0 ? new float[]{0, 0, r, r, r, r, 0, 0} : new float[]{r, r, 0, 0, 0, 0, r, r});
            tab.setBackground(tb);
            tab.setTranslationX(stashSide < 0 ? 0 : W - 26 * d);
            tab.setTranslationY(t[1] + (h - 56 * d) / 2f);
        }

        /** The element's spring: a = 240·(target − x) − 25·v, per second. */
        void settle() {
            if (Fx.reduced(activity)) {
                float[] t = target();
                x = t[0];
                y = t[1];
                place();
                return;
            }
            if (running) return;
            running = true;
            final long[] last = {System.nanoTime()};
            card.postOnAnimation(new Runnable() {
                @Override public void run() {
                    if (window != Window.this) { running = false; return; }
                    long now = System.nanoTime();
                    float dt = Math.min(0.03f, (now - last[0]) / 1e9f);
                    last[0] = now;
                    if (!dragging) {
                        float[] t = target();
                        vx += (240 * (t[0] - x) - 25 * vx) * dt;
                        vy += (240 * (t[1] - y) - 25 * vy) * dt;
                        x += vx * dt;
                        y += vy * dt;
                        if (Math.abs(t[0] - x) + Math.abs(t[1] - y) < 0.5f && Math.abs(vx) + Math.abs(vy) < 6) {
                            x = t[0];
                            y = t[1];
                            vx = vy = 0;
                            place();
                            running = false;
                            return;
                        }
                    }
                    place();
                    card.postOnAnimation(this);
                }
            });
        }

        boolean touch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    dragging = true;
                    moved = false;
                    sx = e.getRawX();
                    sy = e.getRawY();
                    ox = x;
                    oy = y;
                    histN = 0;
                    record(e);
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = e.getRawX() - sx, dy = e.getRawY() - sy;
                    if (Math.hypot(dx, dy) > 5 * d) moved = true;
                    x = Math.max(-w + 10 * d, Math.min(host.getWidth() - 10 * d, ox + dx));
                    y = Math.max(32 * d, Math.min(host.getHeight() - h - 4 * d, oy + dy));
                    record(e);
                    place();
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    dragging = false;
                    if (!moved) {
                        if (stashed) { stashed = false; cx = stashSide > 0 ? 1 : 0; settle(); }
                        else showOverlay();
                        return true;
                    }
                    double[] a = hist[0], b = hist[Math.max(0, Math.min(histN, hist.length) - 1)];
                    double dt = (b[0] - a[0]) / 1000.0;
                    vx = dt > 0.005 ? (float) ((b[1] - a[1]) / dt) : 0;
                    vy = dt > 0.005 ? (float) ((b[2] - a[2]) / dt) : 0;
                    float px = x + vx * 0.18f + w / 2f, py = y + vy * 0.18f + h / 2f;
                    int W = host.getWidth(), H = host.getHeight();
                    cx = px < W / 2f ? 0 : 1;
                    cy = py < H / 2f ? 0 : 1;
                    if (px < 24 * d || px > W - 24 * d) { stashed = true; stashSide = px < W / 2f ? -1 : 1; }
                    else stashed = false;
                    settle();
                    return true;
            }
            return false;
        }

        void record(MotionEvent e) {
            if (histN >= hist.length) { System.arraycopy(hist, 1, hist, 0, hist.length - 1); histN = hist.length - 1; }
            hist[histN][0] = e.getEventTime();
            hist[histN][1] = x;
            hist[histN][2] = y;
            histN++;
        }

        void showOverlay() {
            overlay.setVisibility(View.VISIBLE);
            overlay.animate().alpha(1f).setDuration(250).start();
            overlay.removeCallbacks(hideOverlay);
            overlay.postDelayed(hideOverlay, 2500);
        }

        Runnable hideOverlay;

        void paintPlay() {
            playIcon.setPlaying(exo != null && exo.isPlaying(), !Fx.reduced(activity));
        }

        void paintProgress() {
            if (exo == null) return;
            long dur = exo.getDuration();
            progress.setScaleX(dur > 0 ? Math.min(1f, exo.getCurrentPosition() / (float) dur) : 0f);
        }

        void remove() {
            if (exo != null) exo.clearVideoTextureView(video);
            ((ViewGroup) host).removeView(card);
            ((ViewGroup) host).removeView(tab);
        }
    }
}
