package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.content.Intent;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** Playing NAS files and torrents through {@link LocalServer} in the chosen player. */
public final class Stream {

    private Stream() { }

    static final String PREFIX = "nas:";

    /** NAS listing as PikPak-style files, so the library (posters, filters, metadata) works the same. */
    static List<PikPakApi.PFile> toFiles(Nas n, List<NasFs.Item> items) {
        List<PikPakApi.PFile> out = new ArrayList<>();
        for (NasFs.Item it : items) {
            PikPakApi.PFile f = new PikPakApi.PFile();
            f.id = PREFIX + n.id + ":" + it.path;
            f.nasPath = it.path;
            f.name = it.name;
            f.size = it.size;
            f.kind = it.dir ? "drive#folder" : "drive#file";
            f.thumbnail = "";
            out.add(f);
        }
        return out;
    }

    /** Folder path inside the NAS from a breadcrumb id ("" = root). */
    static String pathOf(Nas n, String id) {
        String p = PREFIX + n.id + ":";
        return id == null || !id.startsWith(p) ? "" : id.substring(p.length());
    }

    /** Start the default (or given) player on a local-server URL. {@code key} keeps the resume position. */
    public static void play(Activity a, LocalServer.Source src, String title, String key, String player) {
        String p = player != null ? player : Prefs.player(a);
        if (Prefs.PLAYER_ASK.equals(p)) {
            PlayerLauncher.choosePlayer(a, chosen -> play(a, src, title, key, chosen));
            return;
        }
        App.bg(() -> LocalServer.url(src), url -> {
            if (Prefs.PLAYER_VLC.equals(p) || Prefs.PLAYER_EXO.equals(p)) {
                Class<?> target = Prefs.PLAYER_EXO.equals(p) ? PlayerActivity.class : VlcPlayerActivity.class;
                a.startActivity(new Intent(a, target)
                        .putExtra("url", url)
                        .putExtra("name", title)
                        .putExtra("fileId", key)
                        .putExtra("resume", key == null ? 0 : Prefs.resumeMs(a, key))
                        .putExtra("noCache", true));
            } else {
                PlayerLauncher.openStreamExternal(a, url, p, title, "", "", "");
            }
        }, e -> Toast.makeText(a, "Không phát được: " + App.errorText(e), Toast.LENGTH_LONG).show());
    }
}
