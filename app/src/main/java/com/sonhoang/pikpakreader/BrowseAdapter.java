package com.sonhoang.pikpakreader;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Folders and files as rows, movies as poster cards (grid) or poster rows (list). */
public class BrowseAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface Listener {
        void onEntry(Library.Entry e);
        void onEntryLong(Library.Entry e);
    }

    private static final int HEADER = 0, ROW = 1, CARD = 2, MOVIE_ROW = 3;

    private final Context ctx;
    private final Listener listener;
    private final List<Object> items = new ArrayList<>();
    private final Map<String, MovieMeta> metas = new HashMap<>();
    private final Set<String> requested = new HashSet<>();
    private boolean grid = true;

    public BrowseAdapter(Context ctx, Listener l) {
        this.ctx = ctx;
        this.listener = l;
    }

    public void setGrid(boolean g) {
        grid = g;
        notifyDataSetChanged();
    }

    public void submit(List<Library.Entry> entries, boolean withHeaders) {
        items.clear();
        int folders = 0, movies = 0, files = 0;
        for (Library.Entry e : entries) {
            if (e.type == Library.FOLDER) folders++;
            else if (e.type == Library.MOVIE) movies++;
            else files++;
        }
        int lastType = -1;
        for (Library.Entry e : entries) {
            if (withHeaders && e.type != lastType) {
                if (e.type == Library.FOLDER && (movies > 0 || files > 0)) items.add("Thư mục · " + folders);
                else if (e.type == Library.MOVIE && (folders > 0 || files > 0)) items.add("Video · " + movies);
                else if (e.type == Library.FILE && (folders > 0 || movies > 0)) items.add("File khác · " + files);
                lastType = e.type;
            }
            items.add(e);
        }
        notifyDataSetChanged();
    }

    public List<Library.Entry> entries() {
        List<Library.Entry> out = new ArrayList<>();
        for (Object o : items) if (o instanceof Library.Entry) out.add((Library.Entry) o);
        return out;
    }

    public MovieMeta metaFor(Library.Entry e) {
        String code = Prefs.metaCode(ctx, e);
        return code == null ? null : metas.get(code);
    }

    /** Re-read watched marks / progress after coming back from a movie. */
    public void refreshMarks() { notifyDataSetChanged(); }

    public GridLayoutManager.SpanSizeLookup spans(int cols) {
        return new GridLayoutManager.SpanSizeLookup() {
            @Override public int getSpanSize(int position) {
                return getItemViewType(position) == CARD ? 1 : cols;
            }
        };
    }

    @Override
    public int getItemViewType(int position) {
        Object o = items.get(position);
        if (o instanceof String) return HEADER;
        Library.Entry e = (Library.Entry) o;
        if (e.type != Library.MOVIE) return ROW;
        return grid ? CARD : MOVIE_ROW;
    }

    @Override public int getItemCount() { return items.size(); }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        LayoutInflater inf = LayoutInflater.from(parent.getContext());
        switch (type) {
            case HEADER: return new Simple(inf.inflate(R.layout.item_header, parent, false));
            case CARD: return new MovieVH(inf.inflate(R.layout.item_movie, parent, false));
            case MOVIE_ROW: return new MovieVH(inf.inflate(R.layout.item_movie_row, parent, false));
            default: return new RowVH(inf.inflate(R.layout.item_file, parent, false));
        }
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int position) {
        Object o = items.get(position);
        if (h instanceof Simple) {
            ((TextView) h.itemView).setText((String) o);
            return;
        }
        Library.Entry e = (Library.Entry) o;
        h.itemView.setOnClickListener(v -> listener.onEntry(e));
        h.itemView.setOnLongClickListener(v -> { listener.onEntryLong(e); return true; });
        if (h instanceof RowVH) bindRow((RowVH) h, e);
        else bindMovie((MovieVH) h, e);
    }

    private void bindRow(RowVH h, Library.Entry e) {
        if (e.type == Library.LINK || e.type == Library.LINKS) {
            h.name.setText(e.linkTitle);
            h.info.setText(e.type == Library.LINKS ? e.sharePass
                    : "mypikpak.com/s/" + e.shareId + (e.sharePass == null || e.sharePass.isEmpty() ? "" : "  ·  có mật khẩu"));
            h.icon.setText(e.type == Library.LINKS ? "🔗" : "🌐");
            h.thumb.setVisibility(View.GONE);
            h.icon.setVisibility(View.VISIBLE);
            ImageLoader.load(h.thumb, null, ImageLoader.FULL, 0);
            return;
        }
        PikPakApi.PFile f = e.file;
        h.name.setText(f.name);
        h.info.setText(f.isFolder() ? "Thư mục" : App.humanSize(f.size));
        h.icon.setText(icon(f));
        h.thumb.setVisibility(View.GONE);
        h.icon.setVisibility(View.VISIBLE);
        if (!f.isFolder() && f.thumbnail != null && !f.thumbnail.isEmpty()) {
            ImageLoader.load(h.thumb, f.thumbnail, ImageLoader.FULL, 256, b -> {
                if (b != null) {
                    h.thumb.setVisibility(View.VISIBLE);
                    h.icon.setVisibility(View.INVISIBLE);
                }
            });
        } else {
            ImageLoader.load(h.thumb, null, ImageLoader.FULL, 0);
        }
    }

    private void bindMovie(MovieVH h, Library.Entry e) {
        String code = Prefs.metaCode(ctx, e);
        MovieMeta m = code == null ? null : metas.get(code);
        if (m == null && code != null && Prefs.metadataOn(ctx)) {
            m = MetaFetcher.cached(ctx, code);
            if (m != null) metas.put(code, m);
            else if (requested.add(code)) {
                MetaFetcher.get(ctx, code, false, meta -> {
                    if (meta == null) return;
                    metas.put(code, meta);
                    for (int i = 0; i < items.size(); i++) {
                        Object x = items.get(i);
                        if (x instanceof Library.Entry && code.equals(Prefs.metaCode(ctx, (Library.Entry) x))) {
                            notifyItemChanged(i);
                        }
                    }
                });
            }
        }

        h.code.setText(e.name());
        h.placeholder.setText(e.name());
        String sub;
        if (m != null) {
            String actors = m.actorNames();
            sub = actors.isEmpty() ? m.displayTitle() : actors;
            if (h.title != null) h.title.setText(m.displayTitle());
        } else {
            sub = (e.videos.size() > 1 ? e.videos.size() + " bản · " : "") + App.humanSize(e.totalSize());
            if (h.title != null) h.title.setText(e.code != null ? Library.stripExt(e.videos.get(0).name) : "");
        }
        h.sub.setText(sub);

        String badge = null;
        if (e.videos.size() > 1) badge = e.videos.size() + " bản";
        else {
            List<String> tags = JavCode.fileTags(e.videos.get(0).name);
            if (!tags.isEmpty()) badge = tags.get(0);
            else if (e.videos.get(0).height >= 2000) badge = "4K";
        }
        if (!e.subs.isEmpty()) badge = badge == null ? "CC" : badge + " · CC";
        h.badge.setVisibility(badge == null ? View.GONE : View.VISIBLE);
        if (badge != null) h.badge.setText(badge);

        h.watched.setVisibility(Prefs.isWatched(ctx, e.key) ? View.VISIBLE : View.GONE);
        float p = Prefs.progress(ctx, e.videos.get(0).id);
        h.progress.setVisibility(p > 0 ? View.VISIBLE : View.GONE);
        h.progress.setProgress(Math.round(p * 1000));

        h.posterBox.setClipToOutline(true);
        if (m != null && !m.cover.isEmpty()) {
            ImageLoader.load(h.poster, m.cover, ImageLoader.POSTER, 600);
        } else {
            ImageLoader.load(h.poster, e.thumbnail(), ImageLoader.FULL, 400);
        }
    }

    static String icon(PikPakApi.PFile f) {
        if (f.isFolder()) return "📁";
        if (f.isVideo()) return "🎬";
        if (f.isAudio()) return "🎵";
        if (f.isImage()) return "🖼️";
        if (f.isSubtitle()) return "💬";
        if (f.isText()) return "📄";
        if (f.ext().matches("zip|rar|7z|tar|gz")) return "📦";
        if (f.ext().equals("apk")) return "🤖";
        if (f.ext().equals("pdf")) return "📕";
        return "📎";
    }

    static class Simple extends RecyclerView.ViewHolder {
        Simple(View v) { super(v); }
    }

    static class RowVH extends RecyclerView.ViewHolder {
        final TextView icon, name, info;
        final ImageView thumb;
        RowVH(View v) {
            super(v);
            icon = v.findViewById(R.id.icon);
            name = v.findViewById(R.id.name);
            info = v.findViewById(R.id.info);
            thumb = v.findViewById(R.id.thumb);
        }
    }

    static class MovieVH extends RecyclerView.ViewHolder {
        final View posterBox;
        final ImageView poster, watched;
        final TextView code, sub, badge, placeholder, title;
        final ProgressBar progress;
        MovieVH(View v) {
            super(v);
            posterBox = v.findViewById(R.id.posterBox);
            poster = v.findViewById(R.id.poster);
            watched = v.findViewById(R.id.watched);
            code = v.findViewById(R.id.code);
            sub = v.findViewById(R.id.sub);
            badge = v.findViewById(R.id.badge);
            placeholder = v.findViewById(R.id.placeholder);
            title = v.findViewById(R.id.title);   // only in the list layout
            progress = v.findViewById(R.id.progress);
        }
    }
}
