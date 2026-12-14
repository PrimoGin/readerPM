package com.sonhoang.pikpakreader;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;

import org.drinkless.tdlib.TdApi;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** One chat or channel: its videos, photos, files or messages, newest first, with play / save / send to PikPak. */
public class TgChatActivity extends BaseActivity {

    private static final int T_VIDEO = 0, T_PHOTO = 1, T_FILE = 2, T_TEXT = 3;
    private static final Pattern LINK = Pattern.compile("(magnet:\\?xt=[^\\s\"'<>]+|ed2k://\\|file\\|[^\\s\"'<>]+?\\|/)", Pattern.CASE_INSENSITIVE);

    private long chatId;
    private TdApi.Chat chat;
    private int tab = T_VIDEO;
    private final List<TextView> pills = new ArrayList<>();
    private final List<Tg.Media> items = new ArrayList<>();
    private Adapter adapter;
    private GridLayoutManager layout;
    private TextView emptyText;
    private ProgressBar progress;
    private long nextFrom;
    private boolean loading, ended;
    private int generation;
    private int lastPlayedFile;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        chatId = getIntent().getLongExtra("chat", 0);
        chat = Tg.CHATS.get(chatId);
        Tg.start(this);
        if (chat == null || !Tg.started()) { finish(); return; }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.bg));
        MaterialToolbar bar = new MaterialToolbar(this);
        root.addView(bar, new LinearLayout.LayoutParams(-1, Ui.dp(this, 60)));
        setSupportActionBar(bar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle(chat.title);
            getSupportActionBar().setSubtitle(Tg.isChannel(chat) ? "Kênh" : Tg.isGroup(chat) ? "Nhóm" : "Chat riêng");
        }

        LinearLayout seg = new LinearLayout(this);
        GradientDrawable segBg = new GradientDrawable();
        segBg.setColor(getColor(R.color.surface));
        segBg.setCornerRadius(Ui.dp(this, 20));
        seg.setBackground(segBg);
        seg.setPadding(Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3));
        String[] names = {"Video", "Ảnh", "File", "Tin"};
        for (int k = 0; k < names.length; k++) {
            TextView tv = Ui.text(this, names[k], 13, getColor(R.color.text2));
            tv.setGravity(Gravity.CENTER);
            final int t = k;
            tv.setOnClickListener(v -> { if (tab != t) { tab = t; paintPills(); reload(); } });
            seg.addView(tv, new LinearLayout.LayoutParams(0, Ui.dp(this, 34), 1));
            pills.add(tv);
        }
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(-1, -2);
        gl.setMargins(Ui.dp(this, 12), Ui.dp(this, 2), Ui.dp(this, 12), Ui.dp(this, 8));
        root.addView(seg, gl);

        FrameLayout frame = new FrameLayout(this);
        RecyclerView rv = new RecyclerView(this);
        rv.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), Ui.dp(this, 24));
        rv.setClipToPadding(false);
        layout = new GridLayoutManager(this, 6);
        layout.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override public int getSpanSize(int position) { return tab == T_VIDEO ? 3 : tab == T_PHOTO ? 2 : 6; }
        });
        rv.setLayoutManager(layout);
        adapter = new Adapter();
        rv.setAdapter(adapter);
        rv.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView r, int dx, int dy) {
                if (dy > 0 && layout.findLastVisibleItemPosition() > items.size() - 10) loadMore();
            }
        });
        frame.addView(rv, new FrameLayout.LayoutParams(-1, -1));
        emptyText = Ui.text(this, "", 14, getColor(R.color.text2));
        emptyText.setGravity(Gravity.CENTER);
        emptyText.setPadding(Ui.dp(this, 30), 0, Ui.dp(this, 30), 0);
        frame.addView(emptyText, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        progress = new ProgressBar(this);
        frame.addView(progress, new FrameLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36), Gravity.CENTER));
        root.addView(frame, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);

        Tg.send(new TdApi.OpenChat(chatId), null, null);
        paintPills();
        reload();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (lastPlayedFile != 0) {
            // Back from the player: stop downloading the rest unless something still reads it.
            final int f = lastPlayedFile;
            lastPlayedFile = 0;
            App.MAIN.postDelayed(() -> Tg.stopIfIdle(f), 4000);
        }
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (chat != null) Tg.send(new TdApi.CloseChat(chatId), null, null);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) { finish(); return true; }
        return super.onOptionsItemSelected(item);
    }

    private void paintPills() {
        for (int k = 0; k < pills.size(); k++) {
            TextView tv = pills.get(k);
            boolean on = k == tab;
            tv.setTextColor(on ? 0xFFFFFFFF : getColor(R.color.text2));
            if (on) tv.setBackgroundResource(R.drawable.bg_pill_on);
            else tv.setBackground(null);
        }
    }

    // ---- loading -------------------------------------------------------------------------------------

    private void reload() {
        generation++;
        items.clear();
        nextFrom = 0;
        ended = false;
        loading = false;
        adapter.notifyDataSetChanged();
        emptyText.setVisibility(View.GONE);
        loadMore();
    }

    private void loadMore() {
        if (loading || ended) return;
        loading = true;
        progress.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        final int gen = generation;
        TdApi.Function f;
        if (tab == T_TEXT) {
            f = new TdApi.GetChatHistory(chatId, nextFrom, 0, 50, false);
        } else {
            TdApi.SearchChatMessages s = new TdApi.SearchChatMessages();
            s.chatId = chatId;
            s.query = "";
            s.fromMessageId = nextFrom;
            s.offset = 0;
            s.limit = 60;
            s.filter = tab == T_VIDEO ? new TdApi.SearchMessagesFilterVideo()
                    : tab == T_PHOTO ? new TdApi.SearchMessagesFilterPhoto() : new TdApi.SearchMessagesFilterDocument();
            f = s;
        }
        Tg.send(f, r -> {
            if (gen != generation) return;
            loading = false;
            progress.setVisibility(View.GONE);
            TdApi.Message[] msgs;
            if (r instanceof TdApi.FoundChatMessages) {
                TdApi.FoundChatMessages fm = (TdApi.FoundChatMessages) r;
                msgs = fm.messages;
                nextFrom = fm.nextFromMessageId;
                if (nextFrom == 0) ended = true;
            } else {
                msgs = ((TdApi.Messages) r).messages;
                if (msgs.length == 0) ended = true;
                else nextFrom = msgs[msgs.length - 1].id;
            }
            int before = items.size();
            for (TdApi.Message m : msgs) {
                Tg.Media x = Tg.media(m);
                if (x == null) continue;
                if (tab == T_TEXT && x.caption.trim().isEmpty() && x.kind == Tg.Media.TEXT) continue;
                items.add(x);
            }
            adapter.notifyItemRangeInserted(before, items.size() - before);
            if (items.isEmpty() && ended) {
                emptyText.setText(tab == T_VIDEO ? "Chat này chưa có video" : tab == T_PHOTO ? "Chưa có ảnh"
                        : tab == T_FILE ? "Chưa có file" : "Chưa có tin nhắn");
                emptyText.setVisibility(View.VISIBLE);
            } else if (!ended && items.size() - before < 8) {
                loadMore();   // the history call can return only a few messages from the local database
            }
        }, e -> {
            if (gen != generation) return;
            loading = false;
            progress.setVisibility(View.GONE);
            if (items.isEmpty()) {
                emptyText.setText(App.errorText(e));
                emptyText.setVisibility(View.VISIBLE);
            } else {
                Ui.snack(this, App.errorText(e));
            }
        });
    }

    // ---- actions -------------------------------------------------------------------------------------

    private void open(Tg.Media m) {
        if (m.kind == Tg.Media.PHOTO) { showPhoto(m); return; }
        if (m.kind == Tg.Media.TEXT) { textSheet(m); return; }
        sheet(m);
    }

    private void sheet(Tg.Media m) {
        TdApi.File f = Tg.latest(m.file);
        boolean done = f != null && f.local != null && f.local.isDownloadingCompleted;
        String sub = (m.size() > 0 ? App.humanSize(m.size()) : "")
                + (m.duration > 0 ? " · " + duration(m.duration) : "")
                + (done ? " · đã tải trong app" : "");
        Ui.Sheet sh = new Ui.Sheet(this).header(m.title(), sub, null, 0);
        if (m.kind == Tg.Media.VIDEO) {
            sh.add(R.drawable.ic_play, "Phát ngay", done ? "Phát từ bản đã tải" : "Vừa tải vừa xem, tua được", null, false, () -> play(m, null));
            sh.add(R.drawable.ic_play, "Phát bằng…", "Chọn trình phát", null, false, () -> play(m, Prefs.PLAYER_ASK));
        }
        sh.group()
                .add(R.drawable.ic_cloud, "Gửi lên PikPak", "PikPak tự tải về cloud (chỉ kênh/nhóm công khai)", null, false, () -> toPikPak(m))
                .add(R.drawable.ic_download, "Tải về máy", "Lưu vào thư mục Tải về, theo dõi ở mục Tải xuống", null, false, () -> save(m))
                .add(R.drawable.ic_link, "Sao chép link tin nhắn", () -> copyLink(m));
        if (!m.caption.trim().isEmpty()) sh.add(R.drawable.ic_copy, "Sao chép chú thích", () -> copy(m.caption));
        if (done) sh.group().add(R.drawable.ic_delete, "Xoá bản đã tải trong app", null, null, true, () ->
                Tg.send(new TdApi.DeleteFile(f.id), r -> { Ui.snack(this, "Đã xoá"); adapter.notifyDataSetChanged(); },
                        e -> Ui.snack(this, App.errorText(e))));
        sh.show();
    }

    private void textSheet(Tg.Media m) {
        Ui.Sheet sh = new Ui.Sheet(this).header(m.title(), InTime(m.date), null, 0);
        Matcher mt = LINK.matcher(m.caption);
        List<String> links = new ArrayList<>();
        while (mt.find() && links.size() < 5) links.add(mt.group(1));
        for (String l : links) {
            sh.add(R.drawable.ic_download, l.toLowerCase(Locale.ROOT).startsWith("ed2k") ? "Mở link ed2k" : "Mở link magnet",
                    TorrentStream.nameOf(l), null, false,
                    () -> startActivity(new Intent(this, TorrentActivity.class).putExtra("magnet", l)));
        }
        sh.group().add(R.drawable.ic_copy, "Sao chép tin nhắn", () -> copy(m.caption))
                .add(R.drawable.ic_link, "Sao chép link tin nhắn", () -> copyLink(m));
        sh.show();
    }

    private static String InTime(int date) { return TelegramActivity.when(date); }

    private void play(Tg.Media m, String player) {
        lastPlayedFile = m.file.id;
        Stream.play(this, Tg.source(m), m.title(), "tg_" + m.chatId + "_" + m.messageId, player);
    }

    private void save(Tg.Media m) {
        App.bg(() -> LocalServer.url(Tg.source(m)), url -> {
            DownloadService.enqueueUrl(this, url, m.fileName(), m.size());
            Ui.snack(this, "Đang tải về " + DownloadService.folderName(this), "Xem", () -> Transfers.show(this));
        }, e -> Ui.snack(this, App.errorText(e)));
    }

    private void showPhoto(Tg.Media m) {
        if (m.file == null) return;
        App.bg(() -> LocalServer.url(Tg.source(m)), url -> {
            ArrayList<String> urls = new ArrayList<>();
            urls.add(url);
            startActivity(new Intent(this, ImageActivity.class).putStringArrayListExtra("urls", urls));
        }, e -> Ui.snack(this, App.errorText(e)));
    }

    private void link(Tg.Media m, App.Done<TdApi.MessageLink> done) {
        TdApi.GetMessageLink g = new TdApi.GetMessageLink();
        g.chatId = m.chatId;
        g.messageId = m.messageId;
        g.pollOptionId = "";
        Tg.send(g, r -> done.ok((TdApi.MessageLink) r), e -> Ui.snack(this, "Không lấy được link: " + App.errorText(e)));
    }

    private void copyLink(Tg.Media m) { link(m, l -> copy(l.link)); }

    private void copy(String s) {
        ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("telegram", s));
        Ui.snack(this, "Đã sao chép");
    }

    private void toPikPak(Tg.Media m) {
        if (!api().isLoggedIn()) { Ui.snack(this, "Hãy đăng nhập PikPak trước"); return; }
        link(m, l -> {
            if (!l.isPublic) {
                Ui.snack(this, "Đây là chat riêng tư nên PikPak không tải được. Hãy dùng \"Tải về máy\".");
                return;
            }
            App.bg(() -> { api().addOffline(l.link); return true; }, ok ->
                    Ui.snack(this, "Đã gửi lên PikPak", "Xem", () -> startActivity(new Intent(this, TorrentActivity.class))),
                    e -> Ui.snack(this, "PikPak từ chối: " + App.errorText(e)));
        });
    }

    static String duration(int s) {
        if (s <= 0) return "";
        return s >= 3600 ? String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    // ---- list --------------------------------------------------------------------------------------------

    private class Adapter extends RecyclerView.Adapter<Adapter.Holder> {
        private static final int GRID = 0, ROW = 1;

        class Holder extends RecyclerView.ViewHolder {
            ImageView image;
            TextView title, sub, badge, corner;
            Holder(View v) { super(v); }
        }

        @Override public int getItemViewType(int position) { return tab == T_VIDEO || tab == T_PHOTO ? GRID : ROW; }

        @NonNull @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            BaseActivity a = TgChatActivity.this;
            android.util.TypedValue tv = new android.util.TypedValue();
            a.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
            if (viewType == GRID) {
                LinearLayout cell = new LinearLayout(a);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setPadding(Ui.dp(a, 4), Ui.dp(a, 4), Ui.dp(a, 4), Ui.dp(a, 6));
                cell.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
                Holder h = new Holder(cell);
                FrameLayout pic = new FrameLayout(a);
                GradientDrawable pb = new GradientDrawable();
                pb.setColor(getColor(R.color.surface2));
                pb.setCornerRadius(Ui.dp(a, 10));
                pic.setBackground(pb);
                pic.setClipToOutline(true);
                h.image = new ImageView(a);
                h.image.setScaleType(ImageView.ScaleType.CENTER_CROP);
                pic.addView(h.image, new FrameLayout.LayoutParams(-1, -1));
                h.badge = Ui.text(a, "", 10, 0xFFFFFFFF);
                h.badge.setPadding(Ui.dp(a, 5), Ui.dp(a, 1), Ui.dp(a, 5), Ui.dp(a, 1));
                GradientDrawable bb = new GradientDrawable();
                bb.setColor(0xCC000000);
                bb.setCornerRadius(Ui.dp(a, 5));
                h.badge.setBackground(bb);
                FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
                bl.setMargins(0, 0, Ui.dp(a, 5), Ui.dp(a, 5));
                pic.addView(h.badge, bl);
                h.corner = Ui.text(a, "Đã tải", 10, 0xFFFFFFFF);
                h.corner.setPadding(Ui.dp(a, 5), Ui.dp(a, 1), Ui.dp(a, 5), Ui.dp(a, 1));
                GradientDrawable cb = new GradientDrawable();
                cb.setColor(0xFF2EBD6B);
                cb.setCornerRadius(Ui.dp(a, 5));
                h.corner.setBackground(cb);
                FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
                cl.setMargins(Ui.dp(a, 5), Ui.dp(a, 5), 0, 0);
                pic.addView(h.corner, cl);
                pic.setForeground(a.getDrawable(tv.resourceId));
                cell.addView(pic, new LinearLayout.LayoutParams(-1, 0));
                h.title = Ui.text(a, "", 12, getColor(R.color.text));
                h.title.setMaxLines(2);
                h.title.setEllipsize(TextUtils.TruncateAt.END);
                h.title.setPadding(Ui.dp(a, 2), Ui.dp(a, 5), Ui.dp(a, 2), 0);
                cell.addView(h.title);
                h.sub = Ui.text(a, "", 11, getColor(R.color.text2));
                h.sub.setSingleLine(true);
                h.sub.setPadding(Ui.dp(a, 2), Ui.dp(a, 1), Ui.dp(a, 2), 0);
                cell.addView(h.sub);
                return h;
            }
            LinearLayout row = new LinearLayout(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(a, 8), Ui.dp(a, 10), Ui.dp(a, 8), Ui.dp(a, 10));
            row.setBackgroundResource(tv.resourceId);
            row.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
            Holder h = new Holder(row);
            h.image = new ImageView(a);
            h.image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            GradientDrawable ib = new GradientDrawable();
            ib.setColor(getColor(R.color.surface2));
            ib.setCornerRadius(Ui.dp(a, 8));
            h.image.setBackground(ib);
            h.image.setClipToOutline(true);
            LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(Ui.dp(a, 46), Ui.dp(a, 46));
            il.setMarginEnd(Ui.dp(a, 12));
            row.addView(h.image, il);
            LinearLayout mid = new LinearLayout(a);
            mid.setOrientation(LinearLayout.VERTICAL);
            h.title = Ui.text(a, "", 14, getColor(R.color.text));
            h.title.setMaxLines(3);
            h.title.setEllipsize(TextUtils.TruncateAt.END);
            mid.addView(h.title);
            h.sub = Ui.text(a, "", 12, getColor(R.color.text2));
            h.sub.setSingleLine(true);
            h.sub.setPadding(0, Ui.dp(a, 2), 0, 0);
            mid.addView(h.sub);
            row.addView(mid, new LinearLayout.LayoutParams(0, -2, 1));
            return h;
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            Tg.Media m = items.get(position);
            TdApi.File f = Tg.latest(m.file);
            boolean done = f != null && f.local != null && f.local.isDownloadingCompleted;
            if (getItemViewType(position) == GRID) {
                View pic = (View) h.image.getParent();
                int cols = tab == T_VIDEO ? 2 : 3;
                int w = (getResources().getDisplayMetrics().widthPixels - Ui.dp(TgChatActivity.this, 16)) / cols;
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) pic.getLayoutParams();
                lp.height = tab == T_VIDEO ? (w - Ui.dp(TgChatActivity.this, 8)) * 9 / 16 : w - Ui.dp(TgChatActivity.this, 8);
                pic.setLayoutParams(lp);
                Tg.image(h.image, m.thumb, m.mini, 480);
                h.badge.setText(m.kind == Tg.Media.VIDEO ? (m.duration > 0 ? duration(m.duration) : App.humanSize(m.size())) : "");
                h.badge.setVisibility(m.kind == Tg.Media.VIDEO ? View.VISIBLE : View.GONE);
                h.corner.setVisibility(done && m.kind == Tg.Media.VIDEO ? View.VISIBLE : View.GONE);
                boolean video = tab == T_VIDEO;
                h.title.setVisibility(video ? View.VISIBLE : View.GONE);
                h.sub.setVisibility(video ? View.VISIBLE : View.GONE);
                h.title.setText(m.title());
                h.sub.setText(App.humanSize(m.size()) + " · " + TelegramActivity.when(m.date));
            } else {
                if (m.kind == Tg.Media.TEXT) {
                    h.image.setVisibility(View.GONE);
                    h.title.setText(m.caption.trim());
                    h.title.setMaxLines(6);
                    h.title.setTypeface(null, Typeface.NORMAL);
                    h.sub.setText(TelegramActivity.when(m.date));
                } else {
                    h.image.setVisibility(View.VISIBLE);
                    if (m.thumb != null || m.mini != null) {
                        h.image.setPadding(0, 0, 0, 0);
                        h.image.setImageTintList(null);
                        Tg.image(h.image, m.kind == Tg.Media.PHOTO ? m.thumb : m.thumb, m.mini, 160);
                    } else {
                        h.image.setTag(R.id.image_url_tag, null);
                        h.image.setImageResource(m.kind == Tg.Media.VIDEO ? R.drawable.ic_play : R.drawable.ic_folder);
                        h.image.setImageTintList(android.content.res.ColorStateList.valueOf(0xFFC9C9D1));
                        int p = Ui.dp(TgChatActivity.this, 11);
                        h.image.setPadding(p, p, p, p);
                    }
                    h.title.setText(m.kind == Tg.Media.TEXT ? m.caption : (m.name.isEmpty() ? m.title() : m.name));
                    h.title.setMaxLines(2);
                    h.title.setTypeface(null, Typeface.BOLD);
                    String kind = m.kind == Tg.Media.VIDEO ? "Video · " : m.kind == Tg.Media.PHOTO ? "Ảnh · " : "";
                    h.sub.setText(kind + (m.size() > 0 ? App.humanSize(m.size()) + " · " : "") + TelegramActivity.when(m.date)
                            + (done ? " · đã tải" : ""));
                }
            }
            h.itemView.setOnClickListener(v -> open(m));
            h.itemView.setOnLongClickListener(v -> {
                if (m.kind == Tg.Media.TEXT) textSheet(m); else sheet(m);
                return true;
            });
        }

        @Override public int getItemCount() { return items.size(); }
    }
}
