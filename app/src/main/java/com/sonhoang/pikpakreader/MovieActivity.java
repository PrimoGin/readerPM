package com.sonhoang.pikpakreader;

import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.chip.ChipGroup;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Movie page: cover, code, title, play, versions, studio/label/tags, actresses, sample images. */
public class MovieActivity extends BaseActivity {

    private Library.Entry entry;
    private MovieMeta meta;
    /** Subtitle picked with "Phụ đề"; null = automatic (first one found). */
    private PikPakApi.PFile chosenSub;

    private ImageView heroImage, saveIcon, watchedIcon;
    private TextView heroPlaceholder, code, title, metaLine, metaBadge, play, resumeHint, size, source,
            saveLabel, watchedLabel;
    private LinearLayout versions, details;
    private View busy;
    private boolean titleExpanded = false;
    /** Copy made by "Lưu rồi phát" in this visit; asked about deletion when the player closes. */
    private PikPakApi.PFile tempCopy;
    private boolean playerOpen = false;
    /** Video played from "Tải tạm": asked about deleting it from the phone when the player closes. */
    private PikPakApi.PFile localOpen;
    private final java.util.Map<String, TextView> tempButtons = new java.util.HashMap<>();
    private TextView tempMain;
    private ImageView ribbon;
    private ImageView heart;
    private boolean heroVeiled;
    private LinearLayout stars;
    private long lastHave = -1;

    /** #016 / actor chips: a movie chosen in the actor's list opens on its own page. */
    private final androidx.activity.result.ActivityResultLauncher<Intent> actorSearch = registerForActivityResult(
            new androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(), r -> {
                if (r.getResultCode() != RESULT_OK || r.getData() == null) return;
                try {
                    Library.Entry e = Library.fromSaved(new org.json.JSONObject(r.getData().getStringExtra("entry")));
                    if (e == null) return;
                    PikPakApi.Share sh = e.shareId != null && !e.shareId.isEmpty() ? new PikPakApi.Share(e.shareId, e.sharePass) : null;
                    startActivity(new Intent(this, MovieActivity.class).putExtra("entry", e).putExtra("share", sh));
                } catch (Exception ex) { toast(App.errorText(ex)); }
            });

    /** #022: a round heart on the cover; filled and red when the movie is in the saved list. */
    private void addHeart() {
        if (!(ribbon.getParent() instanceof FrameLayout)) return;
        FrameLayout hero = (FrameLayout) ribbon.getParent();
        ribbon.setVisibility(View.GONE);
        heart = new ImageView(this);
        heart.setPadding(dp(14), dp(14), dp(14), dp(14));
        heart.setContentDescription("Yêu thích");
        heart.setElevation(dp(6));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(52), dp(52), Gravity.BOTTOM | Gravity.END);
        lp.rightMargin = dp(18);
        lp.bottomMargin = dp(70);
        hero.addView(heart, lp);
        heart.setOnClickListener(v -> {
            boolean was = Prefs.isSaved(this, entry.key);
            toggleSaved();
            Fx.popScale(heart);
            if (!was) Fx.burst(heart);
        });
    }

    /** #016: the user's own stars, kept on the phone. */
    private void addStars() {
        if (!(title.getParent() instanceof LinearLayout)) return;
        LinearLayout col = (LinearLayout) title.getParent();
        stars = new LinearLayout(this);
        stars.setGravity(Gravity.CENTER);
        for (int i = 1; i <= 5; i++) {
            final int n = i;
            ImageView st = new ImageView(this);
            st.setPadding(dp(3), dp(3), dp(3), dp(3));
            st.setContentDescription(n + " sao");
            st.setOnClickListener(v -> {
                int now = Prefs.rating(this, entry.key) == n ? 0 : n;
                Prefs.setRating(this, entry.key, now);
                renderStars(true);
            });
            stars.addView(st, new LinearLayout.LayoutParams(dp(32), dp(32)));
        }
        TextView label = Ui.text(this, "", 12, getColor(R.color.text2));
        label.setPadding(dp(8), 0, 0, 0);
        stars.addView(label);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        col.addView(stars, col.indexOfChild(title) + 1, lp);
        renderStars(false);
        // where the files are: PikPak (with the folder), a share link, or a NAS
        LinearLayout where = Where.badge(this, entry, share);
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(-2, -2);
        wl.gravity = Gravity.CENTER_HORIZONTAL;
        wl.topMargin = dp(8);
        col.addView(where, col.indexOfChild(stars) + 1, wl);
        PikPakApi.PFile first = entry.videos.get(0);
        if (share == null && Where.PIKPAK.equals(Where.kind(entry)) && first.parentId != null) {
            TextView wt = (TextView) where.getTag();
            App.bg(() -> api().folderPath(first.parentId), p -> {
                if (!isFinishing()) wt.setText("PikPak · " + (p.isEmpty() ? "thư mục gốc" : p));
            }, e -> { });
        }
    }

    private void renderStars(boolean animate) {
        if (stars == null) return;
        int r = Prefs.rating(this, entry.key);
        for (int i = 0; i < 5; i++) {
            ImageView st = (ImageView) stars.getChildAt(i);
            st.setImageResource(i < r ? R.drawable.ic_star : R.drawable.ic_star_border);
            st.setImageTintList(android.content.res.ColorStateList.valueOf(i < r ? 0xFFFFB54D : getColor(R.color.hint)));
            if (animate && i < r && !Fx.reduced(this)) {
                st.setScaleX(0.6f);
                st.setScaleY(0.6f);
                st.animate().scaleX(1).scaleY(1).setStartDelay(i * 45L).setDuration(380).setInterpolator(Fx.pop()).start();
            }
        }
        ((TextView) stars.getChildAt(5)).setText(r == 0 ? "Đánh giá của bạn" : r + "/5");
    }
    private com.google.android.material.tabs.TabLayout sectionTabs;
    private final List<View> sectionTargets = new ArrayList<>();
    private boolean tabsFromCode = false;

    private final androidx.activity.result.ActivityResultLauncher<Intent> subSearch = registerForActivityResult(
            new androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(), r -> {
                LocalSubs.attach(this, entry);
                if (r.getResultCode() == RESULT_OK && r.getData() != null) {
                    String id = r.getData().getStringExtra("subId");
                    for (PikPakApi.PFile s : entry.subs) if (s.id.equals(id)) chosenSub = s;
                }
                renderVersions();
            });

    private void searchSubtitles() {
        String c = Prefs.metaCode(this, entry);
        subSearch.launch(new Intent(this, SubtitleSearchActivity.class)
                .putExtra("code", c != null ? c : entry.name())
                .putExtra("movieKey", entry.key));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        entry = (Library.Entry) getIntent().getSerializableExtra("entry");
        share = (PikPakApi.Share) getIntent().getSerializableExtra("share");
        if (entry == null || entry.videos.isEmpty()) { finish(); return; }
        setContentView(R.layout.activity_movie);

        heroImage = findViewById(R.id.heroImage);
        heroPlaceholder = findViewById(R.id.heroPlaceholder);
        code = findViewById(R.id.code);
        title = findViewById(R.id.title);
        metaLine = findViewById(R.id.metaLine);
        metaBadge = findViewById(R.id.metaBadge);
        play = findViewById(R.id.play);
        resumeHint = findViewById(R.id.resumeHint);
        size = findViewById(R.id.size);
        source = findViewById(R.id.source);
        versions = findViewById(R.id.versions);
        details = findViewById(R.id.details);
        busy = findViewById(R.id.busy);
        saveIcon = findViewById(R.id.actSaveIcon);
        saveLabel = findViewById(R.id.actSaveLabel);
        watchedIcon = findViewById(R.id.actWatchedIcon);
        watchedLabel = findViewById(R.id.actWatchedLabel);

        findViewById(R.id.back).setOnClickListener(v -> finish());
        play.setOnClickListener(v -> PlayerLauncher.play(this, entry, entry.videos.get(0), null, chosenSub));
        findViewById(R.id.actSave).setOnClickListener(v -> toggleSaved());
        tempMain = findViewById(R.id.tempMain);
        ribbon = findViewById(R.id.ribbon);
        sectionTabs = findViewById(R.id.sectionTabs);
        ribbon.setOnClickListener(v -> {
            toggleSaved();
            ribbon.setTranslationY(-dp(18));
            ribbon.animate().translationY(0).setDuration(380)
                    .setInterpolator(new android.view.animation.OvershootInterpolator(2.2f)).start();
        });
        tempMain.setOnClickListener(v -> tempClick(entry.videos.get(0)));
        addHeart();
        addStars();
        findViewById(R.id.playMore).setOnClickListener(v -> PlayerLauncher.choosePlayer(this,
                p -> PlayerLauncher.play(this, entry, entry.videos.get(0), p, chosenSub)));
        sectionTabs.addOnTabSelectedListener(new com.google.android.material.tabs.TabLayout.OnTabSelectedListener() {
            @Override public void onTabSelected(com.google.android.material.tabs.TabLayout.Tab t) { if (!tabsFromCode) jumpTo(t.getPosition()); }
            @Override public void onTabUnselected(com.google.android.material.tabs.TabLayout.Tab t) { }
            @Override public void onTabReselected(com.google.android.material.tabs.TabLayout.Tab t) { jumpTo(t.getPosition()); }
        });
        findViewById(R.id.actWatched).setOnClickListener(v -> {
            Prefs.setWatched(this, entry.key, !Prefs.isWatched(this, entry.key));
            renderMarks();
        });
        findViewById(R.id.actManage).setOnClickListener(v -> manageMenu());
        title.setOnClickListener(v -> {
            titleExpanded = !titleExpanded;
            title.setMaxLines(titleExpanded ? 20 : 2);
        });

        LocalSubs.attach(this, entry);
        bindBasics();
        loadMeta(false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (entry != null) renderMarks();
        if (playerOpen && tempCopy != null) {
            playerOpen = false;
            askDeleteTemp();
        }
        if (localOpen != null) {
            final PikPakApi.PFile v = localOpen;
            localOpen = null;
            new AlertDialog.Builder(this)
                    .setTitle("Xoá bản tạm trên máy?")
                    .setMessage(v.name + "\n" + App.humanSize(MediaCache.cachedBytes(this, v.id, v.size)) + " trên máy")
                    .setPositiveButton("Xoá", (d, w) -> {
                        MediaCache.remove(this, v.id);
                        Prefs.removeOffline(this, v.id);
                        toast("Đã xoá bản tạm");
                        App.MAIN.postDelayed(this::renderVersions, 400);
                    })
                    .setNegativeButton("Giữ lại", null)
                    .show();
        }
        if (entry != null) for (PikPakApi.PFile v : entry.videos) watchTemp(v);
    }

    @Override
    protected void onBusy(boolean b) {
        if (busy != null) busy.setVisibility(b ? View.VISIBLE : View.GONE);
    }

    // ------------------------------------------------------------------ basics (no metadata needed)

    private void bindBasics() {
        code.setText(entry.name());
        heroPlaceholder.setText(entry.name());
        PikPakApi.PFile first = entry.videos.get(0);
        title.setText(entry.code != null ? Library.stripExt(first.name) : "");
        title.setVisibility(entry.code != null ? View.VISIBLE : View.GONE);
        size.setText(App.humanSize(entry.totalSize())
                + (entry.videos.size() > 1 ? "  ·  " + entry.videos.size() + " bản" : ""));
        List<String> tags = JavCode.fileTags(first.name);
        metaBadge.setVisibility(tags.isEmpty() ? View.GONE : View.VISIBLE);
        if (!tags.isEmpty()) metaBadge.setText(tags.get(0));
        metaLine.setText(first.durationSec > 0 ? (first.durationSec / 60) + " phút" : "");
        ImageLoader.load(heroImage, entry.thumbnail(), ImageLoader.FULL, 1200);
        // discreet mode (the eye in the Library): the cover stays blurred until tapped
        heroVeiled = Prefs.privacyMode(this);
        Fx.privacy(heroImage, heroVeiled);
        heroImage.setOnClickListener(v -> {
            if (!heroVeiled) return;
            heroVeiled = false;
            Fx.privacy(heroImage, false);
        });
        renderVersions();
        renderMarks();
    }

    /** Tabs that jump to the parts of the page (versions, info, actors, pictures). */
    private void buildSectionTabs() {
        tabsFromCode = true;
        sectionTabs.removeAllTabs();
        sectionTargets.clear();
        addSection("Phiên bản", findViewById(R.id.versionsTitle));
        View info = null, actors = null, pics = null;
        for (int i = 0; i < details.getChildCount(); i++) {
            View c = details.getChildAt(i);
            Object tag = c.getTag();
            if (info == null && !"actors".equals(tag) && !"pics".equals(tag)) info = c;
            if ("actors".equals(tag)) actors = c;
            if ("pics".equals(tag)) pics = c;
        }
        addSection("Thông tin", info);
        addSection("Diễn viên", actors);
        addSection("Ảnh", pics);
        sectionTabs.setVisibility(sectionTargets.size() > 1 ? View.VISIBLE : View.GONE);
        tabsFromCode = false;
    }

    private void addSection(String name, View target) {
        if (target == null) return;
        sectionTargets.add(target);
        sectionTabs.addTab(sectionTabs.newTab().setText(name), false);
    }

    private void jumpTo(int i) {
        if (i < 0 || i >= sectionTargets.size()) return;
        androidx.core.widget.NestedScrollView sc = findViewById(R.id.scroll);
        android.graphics.Rect r = new android.graphics.Rect();
        View t = sectionTargets.get(i);
        t.getDrawingRect(r);
        ((android.view.ViewGroup) sc.getChildAt(0)).offsetDescendantRectToMyCoords(t, r);
        sc.smoothScrollTo(0, Math.max(0, r.top - dp(70)));
    }

    /** Text and fill of the big "Tải tạm" button (first version). */
    private void refreshTemp(PikPakApi.PFile v) {
        TextView b = tempButtons.get(v.id);
        if (b != null) b.setText(tempLabel(v));
        if (tempMain == null || entry == null || !entry.videos.get(0).id.equals(v.id)) return;
        String label = tempLabel(v).replace("Đã tải tạm ✓", "✓ Offline");
        tempMain.setText(label);
        long have;
        long[] p = MediaCache.progress(v.id);
        if (MediaCache.isRunning(v.id) && p != null && p[1] > 0) have = p[0] * 10000 / p[1];
        else have = v.size > 0 ? Math.min(10000, MediaCache.cachedBytes(this, v.id, v.size) * 10000 / v.size) : 0;
        android.graphics.drawable.Drawable bg = tempMain.getBackground();
        if (bg instanceof android.graphics.drawable.LayerDrawable) {
            android.graphics.drawable.Drawable clip = ((android.graphics.drawable.LayerDrawable) bg)
                    .findDrawableByLayerId(android.R.id.progress);
            if (clip != null) clip.setLevel((int) have);
        }
        // #004: the bar fills the button; when it is full the button pops once
        if (lastHave >= 0 && lastHave < 10000 && have >= 10000) Fx.popScale(tempMain);
        lastHave = have;
    }

    private void renderMarks() {
        boolean saved = Prefs.isSaved(this, entry.key);
        if (ribbon != null) ribbon.setImageTintList(android.content.res.ColorStateList.valueOf(
                saved ? getColor(R.color.accent) : 0x66FFFFFF));
        saveIcon.setImageResource(saved ? R.drawable.ic_bookmark : R.drawable.ic_bookmark_border);
        if (heart != null) {
            heart.setImageResource(saved ? R.drawable.ic_favorite : R.drawable.ic_favorite_border);
            heart.setImageTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
            GradientDrawable hb = new GradientDrawable();
            hb.setShape(GradientDrawable.OVAL);
            hb.setColor(saved ? 0xFFFF4D6D : 0x99000000);
            heart.setBackground(hb);
        }
        saveLabel.setText(saved ? "Đã lưu" : "Danh sách");
        boolean watched = Prefs.isWatched(this, entry.key);
        watchedIcon.setImageResource(watched ? R.drawable.ic_check_circle : R.drawable.ic_check_circle_outline);
        watchedIcon.setColorFilter(getColor(watched ? R.color.green : R.color.text));
        watchedLabel.setText(watched ? "Đã xem" : "Đánh dấu đã\nxem");
        long pos = Prefs.resumeMs(this, entry.videos.get(0).id);
        if (pos > 0) {
            Ui.lead(play, R.drawable.ic_play_circle, getColor(R.color.accent), 26, "Tiếp tục xem");
            resumeHint.setText("Từ " + time(pos) + "  ·  bấm giữ nút để xem từ đầu");
            resumeHint.setVisibility(View.VISIBLE);
            play.setOnLongClickListener(v -> {
                Prefs.clearResume(this, entry.videos.get(0).id);
                PlayerLauncher.play(this, entry, entry.videos.get(0), null, chosenSub);
                return true;
            });
        } else {
            Ui.lead(play, R.drawable.ic_play_circle, getColor(R.color.accent), 26, "Phát");
            resumeHint.setVisibility(View.GONE);
            play.setOnLongClickListener(null);
        }
    }

    private void toggleSaved() {
        boolean saved = Prefs.isSaved(this, entry.key);
        Prefs.setSaved(this, entry.key, Library.toSaved(entry, meta, share), !saved);
        toast(saved ? "Đã bỏ khỏi Danh sách" : "Đã thêm vào Danh sách");
        renderMarks();
    }

    // ------------------------------------------------------------------ versions

    private void renderVersions() {
        versions.removeAllViews();
        findViewById(R.id.versionsTitle).setVisibility(View.VISIBLE);
        for (PikPakApi.PFile v : entry.videos) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundResource(R.drawable.bg_card);
            card.setPadding(dp(12), dp(12), dp(12), dp(12));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = dp(10);

            ChipGroup buttons = new ChipGroup(this);
            buttons.setChipSpacingHorizontal(dp(8));
            buttons.setChipSpacingVertical(dp(8));
            buttons.addView(button("Xem bản này", R.drawable.ic_play, true,
                    x -> PlayerLauncher.play(this, entry, v, null, chosenSub)));
            buttons.addView(button(chosenSub == null ? "Phụ đề" : "Phụ đề ✓", R.drawable.ic_subtitles, false,
                    x -> chooseSubtitle()));
            buttons.addView(button("Tải về", R.drawable.ic_download, false, x -> resolve(v, this::download)));
            buttons.addView(button("Phát bằng…", R.drawable.ic_open_in_new, false,
                    x -> PlayerLauncher.choosePlayer(this, p -> PlayerLauncher.play(this, entry, v, p, chosenSub))));
            buttons.addView(button("Link", R.drawable.ic_link, false, x -> resolve(v, f -> {
                copyLink(f);
                TextView tv = (TextView) x;
                tv.setText("Đã chép ✓");
                tv.setScaleX(0.9f);
                tv.setScaleY(0.9f);
                tv.animate().scaleX(1f).scaleY(1f).setDuration(220).start();
                tv.postDelayed(() -> tv.setText("Link"), 1600);
            })));
            if (share != null) {
                buttons.addView(button("Lưu rồi phát", R.drawable.ic_download, false, x -> saveThenPlay(v)));
            }
            TextView temp = button(tempLabel(v), R.drawable.ic_download, false, x -> tempClick(v));
            tempButtons.put(v.id, temp);
            buttons.addView(temp);
            card.addView(buttons);

            TextView name = new TextView(this);
            name.setText(v.name);
            name.setTextColor(getColor(R.color.text2));
            name.setTextSize(12);
            name.setTextIsSelectable(true);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(-1, -2);
            nlp.topMargin = dp(10);
            card.addView(name, nlp);

            ChipGroup badges = new ChipGroup(this);
            badges.setChipSpacingHorizontal(dp(6));
            badges.setChipSpacingVertical(dp(6));
            badges.addView(badge(App.humanSize(v.size), R.drawable.bg_chip));
            if (v.height > 0) badges.addView(badge(v.height >= 2000 ? "4K" : v.height + "p", R.drawable.bg_chip));
            for (String t : JavCode.fileTags(v.name)) badges.addView(badge(t, R.drawable.bg_badge));
            if (chosenSub != null && !PlayerLauncher.NO_SUB.equals(chosenSub.id)) {
                badges.addView(badge("CC: " + chosenSub.name, R.drawable.bg_chip));
            } else if (chosenSub == null && !entry.subs.isEmpty()) {
                badges.addView(badge("CC tự động", R.drawable.bg_chip));
            }
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
            blp.topMargin = dp(8);
            card.addView(badges, blp);

            float p = Prefs.progress(this, v.id);
            if (p > 0) {
                android.widget.ProgressBar bar = new android.widget.ProgressBar(this, null,
                        android.R.attr.progressBarStyleHorizontal);
                bar.setMax(1000);
                bar.setProgress(Math.round(p * 1000));
                bar.setProgressTintList(android.content.res.ColorStateList.valueOf(getColor(R.color.red)));
                LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-1, dp(3));
                plp.topMargin = dp(10);
                card.addView(bar, plp);
            }
            versions.addView(card, lp);
        }
        refreshTemp(entry.videos.get(0));
        buildSectionTabs();
    }

    private void chooseSubtitle() {
        LocalSubs.attach(this, entry);
        Ui.Sheet sh = new Ui.Sheet(this).title("Phụ đề");
        PikPakApi.PFile none = PlayerLauncher.noSubtitle();
        boolean noneOn = chosenSub == null || chosenSub.id.equals(none.id);
        sh.add(R.drawable.ic_block, none.name, null, noneOn ? "✓" : null, false, () -> { chosenSub = none; renderVersions(); });
        boolean hasLocal = false;
        for (PikPakApi.PFile p : entry.subs) {
            boolean local = LocalSubs.isLocal(p);
            if (local) hasLocal = true;
            boolean on = chosenSub != null && chosenSub.id.equals(p.id);
            sh.add(R.drawable.ic_subtitles, p.name, local ? "Trong " + LocalSubs.SHOWN : "Trong PikPak", on ? "✓" : null, false,
                    () -> { chosenSub = p; renderVersions(); });
        }
        sh.group()
                .add(R.drawable.ic_search, "Tìm trên SubtitleCat", "Có tiếng Việt, dịch máy khi chưa có", null, false, () -> {
                    String c = Prefs.metaCode(this, entry);
                    SubCat.pick(this, c != null ? c : entry.name(), entry.key, (sub, live) -> {
                        LocalSubs.attach(this, entry);
                        for (PikPakApi.PFile x : entry.subs) if (x.id.equals(sub.id)) chosenSub = x;
                        renderVersions();
                    });
                })
                .add(R.drawable.ic_globe, "Tìm trên Subtitle Nexus", "Mở trang trong app", null, false, this::searchSubtitles);
        if (hasLocal) sh.group().add(R.drawable.ic_delete, "Xoá phụ đề đã tải", null, null, true, () -> {
            LocalSubs.deleteAll(this, entry.key, entry.name());
            if (LocalSubs.isLocal(chosenSub)) chosenSub = null;
            LocalSubs.attach(this, entry);
            renderVersions();
        });
        sh.show();
    }

    private interface Click { void on(View v); }

    private TextView button(String text, int icon, boolean primary, Click click) {
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextColor(getColor(R.color.text));
        b.setTextSize(13);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setBackgroundResource(primary ? R.drawable.bg_btn_red : R.drawable.bg_btn_outline);
        b.setPadding(dp(10), dp(7), dp(12), dp(7));
        android.graphics.drawable.Drawable d = getDrawable(icon);
        if (d != null) {
            d = d.mutate();
            d.setBounds(0, 0, dp(16), dp(16));
            d.setTint(getColor(R.color.text));
            b.setCompoundDrawables(d, null, null, null);
            b.setCompoundDrawablePadding(dp(6));
        }
        b.setOnClickListener(click::on);
        return b;
    }

    private TextView badge(String text, int bg) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(getColor(R.color.text));
        t.setTextSize(11);
        t.setSingleLine(true);
        t.setMaxWidth(dp(260));
        t.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        t.setBackgroundResource(bg);
        t.setPadding(dp(8), dp(3), dp(8), dp(3));
        return t;
    }

    // ------------------------------------------------------------------ "Tải tạm" (copy to the phone's cache)

    private String tempLabel(PikPakApi.PFile v) {
        long[] p = MediaCache.progress(v.id);
        if (MediaCache.isRunning(v.id) && p != null && p[1] > 0) return "Tải tạm " + (p[0] * 100 / p[1]) + "%";
        if (MediaCache.isRunning(v.id)) return "Tải tạm…";
        long have = MediaCache.cachedBytes(this, v.id, v.size);
        if (v.size > 0 && have >= v.size) return "Đã tải tạm ✓";
        if (have > 0 && v.size > 0) return "Tải tạm (" + (have * 100 / v.size) + "%)";
        return "Tải tạm";
    }

    private void watchTemp(PikPakApi.PFile v) {
        MediaCache.listen(v.id, (done, total, finished, error) -> {
            refreshTemp(v);
            if (finished && !isFinishing()) {
                if (error != null && !(error instanceof java.io.InterruptedIOException)) {
                    toast("Tải tạm dừng: " + App.errorText(error) + ". Bấm lại để tải tiếp.");
                } else if (v.size > 0 && done >= v.size) {
                    toast("Đã tải tạm xong " + v.name + ", xem được không cần mạng");
                }
            }
        });
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (entry != null) for (PikPakApi.PFile v : entry.videos) MediaCache.listen(v.id, null);
    }

    private void tempClick(PikPakApi.PFile v) {
        if (Prefs.diskCacheGb(this) <= 0) {
            toast("Đang tắt bộ nhớ tạm. Bật trong Cài đặt → Bộ nhớ tạm trên máy");
            return;
        }
        long have = MediaCache.cachedBytes(this, v.id, v.size);
        boolean full = v.size > 0 && have >= v.size;
        if (MediaCache.isRunning(v.id)) {
            new Ui.Sheet(this).header(v.name, tempLabel(v), null, 0)
                    .add(R.drawable.ic_play, "Xem ngay (vừa tải vừa xem)", () -> playTemp(v, false))
                    .add(R.drawable.ic_stop, "Dừng tải tạm", null, null, true,
                            () -> { MediaCache.cancel(v.id); App.MAIN.postDelayed(() -> renderVersions(), 500); })
                    .show();
            return;
        }
        if (full || have > 0) {
            Ui.Sheet sh = new Ui.Sheet(this).header(v.name, full ? "Đã tải tạm đủ · " + App.humanSize(have)
                    : "Đã tải " + (v.size > 0 ? have * 100 / v.size : 0) + "%", null, 0);
            sh.add(R.drawable.ic_play, full ? "Xem bản tạm (không cần mạng)" : "Xem (phần đã tải dùng bản tạm)", () -> playTemp(v, full));
            if (!full) sh.add(R.drawable.ic_download, "Tải tiếp phần còn lại", () -> startTemp(v));
            if (full) sh.add(R.drawable.ic_folder, "Lưu ra thư mục " + DownloadService.folderName(this), () -> {
                DownloadService.enqueueCached(this, v.id, v.name, v.size);
                Ui.snack(this, "Đang lưu ra " + DownloadService.folderName(this), "Xem tiến độ", () -> Transfers.show(this));
            });
            sh.group().hold(R.drawable.ic_delete, "xoá bản tạm (" + App.humanSize(have) + ")", () -> {
                MediaCache.remove(this, v.id);
                Prefs.removeOffline(this, v.id);
                toast("Đã xoá bản tạm");
                App.MAIN.postDelayed(this::renderVersions, 400);
            });
            sh.show();
            return;
        }
        java.io.File dir = MediaCache.dir(this);
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        long free = dir.getUsableSpace();
        long limit = Prefs.diskCacheGb(this) * 1024L * 1024 * 1024;
        if (v.size > limit) {
            toast("File (" + App.humanSize(v.size) + ") lớn hơn giới hạn bộ nhớ tạm " + Prefs.diskCacheGb(this)
                    + " GB. Tăng giới hạn trong Cài đặt.");
            return;
        }
        if (v.size > free - 500L * 1024 * 1024) {
            toast("Máy không đủ chỗ trống (còn " + App.humanSize(free) + ")");
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Tải tạm về máy")
                .setMessage(v.name + "\n" + App.humanSize(v.size) + " · máy còn trống " + App.humanSize(free)
                        + "\n\nFile nằm trong bộ nhớ tạm của app (ExoPlayer phát được kể cả khi mất mạng). "
                        + "Xem xong app hỏi xoá; cũng xoá được ở Cài đặt → Bộ nhớ đệm.")
                .setPositiveButton("Tải tạm", (d, w) -> startTemp(v))
                .setNeutralButton("Tải & xem ngay", (d, w) -> { startTemp(v); playTemp(v, false); })
                .setNegativeButton("Huỷ", null)
                .show();
    }

    private void startTemp(PikPakApi.PFile v) {
        resolve(v, file -> {
            if (!file.hasOriginal()) {
                noOriginal(file);
                return;
            }
            MediaCache.prefetch(this, v.id, file.originalLink(), v.size, v.name);
            try {
                org.json.JSONObject o = new org.json.JSONObject();
                o.put("id", v.id);
                o.put("name", v.name);
                o.put("size", v.size);
                o.put("key", entry.key);
                o.put("code", entry.code == null ? "" : entry.code);
                o.put("title", meta != null ? meta.displayTitle() : "");
                o.put("cover", meta != null ? meta.cover : "");
                o.put("thumb", v.thumbnail == null ? "" : v.thumbnail);
                o.put("time", System.currentTimeMillis());
                Prefs.addOffline(this, o);
            } catch (Exception ignored) { }
            DownloadMeta.ensure(this, v.id, v.name);
            watchTemp(v);
            refreshTemp(v);
            toast("Đang tải tạm, vẫn tải tiếp khi tắt màn hình hay ra ngoài app");
        });
    }

    /** Through the cache: ExoPlayer, or the chosen player once the whole film is on the phone (no need to ask PikPak then). */
    private void playTemp(PikPakApi.PFile v, boolean offline) {
        localOpen = v;
        if (offline) {
            PlayerLauncher.playOffline(this, v.id, v.name, entry.name(), entry.key, chosenSub, null);
            return;
        }
        PlayerLauncher.play(this, entry, v, Prefs.PLAYER_EXO, chosenSub);
    }

    // ------------------------------------------------------------------ "Lưu rồi phát" (save to drive, play, delete)

    private void saveThenPlay(PikPakApi.PFile v) {
        new AlertDialog.Builder(this)
                .setTitle("Lưu vào drive rồi phát")
                .setMessage("App sẽ lưu \"" + v.name + "\" (" + App.humanSize(v.size) + ") vào thư mục "
                        + "\"Pack From Shared\" trong drive của bạn, phát bản đầy đủ, xem xong hỏi xoá.\n\n"
                        + "Cần đủ dung lượng trống trong drive.")
                .setPositiveButton("Lưu & phát", (d, w) -> doSave(v))
                .setNegativeButton("Huỷ", null)
                .show();
    }

    private void doSave(PikPakApi.PFile v) {
        final PikPakApi.Share sh = share;
        android.widget.ProgressBar pb = new android.widget.ProgressBar(this);
        pb.setPadding(0, dp(16), 0, dp(16));
        AlertDialog wait = new AlertDialog.Builder(this)
                .setTitle("Đang lưu vào drive…")
                .setView(pb)
                .setCancelable(false)
                .show();
        App.bg(() -> api().saveFromShare(sh, v), copy -> {
            wait.dismiss();
            if (copy.name == null || copy.name.isEmpty()) copy.name = v.name;
            if (copy.originalLink() == null || copy.originalLink().isEmpty()) {
                toast("Đã lưu nhưng PikPak chưa cấp link, thử lại sau ít phút");
                return;
            }
            if (copy.tempCopy) {
                tempCopy = copy;
                Prefs.addTempCopy(this, copy.id, copy.name, copy.size, entry.key);
                toast("Đã lưu (" + App.humanSize(copy.size) + "), đang mở…");
            } else {
                toast("File này đã có sẵn trong drive, phát bản đó (app sẽ không xoá)");
            }
            playerOpen = true;
            PlayerLauncher.playResolved(this, entry, copy, null, chosenSub);
        }, e -> {
            wait.dismiss();
            String m = App.errorText(e);
            if (m.toLowerCase(Locale.ROOT).matches(".*(space|quota|capacity|storage|dung lượng).*")) {
                m = "Drive không còn đủ dung lượng để lưu file này.\n(" + m + ")";
            }
            if (e instanceof PikPakApi.NeedCaptchaException || e instanceof PikPakApi.NeedPassCodeException) {
                handleError(e, () -> doSave(v));
            } else {
                new AlertDialog.Builder(this).setTitle("Không lưu được").setMessage(m)
                        .setPositiveButton("OK", null).show();
            }
        });
    }

    private void askDeleteTemp() {
        final PikPakApi.PFile c = tempCopy;
        new AlertDialog.Builder(this)
                .setTitle("Xoá bản đã lưu tạm?")
                .setMessage("\"" + c.name + "\" (" + App.humanSize(c.size) + ") đang nằm trong drive.\n"
                        + "Xoá hẳn (không qua thùng rác) để trả lại dung lượng.")
                .setPositiveButton("Xoá", (d, w) -> deleteTemp(c))
                .setNeutralButton("Xem tiếp", (d, w) -> {
                    playerOpen = true;
                    resolveOwn(c);
                })
                .setNegativeButton("Giữ lại", (d, w) -> {
                    tempCopy = null;
                    toast("Giữ lại. Xoá sau ở menu ⋮ → \"Bản lưu tạm\"");
                })
                .show();
    }

    /** Re-open the temp copy (links expire, so ask the drive again). */
    private void resolveOwn(PikPakApi.PFile c) {
        onBusy(true);
        App.bg(() -> api().getFile(c.id), f -> {
            onBusy(false);
            if (f.name == null || f.name.isEmpty()) f.name = c.name;
            PlayerLauncher.playResolved(this, entry, f, null, chosenSub);
        }, e -> {
            onBusy(false);
            playerOpen = false;
            toast(App.errorText(e));
        });
    }

    private void deleteTemp(PikPakApi.PFile c) {
        java.util.List<String> ids = java.util.Collections.singletonList(c.id);
        App.bg(() -> { api().deleteForever(ids); return true; }, ok -> {
            Prefs.removeTempCopies(this, ids);
            tempCopy = null;
            toast("Đã xoá, trả lại " + App.humanSize(c.size));
        }, e -> toast("Chưa xoá được: " + App.errorText(e) + ". Thử lại ở menu ⋮ → \"Bản lưu tạm\""));
    }

    // ------------------------------------------------------------------ metadata

    private void loadMeta(boolean force) {
        String c = Prefs.metaCode(this, entry);
        if (c == null) {
            source.setText("Không nhận ra mã phim trong tên file.\nQuản lý → \"Tìm metadata bằng mã\" để nhập tay.");
            return;
        }
        if (!Prefs.metadataOn(this)) {
            source.setText("Đang tắt lấy metadata (Cài đặt).");
            return;
        }
        source.setText("Đang tìm thông tin cho " + c + "…");
        onBusy(true);
        MetaFetcher.get(this, c, force, m -> {
            onBusy(false);
            if (isFinishing()) return;
            if (m == null) {
                source.setText("Không tìm thấy thông tin cho " + c
                        + ".\nQuản lý → \"Tìm metadata bằng mã\" để thử mã khác.");
                return;
            }
            meta = m;
            bindMeta();
        });
    }

    private void bindMeta() {
        MovieMeta m = meta;
        if (!m.cover.isEmpty()) ImageLoader.load(heroImage, m.cover, ImageLoader.POSTER, 1400);
        String t = m.displayTitle();
        title.setText(t);
        title.setVisibility(t.isEmpty() ? View.GONE : View.VISIBLE);

        List<String> line = new ArrayList<>();
        if (!m.releaseDate.isEmpty()) line.add(m.releaseDate);
        if (m.runtimeMin > 0) line.add(m.runtimeMin + " phút");
        if (!line.isEmpty()) metaLine.setText(TextUtils.join("  •  ", line));

        details.removeAllViews();
        chipSection("Hãng", m.maker);
        chipSection("Nhãn", m.label);
        chipSection("Series", m.series);
        chipSection("Đạo diễn", m.director);
        if (!m.displayTags().isEmpty()) {
            details.addView(label("Tag"));
            ChipGroup g = new ChipGroup(this);
            g.setChipSpacingHorizontal(dp(8));
            g.setChipSpacingVertical(dp(8));
            for (String tag : m.displayTags()) g.addView(chip(tag));
            details.addView(g);
        }
        if (!m.displayPlot().isEmpty()) {
            details.addView(label("Nội dung"));
            TextView p = new TextView(this);
            p.setText(m.displayPlot());
            p.setTextColor(getColor(R.color.text));
            p.setTextSize(14);
            p.setLineSpacing(dp(2), 1f);
            details.addView(p);
        }
        if (!m.actors.isEmpty()) {
            TextView h = heading("Diễn viên");
            h.setTag("actors");
            details.addView(h);
            HorizontalScrollView hs = new HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (MovieMeta.Actor a : m.actors) row.addView(actorView(a));
            hs.addView(row);
            details.addView(hs);
        }
        if (!m.gallery.isEmpty()) {
            TextView ph = heading("Ảnh mẫu");
            ph.setTag("pics");
            details.addView(ph);
            HorizontalScrollView hs = new HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = 0; i < m.gallery.size(); i++) {
                final int index = i;
                ImageView iv = new ImageView(this);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setBackgroundResource(R.drawable.bg_chip);
                iv.setClipToOutline(true);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(170), dp(112));
                lp.setMarginEnd(dp(8));
                ImageLoader.load(iv, m.gallery.get(i), ImageLoader.FULL, 500);
                iv.setOnClickListener(v -> startActivity(new Intent(this, ImageActivity.class)
                        .putStringArrayListExtra("urls", new ArrayList<>(m.gallery))
                        .putExtra("start", index)));
                row.addView(iv, lp);
            }
            hs.addView(row);
            details.addView(hs);
        }
        if (!m.trailer.isEmpty()) {
            TextView tr = button("Xem trailer", R.drawable.ic_play, false, v -> startActivity(
                    new Intent(this, PlayerActivity.class)
                            .putExtra("url", m.trailer)
                            .putExtra("name", "Trailer " + entry.name())));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.topMargin = dp(18);
            details.addView(tr, lp);
        }
        buildSectionTabs();
        source.setText("Nguồn: " + m.source + (m.titleVi.isEmpty() ? "" : " · dịch tự động bởi Google")
                + "\nBấm Quản lý → \"Làm mới metadata\" nếu thông tin sai.");
    }

    private void chipSection(String name, String value) {
        if (value == null || value.isEmpty()) return;
        details.addView(label(name));
        ChipGroup g = new ChipGroup(this);
        g.addView(chip(value));
        details.addView(g);
    }

    private TextView label(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(getColor(R.color.text2));
        t.setTextSize(13);
        t.setPadding(0, dp(18), 0, dp(6));
        return t;
    }

    private TextView heading(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(getColor(R.color.text));
        t.setTextSize(20);
        t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        t.setPadding(0, dp(26), 0, dp(12));
        return t;
    }

    private TextView chip(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(getColor(R.color.text));
        t.setTextSize(13);
        t.setBackgroundResource(R.drawable.bg_chip);
        t.setPadding(dp(12), dp(7), dp(12), dp(7));
        return t;
    }

    private View actorView(MovieMeta.Actor a) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(110), ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(6));
        box.setLayoutParams(lp);

        FrameLayout frame = new FrameLayout(this);
        GradientDrawable oval = new GradientDrawable();
        oval.setShape(GradientDrawable.OVAL);
        oval.setColor(getColor(R.color.surface2));
        frame.setBackground(oval);
        frame.setClipToOutline(true);
        TextView initial = new TextView(this);
        String n = a.name.isEmpty() ? a.nameJa : a.name;
        initial.setText(n.isEmpty() ? "?" : n.substring(0, 1).toUpperCase(Locale.ROOT));
        initial.setTextColor(getColor(R.color.text2));
        initial.setTextSize(30);
        initial.setGravity(Gravity.CENTER);
        frame.addView(initial, new FrameLayout.LayoutParams(-1, -1));
        ImageView photo = new ImageView(this);
        photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        frame.addView(photo, new FrameLayout.LayoutParams(-1, -1));
        if (!a.photo.isEmpty()) ImageLoader.load(photo, a.photo, ImageLoader.FULL, 300);
        box.addView(frame, new LinearLayout.LayoutParams(dp(96), dp(96)));
        // every movie of this actor the app knows
        final String who = a.name.isEmpty() ? a.nameJa : a.name;
        if (!who.isEmpty()) box.setOnClickListener(v -> {
            Fx.press(v);
            actorSearch.launch(new Intent(this, SearchActivity.class).putExtra("q", who));
        });

        TextView name = new TextView(this);
        name.setText(n);
        name.setTextColor(getColor(R.color.text));
        name.setTextSize(14);
        name.setTypeface(name.getTypeface(), android.graphics.Typeface.BOLD);
        name.setGravity(Gravity.CENTER);
        name.setMaxLines(2);
        name.setPadding(0, dp(8), 0, 0);
        box.addView(name);
        if (!a.nameJa.isEmpty() && !a.nameJa.equals(n)) {
            TextView ja = new TextView(this);
            ja.setText(a.nameJa);
            ja.setTextColor(getColor(R.color.text2));
            ja.setTextSize(12);
            ja.setGravity(Gravity.CENTER);
            box.addView(ja);
        }
        return box;
    }

    // ------------------------------------------------------------------ "Quản lý"

    private void manageMenu() {
        String[] items = {
                "Phát bằng trình phát khác…",
                "Tìm metadata bằng mã khác…",
                "Tìm phụ đề trên Subtitle Nexus…",
                "Làm mới metadata",
                "Tải về tất cả các bản (" + entry.videos.size() + ")",
                "Mở bằng app khác (chọn app)",
        };
        new Ui.Sheet(this).header(entry.name(), meta != null ? meta.displayTitle() : App.humanSize(entry.totalSize()),
                meta != null && !meta.cover.isEmpty() ? meta.cover : null, ImageLoader.POSTER)
                .add(R.drawable.ic_open_in_new, items[0], () -> PlayerLauncher.choosePlayer(this, p ->
                        PlayerLauncher.play(this, entry, entry.videos.get(0), p, chosenSub)))
                .add(R.drawable.ic_edit, items[1], this::askCode)
                .add(R.drawable.ic_subtitles, items[2], this::searchSubtitles)
                .add(R.drawable.ic_refresh, items[3], () -> loadMeta(true))
                .group()
                .add(R.drawable.ic_download, items[4], () -> { for (PikPakApi.PFile v : entry.videos) resolve(v, this::download); })
                .add(R.drawable.ic_share, items[5], () -> resolve(entry.videos.get(0), this::openWithOtherApp))
                .show();
    }

    private void askCode() {
        EditText in = new EditText(this);
        in.setSingleLine(true);
        in.setHint("vd: IPZZ-991");
        String cur = Prefs.metaCode(this, entry);
        if (cur != null) in.setText(cur);
        FrameLayout box = new FrameLayout(this);
        box.setPadding(dp(20), dp(10), dp(20), 0);
        box.addView(in);
        new AlertDialog.Builder(this)
                .setTitle("Mã phim để tìm metadata")
                .setView(box)
                .setPositiveButton("Tìm", (d, w) -> {
                    String c = JavCode.find(in.getText().toString());
                    if (c == null) c = in.getText().toString().trim().toUpperCase(Locale.ROOT);
                    if (c.isEmpty()) return;
                    Prefs.setAlias(this, entry.key, c);
                    code.setText(c);
                    loadMeta(true);
                })
                .setNegativeButton("Huỷ", null)
                .show();
    }

    static String time(long ms) {
        long s = ms / 1000;
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60)
                : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }
}
