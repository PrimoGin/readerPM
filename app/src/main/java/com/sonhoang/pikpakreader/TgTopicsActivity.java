package com.sonhoang.pikpakreader;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import com.google.android.material.appbar.MaterialToolbar;

import org.drinkless.tdlib.TdApi;

import java.util.ArrayList;
import java.util.List;

/**
 * A group split into topics (a forum): its topics first, like Telegram, with an "Tất cả" row on
 * top that opens the whole group mixed, as before. A topic opens the chat for that topic only.
 */
public class TgTopicsActivity extends BaseActivity {

    private static final int MAX_TOPICS = 500;

    private long chatId;
    private TdApi.Chat chat;
    private final List<TdApi.ForumTopic> topics = new ArrayList<>();
    private LinearLayout list;
    private ProgressBar progress;
    private TextView emptyText;
    private int generation;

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
            getSupportActionBar().setTitle(Tg.title(chat));
            getSupportActionBar().setSubtitle("Nhóm có chủ đề");
        }
        FrameLayout frame = new FrameLayout(this);
        ScrollView sv = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 24));
        sv.addView(list, new FrameLayout.LayoutParams(-1, -2));
        frame.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        emptyText = Ui.text(this, "", 14, getColor(R.color.text2));
        emptyText.setGravity(Gravity.CENTER);
        emptyText.setPadding(Ui.dp(this, 30), 0, Ui.dp(this, 30), 0);
        emptyText.setVisibility(View.GONE);
        frame.addView(emptyText, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        progress = new ProgressBar(this);
        frame.addView(progress, new FrameLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36), Gravity.CENTER));
        root.addView(frame, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        render();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // unread counts change after reading a topic
        load();
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) { finish(); return true; }
        return super.onOptionsItemSelected(item);
    }

    private void load() {
        final int gen = ++generation;
        final List<TdApi.ForumTopic> got = new ArrayList<>();
        page(gen, got, 0, 0, 0);
    }

    private void page(int gen, List<TdApi.ForumTopic> got, int offDate, long offMsg, int offTopic) {
        TdApi.GetForumTopics q = new TdApi.GetForumTopics();
        q.chatId = chatId;
        q.query = "";
        q.offsetDate = offDate;
        q.offsetMessageId = offMsg;
        q.offsetForumTopicId = offTopic;
        q.limit = 100;
        Tg.send(q, r -> {
            if (gen != generation) return;
            TdApi.ForumTopics ft = (TdApi.ForumTopics) r;
            for (TdApi.ForumTopic t : ft.topics) got.add(t);
            boolean more = ft.topics.length > 0 && got.size() < MAX_TOPICS
                    && (ft.nextOffsetDate != 0 || ft.nextOffsetMessageId != 0 || ft.nextOffsetForumTopicId != 0);
            if (more) { page(gen, got, ft.nextOffsetDate, ft.nextOffsetMessageId, ft.nextOffsetForumTopicId); return; }
            topics.clear();
            topics.addAll(got);
            render();
        }, e -> {
            if (gen != generation) return;
            progress.setVisibility(View.GONE);
            if (topics.isEmpty()) { emptyText.setText(App.errorText(e)); emptyText.setVisibility(View.VISIBLE); }
        });
    }

    private void render() {
        list.removeAllViews();
        LinearLayout all = Ui.group(this);
        Ui.addRow(this, all, Ui.row(this, R.drawable.ic_view_list, "Tất cả",
                "Tin của mọi chủ đề trộn chung", chat.unreadCount > 0 ? count(chat.unreadCount) : null, false,
                () -> startActivity(new Intent(this, TgChatActivity.class).putExtra("chat", chatId))));
        list.addView(all);
        if (topics.isEmpty()) return;
        progress.setVisibility(View.GONE);
        TextView head = Ui.text(this, topics.size() + " chủ đề", 13, getColor(R.color.text2));
        head.setPadding(Ui.dp(this, 26), Ui.dp(this, 8), 0, Ui.dp(this, 6));
        list.addView(head);
        LinearLayout g = Ui.group(this);
        for (TdApi.ForumTopic t : topics) {
            TdApi.ForumTopicInfo info = t.info;
            String name = info.name == null || info.name.isEmpty() ? (info.isGeneral ? "Chung" : "Chủ đề") : info.name;
            StringBuilder sub = new StringBuilder();
            if (t.isPinned) sub.append("Ghim · ");
            if (info.isClosed) sub.append("Đã đóng · ");
            if (t.lastMessage != null) sub.append(Tg.preview(t.lastMessage)).append(" · ").append(TgChatActivity.when(t.lastMessage.date));
            String s = sub.toString();
            if (s.endsWith(" · ")) s = s.substring(0, s.length() - 3);
            final int id = info.forumTopicId;
            final boolean general = info.isGeneral;
            Ui.addRow(this, g, Ui.row(this, info.isClosed ? R.drawable.ic_lock : R.drawable.ic_folder, name, s,
                    t.unreadCount > 0 ? count(t.unreadCount) : null, false,
                    () -> startActivity(new Intent(this, TgChatActivity.class).putExtra("chat", chatId)
                            .putExtra("topic", id).putExtra("topicName", name).putExtra("general", general))));
        }
        list.addView(g);
    }

    private static String count(int n) { return n > 999 ? "999+" : String.valueOf(n); }
}
