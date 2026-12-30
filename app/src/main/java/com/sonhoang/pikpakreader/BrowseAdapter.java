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

    private static final int HEADER = 0, ROW = 1, CARD = 2, MOVIE_ROW = 3, TILE = 4, SHELF = 5, CHIPS = 6, SKEL_CARD = 7, SKEL_ROW = 8, DOORS = 9;

    /** Placeholder shown while a folder loads. */
    private static final Object SKELETON = new Object();

    /** Horizontal row of posters (e.g. "Tiếp tục xem"). */
    public static class Shelf {
        public final String title;
        public final List<Library.Entry> items;
        public Shelf(String title, List<Library.Entry> items) { this.title = title; this.items = items; }
    }

    /** Two wide buttons at the top of the library, as on the iPhone (Sơn 30/12/2026). */
    public static class Doors {
        final int count;
        final Runnable mine, pick;
        /** @param count films in "Danh sách của tôi" */
        public Doors(int count, Runnable mine, Runnable pick) { this.count = count; this.mine = mine; this.pick = pick; }
    }

    /** Row of shortcut pills. */
    public static class Chips {
        public final List<String> labels = new ArrayList<>();
        public final List<Runnable> actions = new ArrayList<>();
        /** Index of the highlighted chip (filters), -1 for plain shortcuts. */
        public int selected = -1;
        public Chips add(String label, Runnable r) { labels.add(label); actions.add(r); return this; }
    }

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
        submit(new ArrayList<>(), entries, withHeaders);
    }

    public void submit(List<Object> top, List<Library.Entry> entries, boolean withHeaders) {
        lastAnimated = -1;
        items.clear();
        items.addAll(top);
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

    /** Grey pulsing cards until the real listing arrives. */
    public void showSkeleton(int n) {
        lastAnimated = -1;
        items.clear();
        for (int i = 0; i < n; i++) items.add(SKELETON);
        notifyDataSetChanged();
    }

    public boolean isSkeleton() { return !items.isEmpty() && items.get(items.size() - 1) == SKELETON; }

    /** First letters present, in A–Z order (# last). */
    public List<String> letters() {
        java.util.TreeSet<String> set = new java.util.TreeSet<>((a, b) ->
                a.equals("#") ? (b.equals("#") ? 0 : 1) : b.equals("#") ? -1 : a.compareTo(b));
        for (Object o : items) if (o instanceof Library.Entry) set.add(IndexBar.sectionOf(((Library.Entry) o).name()));
        return new ArrayList<>(set);
    }

    /** Adapter position of the first entry under {@code letter} (prefers videos over folders). */
    public int positionOf(String letter) {
        int any = -1;
        for (int i = 0; i < items.size(); i++) {
            Object o = items.get(i);
            if (!(o instanceof Library.Entry)) continue;
            Library.Entry e = (Library.Entry) o;
            if (!letter.equals(IndexBar.sectionOf(e.name()))) continue;
            if (e.type == Library.MOVIE) return i;
            if (any < 0) any = i;
        }
        return any;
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

    /** Grid of cardCols × tileCols spans: posters take tileCols (cardCols per row), folders cardCols. */
    public GridLayoutManager.SpanSizeLookup spans(int cardCols, int tileCols) {
        return new GridLayoutManager.SpanSizeLookup() {
            @Override public int getSpanSize(int position) {
                int t = getItemViewType(position);
                if (t == CARD || t == SKEL_CARD) return tileCols;
                if (t == TILE) return cardCols;
                return cardCols * tileCols;
            }
        };
    }

    // ------------------------------------------------------------------ cards rising one after another

    private long batchStart = 0;
    private int inBatch = 0, lastAnimated = -1;

    private void reveal(View v, int position) {
        if (position <= lastAnimated) { v.setAlpha(1f); v.setTranslationY(0); return; }
        lastAnimated = position;
        long now = System.currentTimeMillis();
        if (now - batchStart > 350) { batchStart = now; inBatch = 0; }
        v.setAlpha(0f);
        v.setTranslationY(dp(22));
        v.animate().alpha(1f).translationY(0).setStartDelay(Math.min(inBatch++, 9) * 45L)
                .setDuration(320).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
    }

    @Override
    public int getItemViewType(int position) {
        Object o = items.get(position);
        if (o == SKELETON) return grid ? SKEL_CARD : SKEL_ROW;
        if (o instanceof String) return HEADER;
        if (o instanceof Shelf) return SHELF;
        if (o instanceof Chips) return CHIPS;
        if (o instanceof Doors) return DOORS;
        Library.Entry e = (Library.Entry) o;
        if (e.type == Library.FOLDER && grid) return TILE;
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
            case TILE: return new RowVH(inf.inflate(R.layout.item_folder_tile, parent, false));
            case SHELF: {
                View v = inf.inflate(R.layout.item_shelf, parent, false);
                RecyclerView rv = v.findViewById(R.id.shelfList);
                rv.setLayoutManager(new androidx.recyclerview.widget.LinearLayoutManager(
                        parent.getContext(), RecyclerView.HORIZONTAL, false));
                return new Simple(v);
            }
            case CHIPS: {
                android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(parent.getContext());
                hs.setHorizontalScrollBarEnabled(false);
                hs.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
                android.widget.LinearLayout row = new android.widget.LinearLayout(parent.getContext());
                row.setPadding(dp(10), dp(4), dp(10), dp(6));
                hs.addView(row);
                return new Simple(hs);
            }
            case DOORS: {
                android.widget.LinearLayout row = new android.widget.LinearLayout(parent.getContext());
                row.setPadding(dp(10), dp(8), dp(10), dp(2));
                row.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
                return new Simple(row);
            }
            case SKEL_CARD: return new Simple(inf.inflate(R.layout.item_skeleton_card, parent, false));
            case SKEL_ROW: return new Simple(inf.inflate(R.layout.item_skeleton_row, parent, false));
            case CARD: return new MovieVH(inf.inflate(R.layout.item_movie, parent, false));
            case MOVIE_ROW: return new MovieVH(inf.inflate(R.layout.item_movie_row, parent, false));
            default: return new RowVH(inf.inflate(R.layout.item_file, parent, false));
        }
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int position) {
        Object o = items.get(position);
        if (o == SKELETON) { Ui.pulse(h.itemView); return; }
        if (o instanceof Shelf) { bindShelf(h.itemView, (Shelf) o); return; }
        if (o instanceof Chips) { bindChips(h.itemView, (Chips) o); return; }
        if (o instanceof Doors) { bindDoors((android.widget.LinearLayout) h.itemView, (Doors) o); return; }
        if (h instanceof Simple) {
            ((TextView) h.itemView).setText((String) o);
            return;
        }
        Library.Entry e = (Library.Entry) o;
        reveal(h.itemView, position);
        h.itemView.setOnClickListener(v -> { if (!unveil(e, h)) listener.onEntry(e); });
        h.itemView.setOnLongClickListener(v -> { listener.onEntryLong(e); return true; });
        if (h instanceof RowVH) bindRow((RowVH) h, e);
        else bindMovie((MovieVH) h, e);
    }

    private int dp(float v) { return Math.round(v * ctx.getResources().getDisplayMetrics().density); }

    private void bindDoors(android.widget.LinearLayout row, Doors o) {
        row.removeAllViews();
        door(row, R.drawable.ic_bookmark_border, "Danh sách của tôi", o.count, o.mine);
        door(row, R.drawable.ic_sparkle, "Xem gì hôm nay?", 0, o.pick);
    }

    private void door(android.widget.LinearLayout row, int icon, String title, int count, Runnable r) {
        android.widget.LinearLayout b = new android.widget.LinearLayout(ctx);
        b.setGravity(android.view.Gravity.CENTER);
        b.setBackgroundResource(R.drawable.bg_card);
        b.setMinimumHeight(dp(52));
        b.setPadding(dp(12), dp(6), dp(8), dp(6));
        b.setContentDescription(count > 0 ? title + ", " + count + " phim" : title);
        android.widget.ImageView iv = new android.widget.ImageView(ctx);
        iv.setImageResource(icon);
        iv.setImageTintList(android.content.res.ColorStateList.valueOf(ctx.getColor(R.color.accent)));
        android.widget.LinearLayout.LayoutParams il = new android.widget.LinearLayout.LayoutParams(dp(20), dp(20));
        il.setMarginEnd(dp(7));
        b.addView(iv, il);
        TextView t = new TextView(ctx);
        t.setText(title);
        t.setTextColor(ctx.getColor(R.color.text));
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        t.setMaxLines(1);       // not setSingleLine: with it the text never counts as too wide, and never gets smaller
        // a narrow phone or big letters: a little smaller instead of cut
        t.setAutoSizeTextTypeUniformWithConfiguration(10, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        t.setGravity(android.view.Gravity.CENTER_VERTICAL);
        b.addView(t, new android.widget.LinearLayout.LayoutParams(0, dp(22), 1));
        if (count > 0) {
            TextView n = new TextView(ctx);
            n.setText(String.valueOf(count));
            n.setTextSize(12);
            n.setTextColor(ctx.getColor(R.color.text2));
            n.setPadding(dp(5), 0, 0, 0);
            b.addView(n, new android.widget.LinearLayout.LayoutParams(-2, -2));
        }
        b.setOnClickListener(x -> r.run());
        android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(0, -2, 1);
        if (row.getChildCount() > 0) lp.setMarginStart(dp(10));
        row.addView(b, lp);
        Fx.press(b);
    }

    private void bindChips(View v, Chips c) {
        android.widget.LinearLayout row = (android.widget.LinearLayout)
                ((android.widget.HorizontalScrollView) v).getChildAt(0);
        row.removeAllViews();
        if (c.selected >= 0) { bindPills(row, c); return; }
        for (int i = 0; i < c.labels.size(); i++) {
            TextView t = new TextView(ctx);
            t.setText(c.labels.get(i));
            t.setTextColor(ctx.getColor(R.color.text));
            t.setTextSize(13);
            t.setBackgroundResource(R.drawable.bg_pill);
            t.setPadding(dp(14), dp(8), dp(14), dp(8));
            final Runnable r = c.actions.get(i);
            t.setOnClickListener(x -> r.run());
            android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(-2, -2);
            lp.setMarginEnd(dp(8));
            row.addView(t, lp);
        }
    }

    /** Filter tabs in one track; the purple pill slides to the tapped one, then the list changes. */
    private void bindPills(android.widget.LinearLayout row, Chips c) {
        android.widget.FrameLayout track = new android.widget.FrameLayout(ctx);
        android.graphics.drawable.GradientDrawable tb = new android.graphics.drawable.GradientDrawable();
        tb.setColor(ctx.getColor(R.color.surface));
        tb.setCornerRadius(dp(22));
        track.setBackground(tb);
        track.setPadding(dp(4), dp(4), dp(4), dp(4));
        View pill = new View(ctx);
        pill.setBackgroundResource(R.drawable.bg_pill_on);
        track.addView(pill, new android.widget.FrameLayout.LayoutParams(0, dp(34)));
        android.widget.LinearLayout tabs = new android.widget.LinearLayout(ctx);
        track.addView(tabs, new android.widget.FrameLayout.LayoutParams(-2, dp(34)));
        List<TextView> views = new ArrayList<>();
        for (int i = 0; i < c.labels.size(); i++) {
            TextView t = new TextView(ctx);
            t.setText(c.labels.get(i));
            t.setTextSize(13);
            t.setGravity(android.view.Gravity.CENTER);
            t.setTextColor(ctx.getColor(i == c.selected ? R.color.text : R.color.text2));
            if (i == c.selected) t.setTypeface(null, android.graphics.Typeface.BOLD);
            t.setPadding(dp(14), 0, dp(14), 0);
            final int index = i;
            final Runnable r = c.actions.get(i);
            t.setOnClickListener(x -> {
                if (index == c.selected) return;
                for (int k = 0; k < views.size(); k++) {
                    views.get(k).setTextColor(ctx.getColor(k == index ? R.color.text : R.color.text2));
                    views.get(k).setTypeface(null, k == index ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
                }
                slide(pill, t, true);
                x.postDelayed(r, 230);
            });
            tabs.addView(t, new android.widget.LinearLayout.LayoutParams(-2, -1));
            views.add(t);
        }
        row.addView(track, new android.widget.LinearLayout.LayoutParams(-2, -2));
        final TextView sel = c.selected < views.size() ? views.get(c.selected) : null;
        if (sel != null) track.post(() -> slide(pill, sel, false));
    }

    private void slide(View pill, View target, boolean animate) {
        int x = target.getLeft(), w = target.getWidth();
        if (w == 0) return;
        if (!animate) {
            pill.setTranslationX(x);
            android.view.ViewGroup.LayoutParams lp = pill.getLayoutParams();
            lp.width = w;
            pill.setLayoutParams(lp);
            return;
        }
        int fromW = pill.getWidth();
        float fromX = pill.getTranslationX();
        android.animation.ValueAnimator va = android.animation.ValueAnimator.ofFloat(0f, 1f);
        va.setDuration(220);
        va.setInterpolator(new android.view.animation.DecelerateInterpolator());
        va.addUpdateListener(an -> {
            float f = (float) an.getAnimatedValue();
            pill.setTranslationX(fromX + (x - fromX) * f);
            android.view.ViewGroup.LayoutParams lp = pill.getLayoutParams();
            lp.width = Math.round(fromW + (w - fromW) * f);
            pill.setLayoutParams(lp);
        });
        va.start();
    }

    private void bindShelf(View v, Shelf s) {
        TextView title = v.findViewById(R.id.shelfTitle);
        title.setText(s.title);
        RecyclerView rv = v.findViewById(R.id.shelfList);
        // Giao diện Fragma: the row becomes a reel of overlapping posters (ReelDeck)
        boolean reel = Fragma.part(ctx, Fragma.LIBRARY);
        int cardW = reel ? ReelDeck.cardWidth(rv) : dp(124);
        rv.setAdapter(new RecyclerView.Adapter<MovieVH>() {
            @NonNull @Override
            public MovieVH onCreateViewHolder(@NonNull ViewGroup parent, int t) {
                View card = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_movie, parent, false);
                card.setLayoutParams(new RecyclerView.LayoutParams(cardW, -2));
                return new MovieVH(card);
            }
            @Override public void onBindViewHolder(@NonNull MovieVH h, int p) {
                Library.Entry e = s.items.get(p);
                h.itemView.setOnClickListener(x -> { if (!unveil(e, h)) listener.onEntry(e); });
                h.itemView.setOnLongClickListener(x -> { listener.onEntryLong(e); return true; });
                bindMovie(h, e);
            }
            @Override public int getItemCount() { return s.items.size(); }
        });
        ReelDeck.apply(rv, reel, cardW, title, s.title, s.items.size());
    }

    private void bindRow(RowVH h, Library.Entry e) {
        fragmaRow(h, e.type == Library.FOLDER || (e.file != null && e.file.isFolder()));
        if (e.type == Library.LINK || e.type == Library.LINKS) {
            h.name.setText(e.linkTitle);
            h.info.setText(e.type == Library.LINKS ? e.sharePass
                    : "mypikpak.com/s/" + e.shareId + (e.sharePass == null || e.sharePass.isEmpty() ? "" : "  ·  có mật khẩu"));
            h.icon.setImageResource(e.type == Library.LINKS ? R.drawable.ic_link : R.drawable.ic_globe);
            h.thumb.setVisibility(View.GONE);
            h.icon.setVisibility(View.VISIBLE);
            ImageLoader.load(h.thumb, null, ImageLoader.FULL, 0);
            return;
        }
        PikPakApi.PFile f = e.file;
        h.name.setText(f.name);
        h.info.setText(f.isFolder() ? "Thư mục" : App.humanSize(f.size));
        if (h.icon == null) return;   // folder tile
        h.icon.setImageResource(icon(f));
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

    /** Posters shown on purpose in discreet mode (#258: tap one to see just that one). */
    private static final java.util.Set<String> SHOWN = new java.util.HashSet<>();

    static void hideAgain() { SHOWN.clear(); }

    private boolean veiled(Library.Entry e) {
        return e.type == Library.MOVIE && Prefs.privacyMode(ctx) && !SHOWN.contains(e.key);
    }

    /** In discreet mode the first tap on a blurred movie shows it; returns true when it did. */
    private boolean unveil(Library.Entry e, RecyclerView.ViewHolder h) {
        if (!veiled(e) || !(h instanceof MovieVH)) return false;
        SHOWN.add(e.key);
        bindMovie((MovieVH) h, e);
        return true;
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
        boolean veil = veiled(e);
        if (veil) {
            // discreet: the code only, no title or names
            h.sub.setText(App.humanSize(e.totalSize()));
            if (h.title != null) h.title.setText("");
        }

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
        Fx.privacy(h.poster, veil);
    }

    /** File-type icon (Uicons, tinted with the colour set's accent) in place of emoji. */
    static int icon(PikPakApi.PFile f) {
        if (f.isFolder()) return R.drawable.ic_folder;
        if (f.isVideo()) return R.drawable.ic_play_circle;
        if (f.isAudio()) return R.drawable.ic_audio;
        if (f.isImage()) return R.drawable.ic_image;
        if (f.isSubtitle()) return R.drawable.ic_subtitles;
        if (f.isText() || f.ext().equals("pdf")) return R.drawable.ic_book;
        if (f.ext().matches("zip|rar|7z|tar|gz")) return R.drawable.ic_download;
        if (f.ext().equals("apk")) return R.drawable.ic_phone;
        return R.drawable.ic_paperclip;
    }

    static class Simple extends RecyclerView.ViewHolder {
        Simple(View v) { super(v); }
    }

    /**
     * Giao diện Fragma for folder and file rows (Folder Tree / Crystal Files, Fragma UI, MIT): frosted rounded rows,
     * the folder icon in a soft tile of the set's colour and an arrow into the folder. Off: the row as before.
     */
    private void fragmaRow(RowVH h, boolean folder) {
        View v = h.itemView;
        boolean on = Fragma.part(ctx, Fragma.FILES);
        Object was = v.getTag(R.id.name);
        if (!on && was == null) return;   // never styled: nothing to undo
        View chev = v.findViewWithTag("fragmaChevron");
        if (!on) {
            v.setTag(R.id.name, null);
            v.setBackgroundResource(R.drawable.bg_row);
            if (h.icon != null) h.icon.setBackground(null);
            if (chev != null) chev.setVisibility(View.GONE);
            v.setOnTouchListener(null);
            return;
        }
        v.setTag(R.id.name, Boolean.TRUE);
        v.setBackground(Fragma.frost(ctx, 16));
        if (h.icon != null) {
            if (folder) {
                android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
                g.setCornerRadius(dp(12));
                g.setColor(Fragma.alpha(Fragma.accent(ctx), 0.16f));
                h.icon.setBackground(g);
            } else {
                h.icon.setBackground(null);
            }
        }
        if (chev == null && v instanceof android.widget.LinearLayout
                && ((android.widget.LinearLayout) v).getOrientation() == android.widget.LinearLayout.HORIZONTAL) {
            ImageView c = new ImageView(ctx);
            c.setTag("fragmaChevron");
            c.setImageResource(R.drawable.ic_chevron_right);
            c.setImageTintList(android.content.res.ColorStateList.valueOf(Fragma.accent(ctx)));
            ((android.widget.LinearLayout) v).addView(c, new android.widget.LinearLayout.LayoutParams(dp(20), dp(20)));
            chev = c;
        }
        if (chev != null) chev.setVisibility(folder ? View.VISIBLE : View.GONE);
        Fragma.press(v);
    }

    static class RowVH extends RecyclerView.ViewHolder {
        final ImageView icon;
        final TextView name, info;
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
