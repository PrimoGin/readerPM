package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.SystemClock;

import androidx.annotation.NonNull;

/**
 * What a phone expects of a player (Sơn 30/12/2026, as on the iPhone): the buttons of headphones work, unplugged
 * headphones pause the film, and so does a call. Both full-screen players share it. Nothing goes on behind the lock:
 * tried in the test build of 30/12, it did not work on Sơn's phone and he does not want it.
 */
final class MediaKeys {

    interface Host {
        boolean playing();
        void play();
        void pause();
        void seek(long ms);
        long at();
        long length();
        float speed();
        String title();
    }

    /** The player on the screen. */
    private static MediaKeys current;

    private final Context app;
    final Host host;
    private final AudioManager audio;
    private MediaSession session;
    private AudioFocusRequest focus;
    private boolean held, backAfter, listening, closed;

    private static final long SKIP = 10_000;

    MediaKeys(Activity a, Host host) {
        this.app = a.getApplicationContext();
        this.host = host;
        audio = app.getSystemService(AudioManager.class);
        try {
            session = new MediaSession(app, "readerPM");
            session.setCallback(new MediaSession.Callback() {
                @Override public void onPlay() { backAfter = false; MediaKeys.this.host.play(); }
                @Override public void onPause() { backAfter = false; MediaKeys.this.host.pause(); }
                @Override public void onStop() { MediaKeys.this.host.pause(); }
                @Override public void onSeekTo(long pos) { MediaKeys.this.host.seek(pos); }
                @Override public void onFastForward() { skip(SKIP); }
                @Override public void onRewind() { skip(-SKIP); }
                @Override public void onSkipToNext() { skip(SKIP); }
                @Override public void onSkipToPrevious() { skip(-SKIP); }
            }, App.MAIN);
        } catch (Throwable e) {
            session = null;     // no media service on this phone: the player works as before
        }
        if (current != null && current != this) current.close();
        current = this;
    }

    void skip(long by) {
        long to = Math.max(0, host.at() + by), len = host.length();
        host.seek(len > 0 ? Math.min(to, Math.max(0, len - 1000)) : to);
    }

    /** The film started, paused, jumped or changed speed. Main thread. */
    void changed() {
        if (closed) return;
        boolean on = host.playing();
        if (on) { takeFocus(); backAfter = false; }
        listen(on);
        if (session != null) try {
            session.setMetadata(new MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, title())
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, "readerPM")
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, Math.max(-1, host.length() > 0 ? host.length() : -1))
                    .build());
            session.setPlaybackState(new PlaybackState.Builder()
                    .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                            | PlaybackState.ACTION_SEEK_TO | PlaybackState.ACTION_FAST_FORWARD | PlaybackState.ACTION_REWIND
                            | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS)
                    .setState(on ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, Math.max(0, host.at()),
                            on ? host.speed() : 0f, SystemClock.elapsedRealtime())
                    .build());
            if (!session.isActive()) session.setActive(true);
        } catch (Throwable ignored) { }
    }

    /** In "Chế độ kín đáo" the lock screen does not say which film. */
    String title() {
        String t = Prefs.privacyMode(app) ? null : host.title();
        return t == null || t.isEmpty() ? "Đang xem phim" : t;
    }

    /** Paused by a call or a voice message, to go on after it. */
    boolean goesOn() { return backAfter; }

    void close() {
        if (closed) return;
        closed = true;
        listen(false);
        dropFocus();
        if (session != null) try { session.setActive(false); session.release(); } catch (Throwable ignored) { }
        session = null;
        if (current == this) current = null;
    }

    // ------------------------------------------------------------------ other sounds, and calls

    private void takeFocus() {
        if (held || audio == null) return;
        try {
            if (focus == null) focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
                    .setOnAudioFocusChangeListener(this::focusChanged, App.MAIN)
                    .build();
            // refused only during a call: Sơn pressed play himself then, so the film plays
            held = audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        } catch (Throwable ignored) { }
    }

    private void dropFocus() {
        if (focus != null && audio != null) try { audio.abandonAudioFocusRequest(focus); } catch (Throwable ignored) { }
        held = false;
    }

    private void focusChanged(int what) {
        if (closed) return;
        switch (what) {
            case AudioManager.AUDIOFOCUS_LOSS:                  // another app plays from now on
                held = false;
                backAfter = false;
                if (host.playing()) host.pause();
                break;
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT:        // a call, a voice message: the film goes on after it
                boolean was = host.playing();
                if (was) host.pause();
                backAfter = was;
                break;
            case AudioManager.AUDIOFOCUS_GAIN:
                held = true;
                if (backAfter) { backAfter = false; host.play(); }
                break;
            default:                                            // a short sound: Android turns the film down by itself
                break;
        }
    }

    /** Headphones pulled out, Bluetooth gone: not out loud. */
    private final BroadcastReceiver noisy = new BroadcastReceiver() {
        @Override public void onReceive(Context c, @NonNull Intent i) {
            if (!AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(i.getAction())) return;
            backAfter = false;
            if (host.playing()) host.pause();
        }
    };

    private void listen(boolean on) {
        if (on == listening) return;
        try {
            if (on) androidx.core.content.ContextCompat.registerReceiver(app, noisy,
                    new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);
            else app.unregisterReceiver(noisy);
        } catch (Exception ignored) { }
        listening = on;
    }
}
