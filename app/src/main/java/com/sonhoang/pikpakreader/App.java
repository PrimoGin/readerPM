package com.sonhoang.pikpakreader;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class App extends Application {

    private static PikPakApi api;
    public static final ExecutorService IO = Executors.newFixedThreadPool(4);
    public static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** The application context, for code that outlives a screen (the floating player). */
    public static Context MAIN_CONTEXT;

    @Override
    public void onCreate() {
        super.onCreate();
        MAIN_CONTEXT = getApplicationContext();
        CrashLog.install(this);
        Island.install(this);
        ColorSet.install(this);
        Glass.applyTheme(this);
        try { DoneWorker.schedule(this); } catch (Exception ignored) { }
        api(this);
        AppDirs.migrate(this);
        dropGeckoProfile();
        IO.execute(() -> { try { LocalSubs.dir(this); } catch (Throwable ignored) { } });   // subtitles kept elsewhere before move to their one folder
        IO.execute(() -> { try { MovieIndex.size(this); } catch (Throwable ignored) { } });   // read the movie index early, off the UI thread
    }

    /** GeckoView was removed: delete its old profile (cache, cookies, uBlock Origin), often tens of MB. */
    private void dropGeckoProfile() {
        final java.io.File old = new java.io.File(getFilesDir(), "mozilla");
        if (!old.exists()) return;
        new Thread(() -> {
            try { SettingsDialog.wipe(old); old.delete(); } catch (Throwable ignored) { }
        }, "drop-gecko").start();
    }

    public static synchronized PikPakApi api(Context ctx) {
        if (api == null) {
            final SharedPreferences sp = ctx.getApplicationContext()
                    .getSharedPreferences("pikpak", Context.MODE_PRIVATE);
            api = new PikPakApi(new PikPakApi.Store() {
                @Override public String get(String key) { return sp.getString(key, ""); }
                @Override public void put(String key, String value) { sp.edit().putString(key, value).apply(); }
            });
        }
        return api;
    }

    public interface Task<T> { T run() throws Exception; }
    public interface Done<T> { void ok(T value); }
    public interface Fail { void err(Exception e); }

    /** Run work on a background thread and deliver the result on the UI thread. */
    public static <T> void bg(Task<T> task, Done<T> done, Fail fail) { bg(IO, task, done, fail); }

    /** The same on a given executor: long jobs (building the ad blocker) keep the shared pool free. */
    public static <T> void bg(java.util.concurrent.Executor on, Task<T> task, Done<T> done, Fail fail) {
        on.execute(() -> {
            try {
                T v = task.run();
                MAIN.post(() -> deliver(() -> done.ok(v)));
            } catch (Exception e) {
                MAIN.post(() -> deliver(() -> fail.err(e)));
            } catch (OutOfMemoryError e) {
                // without this the screen's spinner would turn forever
                MAIN.post(() -> deliver(() -> fail.err(new java.io.IOException("Máy thiếu bộ nhớ, thử lại sau"))));
            } catch (Throwable e) {
                MAIN.post(() -> deliver(() -> fail.err(new RuntimeException(e))));
            }
        });
    }

    /**
     * Runs a result on the UI thread. The screen that asked may have been closed meanwhile: a dialog shown on
     * it then fails with a dead window, which would close the app. That one case is dropped (logged).
     */
    private static void deliver(Runnable r) {
        try {
            r.run();
        } catch (android.view.WindowManager.BadTokenException e) {
            android.util.Log.w("App", "result for a closed screen", e);
        } catch (IllegalStateException e) {
            String m = String.valueOf(e.getMessage());
            if (!m.contains("destroyed") && !m.contains("onSaveInstanceState")) throw e;
            android.util.Log.w("App", "result for a closed screen", e);
        }
    }

    public static String humanSize(long b) {
        if (b < 1024) return b + " B";
        String[] u = {"KB", "MB", "GB", "TB"};
        double v = b;
        int i = -1;
        do { v /= 1024; i++; } while (v >= 1024 && i < u.length - 1);
        return String.format(java.util.Locale.US, v >= 100 ? "%.0f %s" : "%.1f %s", v, u[i]);
    }

    public static String errorText(Exception e) {
        if (e instanceof java.net.UnknownHostException) return "Không có mạng hoặc không vào được PikPak";
        if (e instanceof java.net.SocketTimeoutException) return "Hết thời gian chờ, thử lại nhé";
        String m = e.getMessage();
        return m == null ? e.getClass().getSimpleName() : m;
    }
}
