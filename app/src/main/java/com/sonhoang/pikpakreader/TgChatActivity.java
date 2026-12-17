package com.sonhoang.pikpakreader;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;

import org.drinkless.tdlib.TdApi;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One chat: the conversation itself (bubbles, reply, forward, send text and files) and its videos,
 * photos and files as browsable lists.
 */
public class TgChatActivity extends BaseActivity implements Tg.MessageListener, Tg.Listener {

    private static final int T_CHAT = 0, T_VIDEO = 1, T_PHOTO = 2, T_FILE = 3;
    private static final Pattern LINK = Pattern.compile("(magnet:\\?xt=[^\\s\"'<>]+|ed2k://\\|file\\|[^\\s\"'<>]+?\\|/)", Pattern.CASE_INSENSITIVE);

    private long chatId;
    private TdApi.Chat chat;
    private int tab = T_CHAT;
    private PillTabs pills;
    /** Reply bar + message box + the app's tab bar, floating at the bottom over the lists. */
    private LinearLayout footer;
    private View navBox;
    private boolean navHidden, keyboardWas;

    private final List<Tg.Media> items = new ArrayList<>();
    private Adapter adapter;
    private GridLayoutManager layout;
    private RecyclerView grid;
    private long nextFrom;
    private boolean loading, ended;
    private int generation;

    private final List<TdApi.Message> msgs = new ArrayList<>();   // newest first
    private final Map<Long, TdApi.Message> byId = new HashMap<>();
    private ChatAdapter chatAdapter;
    private RecyclerView chatList;
    private LinearLayoutManager chatLayout;
    private boolean chatLoading, chatEnded;
    private View inputBar, replyBar;
    private TextView replyText;
    private EditText input;
    private long replyTo;
    private long flashId;
    /** A topic of a group split into topics (0: the whole chat); "Chung" takes no topic when sending. */
    private int topic;
    private boolean topicGeneral;

    private EmptyBox emptyText;
    private ProgressBar progress;
    private int lastPlayedFile;

    private final ActivityResultLauncher<String[]> pickFile = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), this::sendPicked);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        chatId = getIntent().getLongExtra("chat", 0);
        chat = Tg.CHATS.get(chatId);
        Tg.start(this);
        if (chat == null || !Tg.started()) { finish(); return; }
        tab = getIntent().getIntExtra("tab", T_CHAT);
        topic = getIntent().getIntExtra("topic", 0);
        topicGeneral = getIntent().getBooleanExtra("general", false);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.bg));
        MaterialToolbar bar = new MaterialToolbar(this);
        root.addView(bar, new LinearLayout.LayoutParams(-1, Ui.dp(this, 60)));
        setSupportActionBar(bar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle(Tg.title(chat));
            getSupportActionBar().setSubtitle(topic != 0 ? "Chủ đề: " + getIntent().getStringExtra("topicName")
                    : Tg.isSaved(chat) ? "Tin nhắn đã lưu" : Tg.isChannel(chat) ? "Kênh"
                    : Tg.isGroup(chat) ? "Nhóm" : "Chat riêng");
        }

        pills = new PillTabs(this, new String[]{"Chat", "Video", "Ảnh", "File"}, getColor(R.color.accent));
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(-1, -2);
        gl.setMargins(Ui.dp(this, 12), Ui.dp(this, 2), Ui.dp(this, 12), Ui.dp(this, 6));
        root.addView(pills, gl);
        pills.setOnPick(i -> { tab = i; showTab(); });

        FrameLayout frame = new FrameLayout(this);
        chatList = new RecyclerView(this);
        chatLayout = new LinearLayoutManager(this, RecyclerView.VERTICAL, true);
        chatList.setLayoutManager(chatLayout);
        chatList.setItemAnimator(null);
        chatList.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 6));
        chatList.setClipToPadding(false);
        chatAdapter = new ChatAdapter();
        chatList.setAdapter(chatAdapter);
        chatList.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView r, int dx, int dy) {
                if (chatLayout.findLastVisibleItemPosition() > msgs.size() - 8) loadOlder();
                // the list is upside down: reading older messages (finger down) is dy < 0
                navOnScroll(!r.canScrollVertically(1), -dy);
            }
        });
        frame.addView(chatList, new FrameLayout.LayoutParams(-1, -1));
        grid = new RecyclerView(this);
        grid.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), Ui.dp(this, 24));
        grid.setClipToPadding(false);
        layout = new GridLayoutManager(this, 6);
        layout.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override public int getSpanSize(int position) { return tab == T_VIDEO ? 3 : tab == T_PHOTO ? 2 : 6; }
        });
        grid.setLayoutManager(layout);
        adapter = new Adapter();
        grid.setAdapter(adapter);
        grid.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView r, int dx, int dy) {
                if (dy > 0 && layout.findLastVisibleItemPosition() > items.size() - 10) loadMore();
                navOnScroll(!r.canScrollVertically(-1), dy);
            }
        });
        frame.addView(grid, new FrameLayout.LayoutParams(-1, -1));
        emptyText = new EmptyBox(this, R.drawable.ic_send);
        frame.addView(emptyText, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        progress = new ProgressBar(this);
        frame.addView(progress, new FrameLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36), Gravity.CENTER));
        root.addView(frame, new LinearLayout.LayoutParams(-1, 0, 1));

        footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setClipChildren(false);
        buildInput(footer);
        NavBar.addTo(this, footer);
        navBox = footer.findViewById(R.id.navBox);
        frame.addView(footer, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        footer.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> padUnderFooter());
        setContentView(root);

        Tg.send(new TdApi.OpenChat(chatId), null, null);
        pills.select(tab, false);
        showTab();
        loadOlder();
    }

    @Override
    protected void onResume() {
        super.onResume();
        NavBar.attach(this, R.id.nav_telegram, true, false);
        Tg.listenMessages(this);
        Tg.listenFiles(this);
        if (lastPlayedFile != 0) {
            final int f = lastPlayedFile;
            lastPlayedFile = 0;
            App.MAIN.postDelayed(() -> Tg.stopIfIdle(f), 4000);
        }
        if (adapter != null) adapter.notifyDataSetChanged();
        if (chatAdapter != null) chatAdapter.notifyDataSetChanged();
    }

    @Override
    protected void onPause() {
        super.onPause();
        Tg.unlistenMessages(this);
        Tg.unlistenFiles(this);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (chat != null) Tg.send(new TdApi.CloseChat(chatId), null, null);
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(0, 1, 0, "Tìm trong chat").setIcon(R.drawable.ic_search).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        menu.add(0, 2, 1, "Kho file Telegram");
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) { finish(); return true; }
        if (item.getItemId() == 1) { searchDialog(); return true; }
        if (item.getItemId() == 2) { startActivity(new Intent(this, TgFilesActivity.class)); return true; }
        return super.onOptionsItemSelected(item);
    }

    /** File progress changed somewhere: redraw rings and buttons. */
    @Override
    public void changed() {
        if (tab == T_CHAT) chatAdapter.notifyItemRangeChanged(0, msgs.size(), "progress");
        else adapter.notifyItemRangeChanged(0, items.size(), "progress");
    }

    private void showTab() {
        boolean conv = tab == T_CHAT;
        if (!keyboardUp()) showNav(true);
        chatList.setVisibility(conv ? View.VISIBLE : View.GONE);
        grid.setVisibility(conv ? View.GONE : View.VISIBLE);
        boolean canWrite = Tg.isSaved(chat) || !Tg.isChannel(chat);
        inputBar.setVisibility(conv && canWrite ? View.VISIBLE : View.GONE);
        if (!conv) replyBar.setVisibility(View.GONE);
        else if (replyTo != 0) replyBar.setVisibility(View.VISIBLE);
        emptyText.setVisibility(View.GONE);
        if (conv) {
            progress.setVisibility(msgs.isEmpty() && !chatEnded ? View.VISIBLE : View.GONE);
            if (msgs.isEmpty() && chatEnded) { emptyText.setText("Chưa có tin nhắn"); emptyText.setVisibility(View.VISIBLE); }
        } else {
            reload();
        }
    }

    // ---- conversation ------------------------------------------------------------------------------

    private void loadOlder() {
        if (chatLoading || chatEnded) return;
        chatLoading = true;
        long from = msgs.isEmpty() ? 0 : msgs.get(msgs.size() - 1).id;
        Tg.send(history(from, 0), r -> {
            chatLoading = false;
            TdApi.Message[] got = ((TdApi.Messages) r).messages;
            if (got.length == 0) {
                chatEnded = true;
            } else {
                int before = msgs.size();
                for (TdApi.Message m : got) {
                    if (byId.containsKey(m.id)) continue;
                    msgs.add(m);
                    byId.put(m.id, m);
                }
                chatAdapter.notifyItemRangeInserted(before, msgs.size() - before);
                if (before == 0) markVisibleRead();
                // the first call often returns only what is cached: keep going until the screen is full
                if (msgs.size() < 30) App.MAIN.post(this::loadOlder);
            }
            if (tab == T_CHAT) {
                progress.setVisibility(View.GONE);
                if (msgs.isEmpty() && chatEnded) { emptyText.setText("Chưa có tin nhắn"); emptyText.setVisibility(View.VISIBLE); }
            }
        }, e -> {
            chatLoading = false;
            progress.setVisibility(View.GONE);
            if (msgs.isEmpty()) { emptyText.error(App.errorText(e)); emptyText.setVisibility(View.VISIBLE); }
        });
    }

    /** Opens the conversation around one message (from search) and makes it blink. */
    private void jumpTo(long messageId) {
        TdApi.Message known = byId.get(messageId);
        tab = T_CHAT;
        pills.select(T_CHAT, false);
        showTab();
        if (known != null) { scrollToMessage(messageId); return; }
        Tg.send(history(messageId, -20), r -> {
            TdApi.Message[] got = ((TdApi.Messages) r).messages;
            msgs.clear();
            byId.clear();
            for (TdApi.Message m : got) { msgs.add(m); byId.put(m.id, m); }
            chatEnded = false;
            chatAdapter.notifyDataSetChanged();
            scrollToMessage(messageId);
        }, e -> Ui.snack(this, App.errorText(e)));
    }

    /** The whole chat's history, or one topic's. */
    private TdApi.Function<TdApi.Messages> history(long from, int offset) {
        if (topic == 0) return new TdApi.GetChatHistory(chatId, from, offset, 50, false);
        TdApi.GetForumTopicHistory h = new TdApi.GetForumTopicHistory();
        h.chatId = chatId;
        h.forumTopicId = topic;
        h.fromMessageId = from;
        h.offset = offset;
        h.limit = 50;
        return h;
    }

    private TdApi.MessageTopic searchTopic() {
        if (topic == 0) return null;
        TdApi.MessageTopicForum t = new TdApi.MessageTopicForum();
        t.forumTopicId = topic;
        return t;
    }

    /** Topic to send into: none for the whole chat or the "Chung" topic. */
    private int sendTopic() { return topicGeneral ? 0 : topic; }

    private void scrollToMessage(long id) {
        for (int i = 0; i < msgs.size(); i++) {
            if (msgs.get(i).id == id) {
                flashId = id;
                chatLayout.scrollToPositionWithOffset(i, Ui.dp(this, 120));
                chatAdapter.notifyItemChanged(i);
                return;
            }
        }
    }

    private void markVisibleRead() {
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < Math.min(30, msgs.size()); i++) if (!msgs.get(i).isOutgoing) ids.add(msgs.get(i).id);
        if (ids.isEmpty()) return;
        long[] a = new long[ids.size()];
        for (int i = 0; i < a.length; i++) a[i] = ids.get(i);
        Tg.markRead(chatId, a);
    }

    @Override
    public void added(TdApi.Message m) {
        if (m.chatId != chatId || byId.containsKey(m.id)) return;
        if (topic != 0 && !Tg.inTopic(m, topic)) return;
        boolean atBottom = chatLayout.findFirstVisibleItemPosition() <= 1;
        msgs.add(0, m);
        byId.put(m.id, m);
        chatAdapter.notifyItemInserted(0);
        if (msgs.size() > 1) chatAdapter.notifyItemChanged(1);
        if (atBottom || m.isOutgoing) chatList.scrollToPosition(0);
        if (!m.isOutgoing) Tg.markRead(chatId, new long[]{m.id});
        emptyText.setVisibility(View.GONE);
    }

    @Override
    public void replaced(long oldId, TdApi.Message m) {
        if (m.chatId != chatId) return;
        for (int i = 0; i < msgs.size(); i++) {
            if (msgs.get(i).id == oldId) {
                byId.remove(oldId);
                msgs.set(i, m);
                byId.put(m.id, m);
                chatAdapter.notifyItemChanged(i);
                return;
            }
        }
    }

    @Override
    public void deleted(long cid, long[] ids) {
        if (cid != chatId) return;
        for (long id : ids) {
            for (int i = 0; i < msgs.size(); i++) {
                if (msgs.get(i).id == id) {
                    msgs.remove(i);
                    byId.remove(id);
                    chatAdapter.notifyItemRemoved(i);
                    break;
                }
            }
        }
    }

    @Override
    public void content(long cid, long messageId, TdApi.MessageContent c) {
        if (cid != chatId) return;
        TdApi.Message m = byId.get(messageId);
        if (m == null) return;
        m.content = c;
        int i = msgs.indexOf(m);
        if (i >= 0) chatAdapter.notifyItemChanged(i);
    }

    private void buildInput(LinearLayout root) {
        LinearLayout rb = new LinearLayout(this);
        rb.setGravity(Gravity.CENTER_VERTICAL);
        rb.setBackgroundColor(getColor(R.color.surface));
        rb.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
        ImageView ri = new ImageView(this);
        ri.setImageResource(R.drawable.ic_reply);
        ri.setImageTintList(android.content.res.ColorStateList.valueOf(getColor(R.color.accent)));
        rb.addView(ri, new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22)));
        replyText = Ui.text(this, "", 13, getColor(R.color.text2));
        replyText.setSingleLine(true);
        replyText.setEllipsize(TextUtils.TruncateAt.END);
        replyText.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 8), 0);
        rb.addView(replyText, new LinearLayout.LayoutParams(0, -2, 1));
        ImageView rx = new ImageView(this);
        rx.setImageResource(R.drawable.ic_close);
        rx.setImageTintList(android.content.res.ColorStateList.valueOf(getColor(R.color.text2)));
        rx.setPadding(Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6));
        rx.setOnClickListener(v -> setReply(0));
        rb.addView(rx, new LinearLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 34)));
        rb.setVisibility(View.GONE);
        replyBar = rb;
        root.addView(rb, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout ib = new LinearLayout(this);
        ib.setGravity(Gravity.BOTTOM);
        ib.setPadding(Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 10));
        ImageView attach = new ImageView(this);
        attach.setImageResource(R.drawable.ic_paperclip);
        attach.setImageTintList(android.content.res.ColorStateList.valueOf(getColor(R.color.text2)));
        attach.setPadding(Ui.dp(this, 9), Ui.dp(this, 9), Ui.dp(this, 9), Ui.dp(this, 9));
        attach.setContentDescription("Gửi file");
        attach.setOnClickListener(v -> pickFile.launch(new String[]{"*/*"}));
        ib.addView(attach, new LinearLayout.LayoutParams(Ui.dp(this, 42), Ui.dp(this, 42)));
        input = new EditText(this);
        input.setHint("Nhắn tin…");
        input.setTextSize(15);
        input.setMaxLines(5);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setTextColor(getColor(R.color.text));
        input.setHintTextColor(getColor(R.color.hint));
        GradientDrawable g = new GradientDrawable();
        g.setColor(getColor(R.color.surface));
        g.setCornerRadius(Ui.dp(this, 20));
        input.setBackground(g);
        input.setPadding(Ui.dp(this, 14), Ui.dp(this, 9), Ui.dp(this, 14), Ui.dp(this, 9));
        ib.addView(input, new LinearLayout.LayoutParams(0, -2, 1));
        ImageView send = new ImageView(this);
        send.setImageResource(R.drawable.ic_send);
        send.setImageTintList(android.content.res.ColorStateList.valueOf(getColor(R.color.on_accent)));
        send.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10));
        GradientDrawable sb = new GradientDrawable();
        sb.setShape(GradientDrawable.OVAL);
        sb.setColor(getColor(R.color.accent));
        send.setBackground(sb);
        send.setContentDescription("Gửi");
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40));
        sl.setMarginStart(Ui.dp(this, 8));
        ib.addView(send, sl);
        send.setAlpha(.5f);
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { send.animate().alpha(s.toString().trim().isEmpty() ? .5f : 1f).setDuration(150).start(); }
        });
        Fx.press(send);
        send.setOnClickListener(v -> {
            String t = input.getText().toString().trim();
            if (t.isEmpty()) return;
            Tg.sendText(chatId, sendTopic(), t, replyTo, e -> Ui.snack(this, "Không gửi được: " + App.errorText(e)));
            input.setText("");
            setReply(0);
        });
        inputBar = ib;
        ib.setBackgroundColor(getColor(R.color.bg));
        ib.setClickable(true);
        root.addView(ib, new LinearLayout.LayoutParams(-1, -2));
    }

    /** Lists run under the floating bottom part, with room so the newest message / last row clears it. */
    private void padUnderFooter() {
        boolean kb = keyboardUp();
        if (kb != keyboardWas) { keyboardWas = kb; showNav(!kb); }   // typing: the keyboard needs the room
        int h = footer.getHeight();
        int cb = h + Ui.dp(this, 6), gb = h + Ui.dp(this, 24);
        if (chatList.getPaddingBottom() != cb) chatList.setPadding(chatList.getPaddingLeft(), chatList.getPaddingTop(), chatList.getPaddingRight(), cb);
        if (grid.getPaddingBottom() != gb) grid.setPadding(grid.getPaddingLeft(), grid.getPaddingTop(), grid.getPaddingRight(), gb);
    }

    /**
     * Same as the other screens: moving on through the list slides the tab bar away, a swipe back brings it
     * back, and at the start (the newest message in the chat) it always shows. The message box stays and
     * moves down into the bar's place.
     * @param atStart the list is at its start; @param forward pixels moved on through the list
     */
    private void navOnScroll(boolean atStart, int forward) {
        if (keyboardUp()) return;
        if (atStart || forward < -Ui.dp(this, 6)) showNav(true);
        else if (forward > Ui.dp(this, 4)) showNav(false);
    }

    private boolean keyboardUp() {
        androidx.core.view.WindowInsetsCompat in = androidx.core.view.ViewCompat.getRootWindowInsets(footer);
        return in != null && in.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime());
    }

    private void showNav(boolean show) {
        if (navBox == null || navHidden == !show) return;
        navHidden = !show;
        footer.animate().translationY(show ? 0 : navBox.getHeight()).setDuration(show ? 420 : 260)
                .setInterpolator(show ? Fx.spring() : Fx.inOut()).start();
    }

    private void setReply(long id) {
        replyTo = id;
        TdApi.Message m = byId.get(id);
        if (id == 0 || m == null) {
            replyBar.setVisibility(View.GONE);
            replyTo = 0;
            return;
        }
        replyText.setText((m.isOutgoing ? "Bạn" : sender(m)) + ": " + oneLine(m));
        replyBar.setVisibility(View.VISIBLE);
        input.requestFocus();
        ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(input, 0);
    }

    private String sender(TdApi.Message m) {
        if (m.senderId instanceof TdApi.MessageSenderUser) {
            String n = Tg.userName(((TdApi.MessageSenderUser) m.senderId).userId);
            if (!n.isEmpty()) return n;
        }
        if (m.senderId instanceof TdApi.MessageSenderChat) {
            TdApi.Chat c = Tg.CHATS.get(((TdApi.MessageSenderChat) m.senderId).chatId);
            if (c != null) return c.title;
        }
        return chat.title;
    }

    private String oneLine(TdApi.Message m) {
        Tg.Media x = Tg.media(m);
        if (x == null) return Tg.other(m.content);
        if (x.kind == Tg.Media.TEXT) return x.caption.replace('\n', ' ');
        return x.kind == Tg.Media.PHOTO ? "Ảnh" + (x.caption.isEmpty() ? "" : " · " + x.title())
                : (x.kind == Tg.Media.VIDEO ? "Video · " : "File · ") + (x.name.isEmpty() ? x.title() : x.name);
    }

    private void sendPicked(Uri uri) {
        if (uri == null) return;
        String name = "file";
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) name = c.getString(0);
        } catch (Exception ignored) { }
        final String fn = name.replaceAll("[\\\\/:*?\"<>|]", "_");
        final long reply = replyTo;
        Ui.snack(this, "Đang gửi " + fn + "…");
        App.bg(() -> {
            File dir = new File(getCacheDir(), "tg_upload/" + System.currentTimeMillis());
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
            File out = new File(dir, fn);
            try (InputStream in = getContentResolver().openInputStream(uri); OutputStream os = new FileOutputStream(out)) {
                if (in == null) throw new Exception("Không đọc được file");
                byte[] b = new byte[256 * 1024];
                for (int n; (n = in.read(b)) > 0; ) os.write(b, 0, n);
            }
            return out.getAbsolutePath();
        }, path -> {
            Tg.sendFile(chatId, sendTopic(), path, input.getText().toString().trim(), reply, e -> Ui.snack(this, "Không gửi được: " + App.errorText(e)));
            input.setText("");
            setReply(0);
        }, e -> Ui.snack(this, App.errorText(e)));
    }

    private void messageSheet(TdApi.Message m) {
        Tg.Media x = Tg.media(m);
        Ui.Sheet sh = new Ui.Sheet(this).header(m.isOutgoing ? "Tin của bạn" : sender(m), when(m.date) + " · " + oneLine(m), null, 0);
        boolean canWrite = Tg.isSaved(chat) || !Tg.isChannel(chat);
        if (canWrite) sh.add(R.drawable.ic_reply, "Trả lời", () -> setReply(m.id));
        if (x != null && x.kind == Tg.Media.VIDEO) {
            sh.add(R.drawable.ic_play, "Phát ngay", "Vừa tải vừa xem", null, false, () -> play(x, null));
        }
        if (x != null && x.file != null && x.kind != Tg.Media.VIDEO) {
            boolean done = Tg.downloaded(x.file);
            sh.add(done ? R.drawable.ic_open_in_new : R.drawable.ic_download, done ? "Mở bằng app" : "Tải trong app",
                    done ? null : "Xong thì mở bằng app trên máy", null, false, () -> openOrDownload(x));
        }
        if (x != null && x.file != null) {
            sh.add(R.drawable.ic_download, "Lưu vào thư mục Tải về", () -> save(x));
            sh.add(R.drawable.ic_cloud, "Gửi lên PikPak", "Chỉ kênh/nhóm công khai", null, false, () -> toPikPak(x));
        }
        String text = x != null ? x.caption : "";
        if (!text.trim().isEmpty()) {
            Matcher mt = LINK.matcher(text);
            int k = 0;
            while (mt.find() && k++ < 3) {
                String l = mt.group(1);
                sh.add(R.drawable.ic_download, l.toLowerCase(Locale.ROOT).startsWith("ed2k") ? "Mở link ed2k" : "Mở link magnet",
                        TorrentStream.nameOf(l), null, false,
                        () -> startActivity(new Intent(this, TorrentActivity.class).putExtra("magnet", l)));
            }
            sh.add(R.drawable.ic_copy, "Sao chép chữ", () -> copy(text));
        }
        sh.group().add(R.drawable.ic_forward, "Chuyển tiếp", () -> forwardPick(m))
                .add(R.drawable.ic_link, "Sao chép link tin nhắn", () -> copyLink(m.chatId, m.id));
        if (m.isOutgoing || Tg.isSaved(chat)) {
            sh.group().add(R.drawable.ic_delete, "Xoá tin nhắn", null, null, true, () ->
                    ConfirmDialog.show(this, "Xoá tin nhắn này?", "Tin bị xoá cho cả người nhận (nếu Telegram cho phép).", "Xoá",
                            () -> Tg.delete(chatId, new long[]{m.id}, e -> Ui.snack(this, App.errorText(e)))));
        }
        sh.show();
    }

    /** Chats to forward into; Saved Messages first. */
    private void forwardPick(TdApi.Message m) {
        Ui.Sheet sh = new Ui.Sheet(this).title("Chuyển tiếp tới");
        sh.add(R.drawable.ic_bookmark, "Saved Messages", "Tin nhắn đã lưu của bạn", null, false, () ->
                Tg.savedChat(c -> doForward(c.id, m), e -> Ui.snack(this, App.errorText(e))));
        int n = 0;
        for (TdApi.Chat c : Tg.mainChats()) {
            if (c.id == chatId || Tg.isSaved(c) || Tg.isChannel(c) || n++ >= 25) continue;
            sh.add(R.drawable.ic_send, Tg.title(c), Tg.isGroup(c) ? "Nhóm" : "Chat riêng", null, false, () -> doForward(c.id, m));
        }
        sh.show();
    }

    private void doForward(long to, TdApi.Message m) {
        Tg.forward(to, chatId, new long[]{m.id}, r -> Ui.snack(this, "Đã chuyển tiếp"),
                e -> Ui.snack(this, "Không chuyển được: " + App.errorText(e)));
    }

    private void searchDialog() {
        EditText q = new EditText(this);
        q.setHint("Chữ trong tin nhắn hoặc tên file");
        q.setSingleLine(true);
        FrameLayout b = new FrameLayout(this);
        b.setPadding(Ui.dp(this, 20), Ui.dp(this, 8), Ui.dp(this, 20), 0);
        b.addView(q);
        new androidx.appcompat.app.AlertDialog.Builder(this, R.style.PikPakDialog)
                .setTitle("Tìm trong chat").setView(b)
                .setPositiveButton("Tìm", (d, w) -> searchIn(q.getText().toString().trim()))
                .setNegativeButton("Huỷ", null).show();
        q.requestFocus();
    }

    private void searchIn(String query) {
        if (query.isEmpty()) return;
        TdApi.SearchChatMessages s = new TdApi.SearchChatMessages();
        s.chatId = chatId;
        s.topicId = searchTopic();
        s.query = query;
        s.limit = 50;
        Tg.send(s, r -> {
            TdApi.Message[] found = ((TdApi.FoundChatMessages) r).messages;
            if (found.length == 0) { Ui.snack(this, "Không thấy \"" + query + "\""); return; }
            Ui.Sheet sh = new Ui.Sheet(this).title(found.length + " kết quả cho \"" + query + "\"");
            for (TdApi.Message m : found) {
                sh.add(R.drawable.ic_search, oneLine(m), when(m.date), null, false, () -> jumpTo(m.id));
            }
            sh.show();
        }, e -> Ui.snack(this, App.errorText(e)));
    }

    private void openOrDownload(Tg.Media x) {
        if (Tg.downloaded(x.file)) {
            Tg.openWith(this, x.file, x.fileName(), x.mime);
            return;
        }
        float p = Tg.progress(x.file);
        if (p >= 0 && p < 1) {
            Tg.cancel(x.file);
            Ui.snack(this, "Đã dừng tải");
            return;
        }
        Tg.download(x.file, x.fileName(), f -> {
            Tg.remember(this, x);
            if (isFinishing()) return;
            // an ebook opens straight in the reading app
            if (Tg.isEbook(x) && Island.front() == this) { Tg.openWith(this, f, x.fileName(), x.mime); return; }
            Ui.snack(this, "Đã tải " + x.fileName(), "Mở", () -> Tg.openWith(this, f, x.fileName(), x.mime));
        });
        changed();
    }

    static String when(int unix) {
        if (unix <= 0) return "";
        long ms = unix * 1000L;
        if (DateUtils.isToday(ms)) return new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(ms));
        return new SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(new Date(ms));
    }

    private static String day(int unix) {
        long ms = unix * 1000L;
        if (DateUtils.isToday(ms)) return "Hôm nay";
        if (DateUtils.isToday(ms + 86400000L)) return "Hôm qua";
        return new SimpleDateFormat("EEEE, dd/MM/yyyy", new Locale("vi")).format(new Date(ms));
    }

    private class ChatAdapter extends RecyclerView.Adapter<ChatAdapter.Holder> {

        class Holder extends RecyclerView.ViewHolder {
            TextView dayChip, name, quote, text, meta, fileName, fileSub, badge;
            LinearLayout bubble, fileRow;
            FrameLayout pic;
            ImageView image, play;
            RingView ring;
            Holder(View v) { super(v); }
        }

        @NonNull @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            BaseActivity a = TgChatActivity.this;
            LinearLayout outer = new LinearLayout(a);
            outer.setOrientation(LinearLayout.VERTICAL);
            outer.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
            Holder h = new Holder(outer);
            h.dayChip = Ui.text(a, "", 12, getColor(R.color.text2));
            h.dayChip.setPadding(Ui.dp(a, 12), Ui.dp(a, 3), Ui.dp(a, 12), Ui.dp(a, 3));
            GradientDrawable dc = new GradientDrawable();
            dc.setColor(getColor(R.color.surface));
            dc.setCornerRadius(Ui.dp(a, 12));
            h.dayChip.setBackground(dc);
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-2, -2);
            dl.gravity = Gravity.CENTER_HORIZONTAL;
            dl.setMargins(0, Ui.dp(a, 10), 0, Ui.dp(a, 6));
            outer.addView(h.dayChip, dl);
            h.bubble = new LinearLayout(a);
            h.bubble.setOrientation(LinearLayout.VERTICAL);
            h.bubble.setPadding(Ui.dp(a, 10), Ui.dp(a, 7), Ui.dp(a, 10), Ui.dp(a, 6));
            h.name = Ui.text(a, "", 12, a.getColor(R.color.accent));
            h.name.setTypeface(null, Typeface.BOLD);
            h.bubble.addView(h.name, new LinearLayout.LayoutParams(-2, -2));
            h.quote = Ui.text(a, "", 12, getColor(R.color.text2));
            h.quote.setMaxLines(2);
            h.quote.setEllipsize(TextUtils.TruncateAt.END);
            h.quote.setPadding(Ui.dp(a, 8), Ui.dp(a, 2), Ui.dp(a, 4), Ui.dp(a, 2));
            LinearLayout.LayoutParams ql = new LinearLayout.LayoutParams(-2, -2);
            ql.bottomMargin = Ui.dp(a, 4);
            h.bubble.addView(h.quote, ql);
            h.pic = new FrameLayout(a);
            GradientDrawable pb = new GradientDrawable();
            pb.setColor(getColor(R.color.surface2));
            pb.setCornerRadius(Ui.dp(a, 10));
            h.pic.setBackground(pb);
            h.pic.setClipToOutline(true);
            h.image = new ImageView(a);
            h.image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            h.pic.addView(h.image, new FrameLayout.LayoutParams(-1, -1));
            h.play = new ImageView(a);
            h.play.setImageResource(R.drawable.ic_play);
            h.play.setImageTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
            GradientDrawable pl = new GradientDrawable();
            pl.setShape(GradientDrawable.OVAL);
            pl.setColor(0x99000000);
            h.play.setBackground(pl);
            h.play.setPadding(Ui.dp(a, 9), Ui.dp(a, 9), Ui.dp(a, 9), Ui.dp(a, 9));
            h.pic.addView(h.play, new FrameLayout.LayoutParams(Ui.dp(a, 44), Ui.dp(a, 44), Gravity.CENTER));
            h.badge = Ui.text(a, "", 10, 0xFFFFFFFF);
            h.badge.setPadding(Ui.dp(a, 5), Ui.dp(a, 1), Ui.dp(a, 5), Ui.dp(a, 1));
            GradientDrawable bb = new GradientDrawable();
            bb.setColor(0xCC000000);
            bb.setCornerRadius(Ui.dp(a, 5));
            h.badge.setBackground(bb);
            FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
            bl.setMargins(Ui.dp(a, 6), Ui.dp(a, 6), 0, 0);
            h.pic.addView(h.badge, bl);
            LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(Ui.dp(a, 240), Ui.dp(a, 150));
            pp.bottomMargin = Ui.dp(a, 4);
            h.bubble.addView(h.pic, pp);
            h.fileRow = new LinearLayout(a);
            h.fileRow.setGravity(Gravity.CENTER_VERTICAL);
            h.fileRow.setPadding(0, Ui.dp(a, 2), 0, Ui.dp(a, 4));
            h.ring = new RingView(a);
            h.fileRow.addView(h.ring, new LinearLayout.LayoutParams(Ui.dp(a, 42), Ui.dp(a, 42)));
            LinearLayout ft = new LinearLayout(a);
            ft.setOrientation(LinearLayout.VERTICAL);
            ft.setPadding(Ui.dp(a, 10), 0, 0, 0);
            h.fileName = Ui.text(a, "", 14, getColor(R.color.text));
            h.fileName.setMaxLines(2);
            h.fileName.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            ft.addView(h.fileName);
            h.fileSub = Ui.text(a, "", 12, getColor(R.color.bubble_meta));
            ft.addView(h.fileSub);
            h.fileRow.addView(ft, new LinearLayout.LayoutParams(0, -2, 1));
            h.bubble.addView(h.fileRow, new LinearLayout.LayoutParams(Ui.dp(a, 250), -2));
            h.text = Ui.text(a, "", 15, getColor(R.color.text));
            h.text.setLineSpacing(0, 1.15f);
            h.bubble.addView(h.text, new LinearLayout.LayoutParams(-2, -2));
            h.meta = Ui.text(a, "", 10, getColor(R.color.bubble_meta));
            LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(-2, -2);
            ml.gravity = Gravity.END;
            h.bubble.addView(h.meta, ml);
            LinearLayout.LayoutParams bl2 = new LinearLayout.LayoutParams(-2, -2);
            bl2.setMargins(Ui.dp(a, 10), Ui.dp(a, 2), Ui.dp(a, 10), Ui.dp(a, 2));
            outer.addView(h.bubble, bl2);
            swipeToReply(h);
            return h;
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position, @NonNull List<Object> payloads) {
            if (!payloads.isEmpty() && payloads.contains("progress")) { bindFile(h, msgs.get(position)); return; }
            super.onBindViewHolder(h, position, payloads);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            BaseActivity a = TgChatActivity.this;
            TdApi.Message m = msgs.get(position);
            boolean out = m.isOutgoing && !Tg.isChannel(chat);
            TdApi.Message older = position + 1 < msgs.size() ? msgs.get(position + 1) : null;
            boolean newDay = older == null || !day(older.date).equals(day(m.date));
            h.dayChip.setVisibility(newDay ? View.VISIBLE : View.GONE);
            h.dayChip.setText(day(m.date));
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) h.bubble.getLayoutParams();
            lp.gravity = out ? Gravity.END : Gravity.START;
            lp.setMarginStart(Ui.dp(a, out ? 56 : 10));
            lp.setMarginEnd(Ui.dp(a, out ? 10 : 56));
            h.bubble.setLayoutParams(lp);
            GradientDrawable bg = new GradientDrawable();
            float r = Ui.dp(a, 16), s = Ui.dp(a, 5);
            bg.setCornerRadii(out ? new float[]{r, r, r, r, s, s, r, r} : new float[]{r, r, r, r, r, r, s, s});
            boolean flash = m.id == flashId;
            int inColor = getColor(R.color.bubble_in);
            int outColor = getColor(R.color.accent);
            bg.setColor(flash ? getColor(R.color.accent2) : out ? outColor : inColor);
            h.bubble.setBackground(bg);
            if (flash) {
                flashId = 0;
                h.bubble.postDelayed(() -> { bg.setColor(out ? outColor : inColor); h.bubble.invalidate(); }, 1200);
            }
            // the purple (sent) bubble keeps white text in both themes
            int onAccent = getColor(R.color.on_accent);
            int ink = out ? onAccent : getColor(R.color.text), ink2 = out ? (onAccent & 0x00FFFFFF) | 0xCC000000 : getColor(R.color.bubble_meta);
            h.text.setTextColor(ink);
            // links: underlined on-accent in sent bubbles, accent in received ones (readable in light mode too)
            h.text.setLinkTextColor(out ? onAccent : getColor(R.color.accent));
            h.fileName.setTextColor(ink);
            h.fileSub.setTextColor(ink2);
            h.meta.setTextColor(ink2);
            h.quote.setTextColor(out ? 0xE6FFFFFF : getColor(R.color.text2));
            boolean showName = !out && Tg.isGroup(chat);
            h.name.setVisibility(showName ? View.VISIBLE : View.GONE);
            h.name.setText(sender(m));
            if (m.replyTo instanceof TdApi.MessageReplyToMessage) {
                TdApi.MessageReplyToMessage rt = (TdApi.MessageReplyToMessage) m.replyTo;
                TdApi.Message q = byId.get(rt.messageId);
                h.quote.setText(q != null ? (q.isOutgoing ? "Bạn" : sender(q)) + ": " + oneLine(q) : "Trả lời một tin nhắn");
                GradientDrawable qb = new GradientDrawable();
                qb.setColor(out ? 0x26FFFFFF : (Glass.dark(a) ? 0x1AFFFFFF : 0x0F000000));
                qb.setCornerRadius(Ui.dp(a, 6));
                h.quote.setBackground(qb);
                h.quote.setVisibility(View.VISIBLE);
                h.quote.setOnClickListener(v -> jumpTo(rt.messageId));
            } else {
                h.quote.setVisibility(View.GONE);
            }
            Tg.Media x = Tg.media(m);
            boolean media = x != null && (x.kind == Tg.Media.PHOTO || (x.kind == Tg.Media.VIDEO && (x.thumb != null || x.mini != null)));
            h.pic.setVisibility(media ? View.VISIBLE : View.GONE);
            if (media) {
                Tg.image(h.image, x.thumb, x.mini, 520);
                h.play.setVisibility(x.kind == Tg.Media.VIDEO ? View.VISIBLE : View.GONE);
                h.badge.setVisibility(x.kind == Tg.Media.VIDEO ? View.VISIBLE : View.GONE);
                h.badge.setText((x.duration > 0 ? duration(x.duration) + " · " : "") + App.humanSize(x.size()));
                h.pic.setOnClickListener(v -> { if (x.kind == Tg.Media.PHOTO) showPhoto(x, h.image); else sheet(x); });
                h.pic.setOnLongClickListener(v -> { messageSheet(m); return true; });
            }
            boolean file = x != null && x.file != null && !media;
            h.fileRow.setVisibility(file ? View.VISIBLE : View.GONE);
            if (file) {
                h.fileName.setText(x.name.isEmpty() ? x.fileName() : x.name);
                bindFile(h, m);
                h.fileRow.setOnClickListener(v -> { if (x.kind == Tg.Media.VIDEO) sheet(x); else openOrDownload(x); });
                h.fileRow.setOnLongClickListener(v -> { messageSheet(m); return true; });
            }
            String text = x == null ? Tg.other(m.content) : x.caption;
            h.text.setVisibility(text == null || text.trim().isEmpty() ? View.GONE : View.VISIBLE);
            CharSequence shown = x == null ? text : PikLinks.linkify(text, x.fmt);   // PikPak links open in the library
            h.text.setText(shown);
            h.text.setMovementMethod(PikLinks.hasLinks(shown) ? android.text.method.LinkMovementMethod.getInstance() : null);
            h.text.setTypeface(null, x == null ? Typeface.ITALIC : Typeface.NORMAL);
            String state = !out ? "" : m.sendingState instanceof TdApi.MessageSendingStatePending ? "  ◷"
                    : m.sendingState instanceof TdApi.MessageSendingStateFailed ? "  !" : "  ✓";
            h.meta.setText(when(m.date) + state);
            h.bubble.setOnLongClickListener(v -> { messageSheet(m); return true; });
            h.text.setOnLongClickListener(v -> { messageSheet(m); return true; });
        }

        private void bindFile(Holder h, TdApi.Message m) {
            Tg.Media x = Tg.media(m);
            if (x == null || x.file == null || h.fileRow.getVisibility() != View.VISIBLE) return;
            float p = Tg.progress(x.file);
            h.ring.set(x.kind == Tg.Media.VIDEO ? "▶" : x.ext().isEmpty() ? "FILE" : x.ext(), Tg.extColor(x.ext()), p);
            long total = x.size();
            TdApi.File l = Tg.latest(x.file);
            h.fileSub.setText(p >= 1 ? App.humanSize(total) + " · Đã tải · chạm để mở"
                    : p >= 0 ? App.humanSize(l.local.downloadedSize) + " / " + App.humanSize(total) + " · chạm để dừng"
                    : App.humanSize(total) + (x.kind == Tg.Media.VIDEO ? " · chạm để phát" : " · chạm để tải"));
        }

        @Override public int getItemCount() { return msgs.size(); }
    }

    /** Drag a bubble to the right to reply to it. */
    private void swipeToReply(ChatAdapter.Holder h) {
        final float slop = ViewConfiguration.get(this).getScaledTouchSlop();
        final float limit = Ui.dp(this, 72), trigger = Ui.dp(this, 56);
        final float[] start = new float[2];
        final boolean[] dragging = {false};
        View.OnTouchListener l = (v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    start[0] = e.getRawX();
                    start[1] = e.getRawY();
                    dragging[0] = false;
                    break;
                case MotionEvent.ACTION_MOVE: {
                    float dx = e.getRawX() - start[0], dy = e.getRawY() - start[1];
                    if (!dragging[0] && dx > slop * 1.5f && Math.abs(dx) > Math.abs(dy) * 1.6f
                            && (Tg.isSaved(chat) || !Tg.isChannel(chat))) {
                        dragging[0] = true;
                        h.itemView.getParent().requestDisallowInterceptTouchEvent(true);
                        v.cancelLongPress();
                        h.bubble.cancelLongPress();
                    }
                    if (dragging[0]) {
                        h.bubble.setTranslationX(Math.min(limit, Math.max(0, dx)) * 0.85f);
                        return true;
                    }
                    break;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (dragging[0]) {
                        if (h.bubble.getTranslationX() >= trigger * 0.85f && e.getActionMasked() == MotionEvent.ACTION_UP) {
                            int pos = h.getBindingAdapterPosition();
                            if (pos >= 0 && pos < msgs.size()) {
                                h.itemView.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                                setReply(msgs.get(pos).id);
                            }
                        }
                        h.bubble.animate().translationX(0).setDuration(400).setInterpolator(Fx.spring()).start();
                        dragging[0] = false;
                        return true;
                    }
                    break;
            }
            return false;
        };
        h.itemView.setOnTouchListener(l);
        h.bubble.setOnTouchListener(l);
        h.text.setOnTouchListener(l);
    }

    // ---- media lists ------------------------------------------------------------------------------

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
        if (loading || ended || tab == T_CHAT) return;
        loading = true;
        progress.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        final int gen = generation;
        TdApi.SearchChatMessages s = new TdApi.SearchChatMessages();
        s.chatId = chatId;
        s.topicId = searchTopic();
        s.query = "";
        s.fromMessageId = nextFrom;
        s.offset = 0;
        s.limit = 60;
        s.filter = tab == T_VIDEO ? new TdApi.SearchMessagesFilterVideo()
                : tab == T_PHOTO ? new TdApi.SearchMessagesFilterPhoto() : new TdApi.SearchMessagesFilterDocument();
        Tg.send(s, r -> {
            if (gen != generation) return;
            loading = false;
            progress.setVisibility(View.GONE);
            TdApi.FoundChatMessages fm = (TdApi.FoundChatMessages) r;
            nextFrom = fm.nextFromMessageId;
            if (nextFrom == 0) ended = true;
            int before = items.size();
            for (TdApi.Message m : fm.messages) {
                Tg.Media x = Tg.media(m);
                if (x != null && x.kind != Tg.Media.TEXT) items.add(x);
            }
            adapter.notifyItemRangeInserted(before, items.size() - before);
            if (before == 0) Fx.revealList(grid);
            if (items.isEmpty() && ended) {
                emptyText.show(tab == T_VIDEO ? R.drawable.ic_play_circle : tab == T_PHOTO ? R.drawable.ic_image : R.drawable.ic_paperclip,
                        tab == T_VIDEO ? "Chat này chưa có video" : tab == T_PHOTO ? "Chưa có ảnh" : "Chưa có file", null);
                emptyText.setVisibility(View.VISIBLE);
            }
        }, e -> {
            if (gen != generation) return;
            loading = false;
            progress.setVisibility(View.GONE);
            if (items.isEmpty()) { emptyText.error(App.errorText(e)); emptyText.setVisibility(View.VISIBLE); }
            else Ui.snack(this, App.errorText(e));
        });
    }

    // ---- actions ------------------------------------------------------------------------------------

    private void open(Tg.Media m) {
        if (m.kind == Tg.Media.PHOTO) { showPhoto(m); return; }
        if (m.kind == Tg.Media.FILE) { openOrDownload(m); return; }
        sheet(m);
    }

    private void sheet(Tg.Media m) {
        boolean done = Tg.downloaded(m.file);
        String sub = (m.size() > 0 ? App.humanSize(m.size()) : "")
                + (m.duration > 0 ? " · " + duration(m.duration) : "")
                + (done ? " · đã tải trong app" : "");
        Ui.Sheet sh = new Ui.Sheet(this).header(m.title(), sub, null, 0);
        if (m.kind == Tg.Media.VIDEO) {
            sh.add(R.drawable.ic_play, "Phát ngay", done ? "Phát từ bản đã tải" : "Vừa tải vừa xem, tua được", null, false, () -> play(m, null));
            sh.add(R.drawable.ic_play, "Phát bằng…", "Chọn trình phát", null, false, () -> play(m, Prefs.PLAYER_ASK));
        } else {
            sh.add(done ? R.drawable.ic_open_in_new : R.drawable.ic_download, done ? "Mở bằng app" : "Tải trong app", () -> openOrDownload(m));
        }
        sh.group()
                .add(R.drawable.ic_cloud, "Gửi lên PikPak", "PikPak tự tải về cloud (chỉ kênh/nhóm công khai)", null, false, () -> toPikPak(m))
                .add(R.drawable.ic_download, "Lưu vào thư mục Tải về", "Theo dõi ở mục Tải xuống", null, false, () -> save(m))
                .add(R.drawable.ic_reply, "Xem trong chat", () -> jumpTo(m.messageId))
                .add(R.drawable.ic_link, "Sao chép link tin nhắn", () -> copyLink(m.chatId, m.messageId));
        if (!m.caption.trim().isEmpty()) sh.add(R.drawable.ic_copy, "Sao chép chú thích", () -> copy(m.caption));
        if (done) sh.group().add(R.drawable.ic_delete, "Xoá bản đã tải trong app", null, null, true, () ->
                Tg.send(new TdApi.DeleteFile(Tg.latest(m.file).id), r -> { Ui.snack(this, "Đã xoá"); adapter.notifyDataSetChanged(); },
                        e -> Ui.snack(this, App.errorText(e))));
        sh.show();
    }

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

    /** #061: the picture grows out of its bubble or tile; long-press it for the full viewer. */
    private void showPhoto(Tg.Media m, ImageView from) {
        if (m.file == null) return;
        if (from == null || from.getDrawable() == null) { showPhoto(m); return; }
        Lightbox.show(this, from, big -> App.bg(() -> LocalServer.url(Tg.source(m)), url -> {
            ImageView tmp = new ImageView(this);
            ImageLoader.load(tmp, url, ImageLoader.FULL, 2048, b -> { if (b != null) big.setImageBitmap(b); });
        }, e -> { }), () -> showPhoto(m));
    }

    private void showPhoto(Tg.Media m) {
        if (m.file == null) return;
        App.bg(() -> LocalServer.url(Tg.source(m)), url -> {
            ArrayList<String> urls = new ArrayList<>();
            urls.add(url);
            startActivity(new Intent(this, ImageActivity.class).putStringArrayListExtra("urls", urls));
        }, e -> Ui.snack(this, App.errorText(e)));
    }

    private void link(long cid, long mid, App.Done<TdApi.MessageLink> done) {
        TdApi.GetMessageLink g = new TdApi.GetMessageLink();
        g.chatId = cid;
        g.messageId = mid;
        g.pollOptionId = "";
        Tg.send(g, r -> done.ok((TdApi.MessageLink) r), e -> Ui.snack(this, "Không lấy được link: " + App.errorText(e)));
    }

    private void copyLink(long cid, long mid) { link(cid, mid, l -> copy(l.link)); }

    private void copy(String s) {
        ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("telegram", s));
        Ui.snack(this, "Đã sao chép");
    }

    private void toPikPak(Tg.Media m) {
        if (!api().isLoggedIn()) { Ui.snack(this, "Hãy đăng nhập PikPak trước"); return; }
        link(m.chatId, m.messageId, l -> {
            if (!l.isPublic) {
                Ui.snack(this, "Đây là chat riêng tư nên PikPak không tải được. Hãy dùng \"Lưu vào thư mục\".");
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

    // ---- video / photo / file lists ------------------------------------------------------------

    private class Adapter extends RecyclerView.Adapter<Adapter.Holder> {
        private static final int GRID = 0, ROW = 1;

        class Holder extends RecyclerView.ViewHolder {
            ImageView image;
            RingView ring;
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
            h.ring = new RingView(a);
            LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(Ui.dp(a, 44), Ui.dp(a, 44));
            il.setMarginEnd(Ui.dp(a, 12));
            row.addView(h.ring, il);
            LinearLayout mid = new LinearLayout(a);
            mid.setOrientation(LinearLayout.VERTICAL);
            h.title = Ui.text(a, "", 14, getColor(R.color.text));
            h.title.setMaxLines(2);
            h.title.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            mid.addView(h.title);
            h.sub = Ui.text(a, "", 12, getColor(R.color.text2));
            h.sub.setSingleLine(true);
            h.sub.setPadding(0, Ui.dp(a, 2), 0, 0);
            mid.addView(h.sub);
            row.addView(mid, new LinearLayout.LayoutParams(0, -2, 1));
            h.corner = Ui.text(a, "", 12, 0xFFFFFFFF);
            h.corner.setPadding(Ui.dp(a, 10), Ui.dp(a, 4), Ui.dp(a, 10), Ui.dp(a, 4));
            row.addView(h.corner);
            return h;
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position, @NonNull List<Object> payloads) {
            if (!payloads.isEmpty() && payloads.contains("progress") && getItemViewType(position) == ROW) {
                bindRowState(h, items.get(position));
                return;
            }
            super.onBindViewHolder(h, position, payloads);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            Tg.Media m = items.get(position);
            if (getItemViewType(position) == GRID) {
                boolean done = Tg.downloaded(m.file);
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
                h.title.setText(m.name.isEmpty() ? m.title() : m.name);
                bindRowState(h, m);
            }
            h.itemView.setOnClickListener(v -> { if (m.kind == Tg.Media.PHOTO) showPhoto(m, h.image); else open(m); });
            h.itemView.setOnLongClickListener(v -> { sheet(m); return true; });
        }

        private void bindRowState(Holder h, Tg.Media m) {
            float p = Tg.progress(m.file);
            h.ring.set(m.kind == Tg.Media.VIDEO ? "▶" : m.ext().isEmpty() ? "FILE" : m.ext(), Tg.extColor(m.ext()), p);
            h.sub.setText(App.humanSize(m.size()) + " · " + TelegramActivity.when(m.date));
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(Ui.dp(TgChatActivity.this, 12));
            if (p >= 1) {
                g.setColor(0xFF2EBD6B);
                h.corner.setText(m.kind == Tg.Media.VIDEO ? "Phát" : "Mở");
            } else if (p >= 0) {
                g.setColor(getColor(R.color.surface2));
                h.corner.setText(Math.round(p * 100) + "%");
            } else {
                g.setColor(getColor(R.color.surface2));
                h.corner.setText(m.kind == Tg.Media.VIDEO ? "Phát" : "Tải");
            }
            h.corner.setBackground(g);
        }

        @Override public int getItemCount() { return items.size(); }
    }
}
