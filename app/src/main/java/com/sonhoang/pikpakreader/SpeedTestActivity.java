package com.sonhoang.pikpakreader;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MenuItem;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;

import org.drinkless.tdlib.TdApi;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;
import java.util.Locale;

/**
 * "Đo tốc độ" (Settings): how fast a video comes from PikPak, the NAS or Telegram right now,
 * read for real from a file of the user's own, and which quality plays without waiting.
 * The gauge is #277 (Lucian UX/UI Prompt · MIT License (c) 2026 Seokwoooo).
 */
public class SpeedTestActivity extends AppCompatActivity {
    private static final int PIKPAK = 0, NAS = 1, TELEGRAM = 2;
    private static final long READ_MS = 10_000;
    private SpeedGauge gauge;
    private TextView num, phase, go, vPing, vSpeed, vFit, note;
    private LinearLayout tPing, tSpeed, tFit;
    private int source;
    private volatile int run;         // bumped to stop a test that is running

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.bg));
        MaterialToolbar bar = new MaterialToolbar(this);
        bar.setBackgroundColor(getColor(R.color.bg));
        root.addView(bar, new LinearLayout.LayoutParams(-1, Ui.dp(this, 56)));
        setSupportActionBar(bar);
        setTitle("Đo tốc độ");
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        PillTabs tabs = new PillTabs(this, new String[]{"PikPak", "NAS", "Telegram"}, getColor(R.color.accent));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, -2);
        tl.setMargins(Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 12));
        root.addView(tabs, tl);
        tabs.select(0, false);
        tabs.setOnPick(i -> { source = i; reset(); });

        FrameLayout card = new FrameLayout(this);
        GradientDrawable cg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF1E2450, 0xFF0D1024});
        cg.setCornerRadius(Ui.dp(this, 28));
        card.setBackground(cg);
        card.setClipToOutline(true);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, Ui.dp(this, 360));
        cl.setMargins(Ui.dp(this, 14), 0, Ui.dp(this, 14), 0);
        root.addView(card, cl);
        gauge = new SpeedGauge(this);
        FrameLayout.LayoutParams gl = new FrameLayout.LayoutParams(-1, Ui.dp(this, 230), Gravity.TOP);
        gl.topMargin = Ui.dp(this, 10);
        card.addView(gauge, gl);
        LinearLayout ro = new LinearLayout(this);
        ro.setOrientation(LinearLayout.VERTICAL);
        ro.setGravity(Gravity.CENTER_HORIZONTAL);
        num = Ui.text(this, "", 30, 0xFFEEF0FF);
        num.setTypeface(null, Typeface.BOLD);
        ro.addView(num);
        phase = Ui.text(this, "", 11, 0xFF9AA0D6);
        phase.setTypeface(null, Typeface.BOLD);
        phase.setLetterSpacing(0.06f);
        ro.addView(phase);
        FrameLayout.LayoutParams rl = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        rl.topMargin = Ui.dp(this, 150);
        card.addView(ro, rl);
        go = Ui.text(this, "ĐO", 17, 0xFFFFFFFF);
        go.setTypeface(null, Typeface.BOLD);
        go.setGravity(Gravity.CENTER);
        GradientDrawable gb = new GradientDrawable();
        gb.setShape(GradientDrawable.OVAL);
        gb.setColors(new int[]{0xFF4F46E5, 0xFF312E81});
        gb.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        gb.setGradientRadius(Ui.dp(this, 60));
        gb.setStroke(Ui.dp(this, 2), 0xFF22D3EE);
        go.setBackground(gb);
        go.setElevation(Ui.dp(this, 8));
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(Ui.dp(this, 94), Ui.dp(this, 94), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        bl.topMargin = Ui.dp(this, 108);
        card.addView(go, bl);
        go.setOnClickListener(v -> start());

        LinearLayout tiles = new LinearLayout(this);
        tPing = tile("PHẢN HỒI", 0xFFFACC15);
        tSpeed = tile("XEM TRỰC TIẾP", 0xFF22D3EE);
        tFit = tile("ĐỦ CHO", 0xFF7EE8C0);
        vPing = (TextView) tPing.getChildAt(1);
        vSpeed = (TextView) tSpeed.getChildAt(1);
        vFit = (TextView) tFit.getChildAt(1);
        tiles.addView(tPing, new LinearLayout.LayoutParams(0, Ui.dp(this, 66), 0.85f));
        tiles.addView(tSpeed, tileLp(1.15f));
        tiles.addView(tFit, tileLp(0.9f));
        FrameLayout.LayoutParams tsl = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        tsl.setMargins(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 12));
        card.addView(tiles, tsl);

        note = Ui.text(this, "", 13, getColor(R.color.text2));
        note.setPadding(Ui.dp(this, 20), Ui.dp(this, 14), Ui.dp(this, 20), 0);
        root.addView(note);
        setContentView(root);
        reset();
    }

    private LinearLayout.LayoutParams tileLp(float w) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 66), w);
        lp.setMarginStart(Ui.dp(this, 7));
        return lp;
    }

    private LinearLayout tile(String name, int color) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(Ui.dp(this, 14));
        g.setColor(0x0FFFFFFF);
        t.setBackground(g);
        t.setTag(color);
        TextView n = Ui.text(this, "●  " + name, 10, 0xFF9AA0D6);
        n.setTypeface(null, Typeface.BOLD);
        // the coloured dot: span set before the text goes in (a TextView keeps its own copy)
        android.text.SpannableString label = new android.text.SpannableString("●  " + name);
        label.setSpan(new android.text.style.ForegroundColorSpan(color), 0, 1, 0);
        n.setText(label);
        t.addView(n);
        TextView v = Ui.text(this, "–", 17, 0xFFEEF0FF);
        v.setTypeface(null, Typeface.BOLD);
        v.setPadding(0, Ui.dp(this, 3), 0, 0);
        t.addView(v);
        return t;
    }

    private void active(LinearLayout t) {
        for (LinearLayout x : new LinearLayout[]{tPing, tSpeed, tFit}) {
            GradientDrawable g = (GradientDrawable) x.getBackground();
            g.setStroke(x == t ? Ui.dp(this, 2) : 0, (int) x.getTag());
        }
    }

    private void reset() {
        run++;
        gauge.setNeedle(false);
        gauge.setValue(0);
        num.setText("");
        phase.setText("");
        vPing.setText("–");
        vSpeed.setText("–");
        vFit.setText("–");
        active(null);
        showGo("ĐO", true);
        String[] notes = {
                "Đọc thử 10 giây một video trong Drive PikPak của anh, như lúc xem trực tiếp.",
                "Đọc thử 10 giây một video trên NAS, ghi rõ đi đường mạng nhà hay Tailscale.",
                "Tải thử 10 giây một video trong Saved Messages (không lưu lại file)."};
        note.setText(notes[source]);
    }

    private void showGo(String label, boolean big) {
        go.setText(label);
        go.animate().cancel();
        go.setVisibility(android.view.View.VISIBLE);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) go.getLayoutParams();
        if (big) {
            lp.width = lp.height = Ui.dp(this, 94);
            lp.topMargin = Ui.dp(this, 108);
            ((GradientDrawable) go.getBackground()).setShape(GradientDrawable.OVAL);
            go.setTextSize(17);
        } else {
            lp.width = Ui.dp(this, 110);
            lp.height = Ui.dp(this, 32);
            lp.topMargin = Ui.dp(this, 222);
            GradientDrawable g = (GradientDrawable) go.getBackground();
            g.setShape(GradientDrawable.RECTANGLE);
            g.setCornerRadius(Ui.dp(this, 16));
            go.setTextSize(12);
        }
        go.setLayoutParams(lp);
        go.setScaleX(0.6f);
        go.setScaleY(0.6f);
        go.setAlpha(0f);
        go.animate().scaleX(1).scaleY(1).alpha(1).setDuration(450).setInterpolator(Fx.spring()).start();
    }

    // ---- the test ---------------------------------------------------------------------------------

    private interface Opener { InputStream open(long offset) throws Exception; }

    private static final class Target {
        Opener opener;
        long size;
        String label;
        long pingMs = -1;
    }

    private void start() {
        int my = ++run;
        go.animate().scaleX(0.2f).scaleY(0.2f).alpha(0).setDuration(250).withEndAction(() -> go.setVisibility(android.view.View.INVISIBLE)).start();
        gauge.setNeedle(true);
        phase.setText("ĐANG TÌM FILE ĐỂ ĐO");
        num.setText("…");
        active(tPing);
        int src = source;
        App.bg(() -> find(src), t -> {
            if (my != run) return;
            vPing.setText(t.pingMs >= 0 ? t.pingMs + " ms" : "–");
            phase.setText(t.label.toUpperCase(Locale.ROOT));
            active(tSpeed);
            measure(my, t);
        }, e -> {
            if (my != run) return;
            num.setText("");
            phase.setText("");
            active(null);
            gauge.setNeedle(false);
            Toasts.show(this, "Không đo được: " + App.errorText(e));
            showGo("Đo lại", true);
        });
    }

    /** Finds a file of the user's to read from, and the response time. */
    private Target find(int src) throws Exception {
        Target t = new Target();
        if (src == PIKPAK) {
            if (!App.api(this).isLoggedIn()) throw new Exception("chưa đăng nhập PikPak");
            PikPakApi.PFile best = null;
            for (Library.Entry e : MovieIndex.all(this)) {
                if (Stream.isNas(e) || (e.shareId != null && !e.shareId.isEmpty())) continue;
                for (PikPakApi.PFile v : e.videos) if (v.size > 200L * 1024 * 1024 && (best == null || v.size > best.size)) best = v;
                if (best != null && best.size > 1024L * 1024 * 1024) break;
            }
            if (best == null) throw new Exception("chưa biết video nào trong Drive: mở một thư mục phim trước");
            long t0 = System.currentTimeMillis();
            PikPakApi.PFile f = App.api(this).getFile(best.id);
            String link = f.bestLink(true);
            if (link == null || link.isEmpty()) throw new Exception("PikPak chưa cấp link cho video");
            t.pingMs = System.currentTimeMillis() - t0;
            t.size = f.size;
            t.label = "PikPak · xem trực tiếp";
            t.opener = off -> {
                HttpURLConnection c = (HttpURLConnection) new URL(link).openConnection();
                c.setRequestProperty("Range", "bytes=" + off + "-");
                c.setConnectTimeout(15000);
                c.setReadTimeout(15000);
                return c.getInputStream();
            };
            return t;
        }
        if (src == NAS) {
            List<Nas> all = Nas.all(this);
            if (all.isEmpty()) throw new Exception("chưa thêm NAS");
            Nas n = null;
            String path = null;
            long size = 0;
            for (Library.Entry e : MovieIndex.all(this)) {
                if (!Stream.isNas(e)) continue;
                for (PikPakApi.PFile v : e.videos) {
                    Nas m = Stream.nasOf(this, v);
                    if (m != null && v.nasPath != null && v.size > size) { n = m; path = v.nasPath; size = v.size; }
                }
            }
            if (n == null) {
                // nothing seen yet: the largest file in the first folders of the first NAS
                n = all.get(0);
                java.util.ArrayDeque<String> todo = new java.util.ArrayDeque<>();
                todo.add("");
                int seen = 0;
                while (!todo.isEmpty() && seen < 12) {
                    String p = todo.poll();
                    seen++;
                    for (NasFs.Item it : NasFs.list(n, p)) {
                        if (it.dir) todo.add(it.path);
                        else if (it.size > size) { size = it.size; path = it.path; }
                    }
                }
                if (path == null || size < 20L * 1024 * 1024) throw new Exception("không thấy file đủ lớn trên NAS để đo");
            }
            final Nas nas = n;
            final String p = path;
            long t0 = System.currentTimeMillis();
            NasFs.size(nas, p);
            t.pingMs = System.currentTimeMillis() - t0;
            t.size = size;
            String route = nas.route();
            t.label = "NAS " + nas.name + (route == null || route.isEmpty() ? "" : " · " + route);
            t.opener = off -> NasFs.open(nas, p, off);
            return t;
        }
        if (!Tg.ready()) throw new Exception("chưa đăng nhập Telegram");
        TdApi.SearchChatMessages q = new TdApi.SearchChatMessages();
        q.chatId = Tg.myId();
        q.query = "";
        q.fromMessageId = 0;
        q.offset = 0;
        q.limit = 30;
        q.filter = new TdApi.SearchMessagesFilterVideo();
        long t0 = System.currentTimeMillis();
        TdApi.Object r = Tg.call(q, 20_000);
        t.pingMs = System.currentTimeMillis() - t0;
        Tg.Media best = null;
        for (TdApi.Message m : ((TdApi.FoundChatMessages) r).messages) {
            Tg.Media x = Tg.media(m);
            if (x != null && x.file != null && !Tg.downloaded(x.file) && x.size() > 30L * 1024 * 1024
                    && (best == null || x.size() > best.size())) best = x;
        }
        if (best == null) throw new Exception("Saved Messages chưa có video nào (trên 30 MB, chưa tải về) để đo");
        LocalServer.Source s = Tg.source(best);
        t.size = best.size();
        t.label = "Telegram · Saved Messages";
        t.opener = s::open;
        final Tg.Media used = best;
        tgUsed = used;
        return t;
    }

    private Tg.Media tgUsed;

    /** Reads for 10 s from the middle of the file and shows the speed as it goes. */
    private void measure(int my, Target t) {
        long[] got = {0};
        long[] startAt = {0};
        float[] avg = {0};
        Thread th = new Thread(() -> {
            long off = t.size > 400L * 1024 * 1024 ? t.size / 3 : 0;
            if (tgUsed != null && source == TELEGRAM) off = 0;
            try (InputStream in = t.opener.open(off)) {
                byte[] b = new byte[64 * 1024];
                startAt[0] = System.currentTimeMillis();
                int n;
                while (my == run && System.currentTimeMillis() - startAt[0] < READ_MS && (n = in.read(b)) > 0) got[0] += n;
            } catch (Exception e) {
                if (got[0] == 0) runOnUiThread(() -> { if (my == run) { Toasts.show(this, "Không đọc được: " + App.errorText(e)); reset(); } });
            }
        }, "speed-test");
        th.start();
        long[] prevBytes = {0}, prevAt = {0};
        Runnable[] tick = new Runnable[1];
        tick[0] = () -> {
            if (my != run) return;
            long now = System.currentTimeMillis();
            if (startAt[0] > 0) {
                long dtMs = Math.max(1, now - (prevAt[0] == 0 ? startAt[0] : prevAt[0]));
                float inst = (got[0] - prevBytes[0]) * 8f / 1e6f / (dtMs / 1000f);
                prevBytes[0] = got[0];
                prevAt[0] = now;
                float total = got[0] * 8f / 1e6f / Math.max(0.2f, (now - startAt[0]) / 1000f);
                avg[0] = total;
                gauge.setValue(inst * 0.4f + total * 0.6f);
                num.setText(String.format(Locale.ROOT, "%.1f", total));
            }
            if (th.isAlive()) gauge.postDelayed(tick[0], 120);
            else done(my, avg[0]);
        };
        gauge.postDelayed(tick[0], 120);
    }

    private void done(int my, float mbps) {
        if (my != run) return;
        if (source == TELEGRAM && tgUsed != null) {
            // the test copy is not kept
            Tg.cancel(tgUsed.file);
            Tg.send(new TdApi.DeleteFile(tgUsed.file.id), r -> { }, e -> { });
        }
        gauge.setValue(0);
        vSpeed.setText(String.format(Locale.ROOT, "%.1f Mbps", mbps));
        // a typical stream: 4K about 40 Mbps, 1080p about 10, 720p about 5
        vFit.setText(mbps >= 45 ? "4K" : mbps >= 12 ? "1080p" : mbps >= 5 ? "720p" : "Tải tạm trước");
        num.setText(String.format(Locale.ROOT, "%.1f", mbps));
        phase.setText("ĐO XONG · MBPS");
        active(tFit);
        showGo("Đo lại", false);
    }

    @Override
    protected void onDestroy() {
        run++;
        super.onDestroy();
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) { finish(); return true; }
        return super.onOptionsItemSelected(item);
    }
}
