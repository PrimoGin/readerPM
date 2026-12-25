package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * #053 "Xem gì hôm nay?": a stack of movies not watched yet. Drag the top card right to play it,
 * left to skip; it tilts with the finger and a stamp darkens as it nears the edge.
 * Ported from Lucian UX/UI Prompt #053 · MIT License (c) 2026 Seokwoooo · https://lucianlabs.dev/uxui-prompt/
 */
public final class PickDeck {
    public interface OnPick { void pick(Library.Entry e); }

    private final Activity a;
    /** Library.Entry (PikPak, link, NAS) or Tg.Media (a Telegram video). */
    private final List<Object> all = new java.util.ArrayList<>();
    private List<Object> items = new java.util.ArrayList<>();
    private boolean tgLoaded, tgFinished;
    private LinearLayout chips;
    private final OnPick onPlay, onOpen;
    private final float d;
    private Dialog dialog;
    private FrameLayout stack;
    private int next;

    private PickDeck(Activity a, List<Library.Entry> items, OnPick onPlay, OnPick onOpen) {
        this.a = a;
        this.all.addAll(items);
        this.onPlay = onPlay;
        this.onOpen = onOpen;
        d = a.getResources().getDisplayMetrics().density;
    }

    public static void show(Activity a, List<Library.Entry> items, OnPick onPlay, OnPick onOpen) {
        new PickDeck(a, items, onPlay, onOpen).open();
    }

    private int dp(float v) { return Math.round(v * d); }

    private void open() {
        dialog = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(a.getColor(R.color.bg));
        col.setPadding(dp(18), dp(36), dp(18), dp(28));
        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = Ui.text(a, "Xem gì hôm nay?", 22, a.getColor(R.color.text));
        t.setTypeface(null, Typeface.BOLD);
        head.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        TextView close = Ui.text(a, "Đóng", 15, a.getColor(R.color.accent));
        close.setPadding(dp(12), dp(8), dp(4), dp(8));
        close.setOnClickListener(v -> dialog.dismiss());
        head.addView(close);
        col.addView(head);
        TextView hint = Ui.text(a, "Vuốt phải để phát, vuốt trái để bỏ qua. Chạm thẻ để xem chi tiết.", 13, a.getColor(R.color.text2));
        hint.setPadding(0, dp(4), 0, dp(14));
        col.addView(hint);
        // which sources the deck draws from
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        chips = new LinearLayout(a);
        hs.addView(chips);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, -2);
        cl.bottomMargin = dp(14);
        col.addView(hs, cl);
        stack = new FrameLayout(a);
        stack.setClipChildren(false);
        col.addView(stack, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout acts = new LinearLayout(a);
        acts.setGravity(Gravity.CENTER);
        acts.setPadding(0, dp(18), 0, 0);
        acts.addView(roundButton(R.drawable.ic_close, a.getColor(R.color.danger), a.getColor(R.color.surface2), () -> flingTop(-1)));
        View gap = new View(a);
        acts.addView(gap, new LinearLayout.LayoutParams(dp(48), 1));
        acts.addView(roundButton(R.drawable.ic_play_fill, a.getColor(R.color.on_accent), a.getColor(R.color.accent), () -> flingTop(1)));
        col.addView(acts);
        dialog.setContentView(col);
        if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawable(new ColorDrawable(a.getColor(R.color.bg)));
        dialog.show();
        deal();
        loadTelegram();
    }

    static final String TG = "telegram";

    private static String kindOf(Object o) { return o instanceof Library.Entry ? Where.kind((Library.Entry) o) : TG; }

    private static String keyOf(Object o) {
        if (o instanceof Library.Entry) return ((Library.Entry) o).key;
        Tg.Media m = (Tg.Media) o;
        return "tg_" + m.chatId + "_" + m.messageId;
    }

    /** Telegram videos from the chosen chats (Saved Messages by default), shuffled into the deck. */
    private void loadTelegram() {
        if (tgLoaded || !Tg.ready()) return;
        tgLoaded = true;
        java.util.Set<Long> chats = tgChats(a);
        if (chats.isEmpty()) { tgFinished = true; return; }
        int[] left = {chats.size()};
        List<Object> got = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        for (long id : chats) {
            org.drinkless.tdlib.TdApi.SearchChatMessages q = new org.drinkless.tdlib.TdApi.SearchChatMessages();
            q.chatId = id;
            q.query = "";
            q.fromMessageId = 0;
            q.offset = 0;
            q.limit = 60;
            q.filter = new org.drinkless.tdlib.TdApi.SearchMessagesFilterVideo();
            Tg.send(q, r -> {
                for (org.drinkless.tdlib.TdApi.Message m : ((org.drinkless.tdlib.TdApi.FoundChatMessages) r).messages) {
                    Tg.Media x = Tg.media(m);
                    if (x != null && x.file != null && x.kind == Tg.Media.VIDEO && !Prefs.isWatched(a, keyOf(x))) got.add(x);
                }
                if (--left[0] == 0) tgDone(got);
            }, e -> { if (--left[0] == 0) tgDone(got); });
        }
    }

    private void tgDone(List<Object> got) {
        App.MAIN.post(() -> tgDoneMain(got));
    }

    private void tgDoneMain(List<Object> got) {
        tgFinished = true;
        if (!dialog.isShowing()) return;
        if (got.isEmpty()) { if (stack.getChildCount() == 0) deal(); else renderChips(); return; }
        java.util.Random rnd = new java.util.Random();
        for (Object o : got) all.add(rnd.nextInt(all.size() + 1), o);
        if (Where.deckUses(a, TG) && stack.getChildCount() == 0) deal(); else renderChips();
    }

    /** The Telegram chats the deck reads videos from. */
    static java.util.Set<Long> tgChats(android.content.Context c) {
        java.util.Set<Long> out = new java.util.LinkedHashSet<>();
        for (String s : c.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE)
                .getStringSet("deck_tg_chats", new java.util.HashSet<>())) {
            try { out.add(Long.parseLong(s)); } catch (Exception ignored) { }
        }
        if (out.isEmpty() && Tg.myId() != 0) out.add(Tg.myId());   // Saved Messages
        return out;
    }

    private void pickChats() {
        List<org.drinkless.tdlib.TdApi.Chat> chats = new java.util.ArrayList<>(Tg.mainChats());
        java.util.Set<Long> on = tgChats(a);
        Ui.Sheet sh = new Ui.Sheet(a).title("Lấy video Telegram từ các chat");
        int n = 0;
        for (org.drinkless.tdlib.TdApi.Chat ch : chats) {
            if (n++ >= 60) break;
            sh.check(0, Tg.title(ch), Tg.isChannel(ch) ? "Kênh" : Tg.isGroup(ch) ? "Nhóm" : "Chat riêng", on.contains(ch.id), v -> {
                java.util.Set<String> ids = new java.util.HashSet<>();
                for (long x : tgChats(a)) ids.add(String.valueOf(x));
                if (v) ids.add(String.valueOf(ch.id)); else ids.remove(String.valueOf(ch.id));
                a.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE).edit().putStringSet("deck_tg_chats", ids).apply();
                // reload the Telegram cards with the new chats
                for (int i = all.size() - 1; i >= 0; i--) if (all.get(i) instanceof Tg.Media) all.remove(i);
                tgLoaded = false;
                tgFinished = false;
                loadTelegram();
            });
        }
        sh.show();
    }

    private void deal() {
        items = new java.util.ArrayList<>();
        for (Object e : all) if (Where.deckUses(a, kindOf(e))) items.add(e);
        if (items.size() > 60) items = new java.util.ArrayList<>(items.subList(0, 60));
        next = 0;
        stack.removeAllViews();
        renderChips();
        for (int i = 0; i < 3; i++) addCard();
        layout(false);
        boolean waiting = Where.deckUses(a, TG) && Tg.ready() && !tgFinished;
        if (items.isEmpty() && !waiting) Toasts.show(a, "Không có phim chưa xem trong các nguồn đang bật");
    }

    private void renderChips() {
        chips.removeAllViews();
        for (String k : new String[]{Where.PIKPAK, Where.SHARE, Where.NAS, TG}) {
            int n = 0;
            for (Object e : all) if (k.equals(kindOf(e))) n++;
            if (n == 0 && !(TG.equals(k) && Tg.ready())) continue;
            boolean on = Where.deckUses(a, k);
            String label = TG.equals(k) ? "Telegram" : Where.kindLabel(k);
            TextView c = Ui.text(a, (on ? "✓  " : "") + label + " · " + n, 13,
                    on ? Color.WHITE : a.getColor(R.color.text2));
            c.setTypeface(null, Typeface.BOLD);
            c.setPadding(dp(14), dp(7), dp(14), dp(7));
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(16));
            if (on) g.setColor(a.getColor(R.color.accent));
            else { g.setColor(a.getColor(R.color.surface2)); }
            c.setBackground(g);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = dp(8);
            c.setOnClickListener(v -> {
                Where.setDeckUses(a, k, !on);
                Fx.press(v);
                deal();
            });
            chips.addView(c, lp);
            if (TG.equals(k)) {
                TextView pick = Ui.text(a, "Chọn chat…", 13, a.getColor(R.color.accent));
                pick.setTypeface(null, Typeface.BOLD);
                pick.setPadding(dp(6), dp(7), dp(14), dp(7));
                pick.setOnClickListener(v -> pickChats());
                chips.addView(pick, lp);
            }
        }
    }

    private View roundButton(int icon, int color, int bg, Runnable r) {
        android.widget.ImageView b = new android.widget.ImageView(a);
        b.setImageResource(icon);
        b.setImageTintList(android.content.res.ColorStateList.valueOf(color));
        b.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
        b.setPadding(dp(19), dp(19), dp(19), dp(19));
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(bg);
        b.setBackground(g);
        b.setElevation(dp(4));
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(62), dp(62)));
        b.setOnClickListener(v -> { Fx.press(v); r.run(); });
        return b;
    }

    /** Adds the next movie underneath the others. */
    private void addCard() {
        if (next >= items.size()) return;
        Object item = items.get(next++);
        FrameLayout card = new FrameLayout(a);
        card.setTag(item);
        Library.Entry e = item instanceof Library.Entry ? (Library.Entry) item : null;
        Tg.Media tg = item instanceof Tg.Media ? (Tg.Media) item : null;
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(a.getColor(R.color.surface2));
        bg.setCornerRadius(dp(22));
        card.setBackground(bg);
        card.setClipToOutline(true);
        card.setElevation(dp(6));
        ImageView img = new ImageView(a);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        card.addView(img, new FrameLayout.LayoutParams(-1, -1));
        MovieMeta m = e == null || e.code == null ? null : MetaFetcher.cached(a, e.code);
        if (tg != null) Tg.image(img, tg.thumb, tg.mini, 900);
        else if (m != null && !m.cover.isEmpty()) ImageLoader.load(img, m.cover, ImageLoader.POSTER, 900);
        else ImageLoader.load(img, e.thumbnail(), ImageLoader.FULL, 700);
        boolean veil = Prefs.privacyMode(a);
        Fx.privacy(img, veil);
        View shade = new View(a);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0, 0, 0xE6000000}));
        card.addView(shade, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout txt = new LinearLayout(a);
        txt.setOrientation(LinearLayout.VERTICAL);
        txt.setPadding(dp(18), 0, dp(18), dp(18));
        TextView code = Ui.text(a, tg != null ? tg.title() : e.name(), tg != null ? 18 : 24, Color.WHITE);
        code.setMaxLines(2);
        code.setTypeface(null, Typeface.BOLD);
        txt.addView(code);
        String sub;
        if (tg != null) {
            org.drinkless.tdlib.TdApi.Chat ch = Tg.CHATS.get(tg.chatId);
            sub = "Telegram · " + (ch == null ? "" : Tg.title(ch)) + " · " + App.humanSize(tg.size());
        } else {
            sub = (!veil && m != null ? m.displayTitle() + "\n" : "") + Where.label(a, e, null) + " · " + App.humanSize(e.totalSize());
        }
        TextView s = Ui.text(a, sub, 13, 0xCCFFFFFF);
        s.setMaxLines(2);
        txt.addView(s);
        card.addView(txt, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        card.addView(stamp("PHÁT", 0xFF35D07F, -12, Gravity.TOP | Gravity.START));
        card.addView(stamp("BỎ QUA", 0xFFFF4D6D, 12, Gravity.TOP | Gravity.END));
        stack.addView(card, 0, new FrameLayout.LayoutParams(-1, -1));
        drag(card);
    }

    private TextView stamp(String s, int color, float rot, int gravity) {
        TextView t = Ui.text(a, s, 20, color);
        t.setTypeface(null, Typeface.BOLD);
        GradientDrawable g = new GradientDrawable();
        g.setStroke(dp(3), color);
        g.setCornerRadius(dp(8));
        t.setBackground(g);
        t.setPadding(dp(10), dp(2), dp(10), dp(2));
        t.setRotation(rot);
        t.setAlpha(0);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, gravity);
        lp.setMargins(dp(20), dp(24), dp(20), 0);
        t.setLayoutParams(lp);
        return t;
    }

    /** The cards under the top one sit a little lower and smaller. */
    private void layout(boolean animate) {
        int n = stack.getChildCount();
        for (int i = 0; i < n; i++) {
            View c = stack.getChildAt(n - 1 - i);   // 0 = top
            float ty = dp(12) * i, sc = 1 - 0.05f * i;
            if (animate) c.animate().translationY(ty).scaleX(sc).scaleY(sc).setDuration(380).setInterpolator(Fx.spring()).start();
            else { c.setTranslationY(ty); c.setScaleX(sc); c.setScaleY(sc); }
        }
    }

    private View top() { return stack.getChildCount() == 0 ? null : stack.getChildAt(stack.getChildCount() - 1); }

    private void stamps(View card, float dx) {
        if (!(card instanceof ViewGroup)) return;
        ViewGroup g = (ViewGroup) card;
        float k = dx / dp(110);
        g.getChildAt(g.getChildCount() - 2).setAlpha(Math.max(0, Math.min(1, k)));
        g.getChildAt(g.getChildCount() - 1).setAlpha(Math.max(0, Math.min(1, -k)));
    }

    private void drag(View card) {
        float[] start = new float[2];
        boolean[] moved = new boolean[1];
        card.setOnTouchListener((v, ev) -> {
            if (v != top()) return false;
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    start[0] = ev.getRawX();
                    start[1] = ev.getRawY();
                    moved[0] = false;
                    v.animate().cancel();
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = ev.getRawX() - start[0], dy = ev.getRawY() - start[1];
                    if (Math.abs(dx) > dp(6) || Math.abs(dy) > dp(6)) moved[0] = true;
                    v.setTranslationX(dx);
                    v.setTranslationY(dy * 0.3f);
                    v.setRotation(dx / dp(18));
                    stamps(v, dx);
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    float dx = ev.getRawX() - start[0];
                    if (!moved[0] && ev.getActionMasked() == MotionEvent.ACTION_UP) {
                        Object o = v.getTag();
                        dialog.dismiss();
                        if (o instanceof Library.Entry) onOpen.pick((Library.Entry) o);
                        else openChat((Tg.Media) o);
                        return true;
                    }
                    if (Math.abs(dx) > dp(110)) fling(v, Math.signum(dx));
                    else {
                        v.animate().translationX(0).translationY(0).rotation(0).setDuration(380).setInterpolator(Fx.spring()).start();
                        stamps(v, 0);
                    }
                    return true;
                }
            }
            return false;
        });
    }

    private void flingTop(int dir) {
        View v = top();
        if (v != null) fling(v, dir);
    }

    private void fling(View v, float dir) {
        Object o = v.getTag();
        stamps(v, dir * dp(120));
        v.setOnTouchListener(null);
        v.animate().translationX(dir * stack.getWidth() * 1.4f).rotation(dir * 25).setDuration(320)
                .setInterpolator(Fx.inOut()).withEndAction(() -> {
                    stack.removeView(v);
                    if (a.isFinishing() || a.isDestroyed()) return;   // left the screen during the 320 ms fling
                    if (dir > 0) {
                        dialog.dismiss();
                        if (o instanceof Library.Entry) onPlay.pick((Library.Entry) o);
                        else playTg((Tg.Media) o);
                        return;
                    }
                    addCard();
                    layout(true);
                    if (stack.getChildCount() == 0) {
                        Toasts.show(a, "Hết phim chưa xem trong các nguồn đang bật");
                        dialog.dismiss();
                    }
                }).start();
    }

    private void playTg(Tg.Media m) {
        Stream.play(a, Tg.source(m), m.title(), keyOf(m), null);
    }

    private void openChat(Tg.Media m) {
        a.startActivity(new android.content.Intent(a, TgChatActivity.class).putExtra("chat", m.chatId).putExtra("tab", 1));
    }
}
