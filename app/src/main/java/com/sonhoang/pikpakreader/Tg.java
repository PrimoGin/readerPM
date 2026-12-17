package com.sonhoang.pikpakreader;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Build;
import android.util.LruCache;
import android.widget.ImageView;

import org.drinkless.tdlib.Client;
import org.drinkless.tdlib.TdApi;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Telegram through TDLib: one client for the whole app, the login state, the chat cache and
 * downloads that a player can read while they are still coming in.
 * The api_id / api_hash belong to the user (my.telegram.org) and are kept encrypted.
 */
public final class Tg {

    public interface Listener { void changed(); }

    private static Client client;
    private static Context app;
    private static volatile TdApi.AuthorizationState state;
    private static volatile String lastError;
    public static final Map<Long, TdApi.Chat> CHATS = new ConcurrentHashMap<>();
    private static final Map<Integer, TdApi.File> FILES = new ConcurrentHashMap<>();
    private static final Map<Integer, List<App.Done<TdApi.File>>> FILE_WAIT = new ConcurrentHashMap<>();
    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();
    public static final Map<Long, TdApi.User> USERS = new ConcurrentHashMap<>();
    private static volatile long myId;

    /** New, sent, changed and deleted messages, for the open chat (called on the main thread). */
    public interface MessageListener {
        void added(TdApi.Message m);
        void replaced(long oldId, TdApi.Message m);
        void deleted(long chatId, long[] ids);
        void content(long chatId, long messageId, TdApi.MessageContent c);
    }

    private static final List<MessageListener> MSG = new CopyOnWriteArrayList<>();
    private static final List<Listener> FILE_LISTENERS = new CopyOnWriteArrayList<>();

    public static void listenMessages(MessageListener l) { MSG.add(l); }

    public static void unlistenMessages(MessageListener l) { MSG.remove(l); }

    /** Called (throttled) while files download, to redraw progress. */
    public static void listenFiles(Listener l) { FILE_LISTENERS.add(l); }

    public static void unlistenFiles(Listener l) { FILE_LISTENERS.remove(l); }

    private static boolean fileQueued;

    private static void fileChanged() {
        synchronized (Tg.class) {
            if (fileQueued) return;
            fileQueued = true;
        }
        App.MAIN.postDelayed(() -> {
            synchronized (Tg.class) { fileQueued = false; }
            for (Listener l : FILE_LISTENERS) l.changed();
        }, 250);
    }

    public static long myId() { return myId; }

    public static String userName(long id) {
        TdApi.User u = USERS.get(id);
        if (u == null) return "";
        String n = ((u.firstName == null ? "" : u.firstName) + " " + (u.lastName == null ? "" : u.lastName)).trim();
        return n.isEmpty() ? "Người dùng" : n;
    }
    private static final LruCache<Integer, Bitmap> BITMAPS = new LruCache<Integer, Bitmap>(24 * 1024 * 1024) {
        @Override protected int sizeOf(Integer k, Bitmap b) { return b.getByteCount(); }
    };
    private static boolean notifyQueued;

    private Tg() { }

    // ---- credentials -------------------------------------------------------------------------

    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("telegram", Context.MODE_PRIVATE); }

    public static boolean hasKeys(Context c) { return apiId(c) > 0 && !apiHash(c).isEmpty(); }

    public static int apiId(Context c) {
        try { return Integer.parseInt(Secret.dec(sp(c).getString("api_id", ""))); } catch (Exception e) { return 0; }
    }

    public static String apiHash(Context c) {
        String v = Secret.dec(sp(c).getString("api_hash", ""));
        return v == null ? "" : v;
    }

    public static void saveKeys(Context c, int id, String hash) {
        sp(c).edit().putString("api_id", Secret.enc(String.valueOf(id))).putString("api_hash", Secret.enc(hash.trim())).apply();
    }

    /** True once the user has logged in at least once (so the source list can show "Telegram"). */
    public static boolean everLoggedIn(Context c) { return sp(c).getBoolean("ready_once", false); }

    // ---- client ------------------------------------------------------------------------------

    public static synchronized void start(Context c) {
        app = c.getApplicationContext();
        if (client != null || !hasKeys(app)) return;
        try { Client.execute(new TdApi.SetLogVerbosityLevel(1)); } catch (Throwable ignored) { }
        final Client[] mine = new Client[1];
        // Updates from a client that was already replaced (reset, new keys) are ignored.
        mine[0] = Client.create(o -> { if (mine[0] == null || mine[0] == client) onUpdate(o); }, e -> { }, e -> { });
        client = mine[0];
    }

    public static boolean started() { return client != null; }

    public static TdApi.AuthorizationState state() { return state; }

    public static boolean ready() { return state instanceof TdApi.AuthorizationStateReady; }

    public static String takeError() { String e = lastError; lastError = null; return e; }

    public static void listen(Listener l) { LISTENERS.add(l); }

    public static void unlisten(Listener l) { LISTENERS.remove(l); }

    private static void changed() {
        synchronized (Tg.class) {
            if (notifyQueued) return;
            notifyQueued = true;
        }
        App.MAIN.postDelayed(() -> {
            synchronized (Tg.class) { notifyQueued = false; }
            for (Listener l : LISTENERS) l.changed();
        }, 120);
    }

    /** Sends a request; {@code ok} and {@code fail} run on the main thread. */
    public static void send(TdApi.Function f, App.Done<TdApi.Object> ok, App.Fail fail) {
        Client c = client;
        if (c == null) {
            if (fail != null) App.MAIN.post(() -> fail.err(new IOException("Telegram chưa khởi động")));
            return;
        }
        c.send(f, r -> App.MAIN.post(() -> {
            if (r instanceof TdApi.Error) {
                if (fail != null) fail.err(new IOException(errorText((TdApi.Error) r)));
            } else if (ok != null) ok.ok(r);
        }));
    }

    /** Sends and waits (never on the main thread). */
    public static TdApi.Object call(TdApi.Function f, long timeoutMs) throws IOException {
        Client c = client;
        if (c == null) throw new IOException("Telegram chưa khởi động");
        AtomicReference<TdApi.Object> out = new AtomicReference<>();
        CountDownLatch latch = new CountDownLatch(1);
        c.send(f, r -> { out.set(r); latch.countDown(); });
        try {
            if (!latch.await(timeoutMs, TimeUnit.MILLISECONDS)) throw new IOException("Telegram không phản hồi");
        } catch (InterruptedException e) {
            throw new IOException(e);
        }
        TdApi.Object r = out.get();
        if (r instanceof TdApi.Error) throw new IOException(errorText((TdApi.Error) r));
        return r;
    }

    public static String errorText(TdApi.Error e) {
        String m = e.message == null ? "" : e.message;
        if (m.contains("PHONE_NUMBER_INVALID")) return "Số điện thoại không đúng";
        if (m.contains("PHONE_CODE_INVALID")) return "Mã xác nhận không đúng";
        if (m.contains("PHONE_CODE_EXPIRED")) return "Mã đã hết hạn, hãy gửi lại";
        if (m.contains("PASSWORD_HASH_INVALID")) return "Mật khẩu 2 lớp không đúng";
        if (m.contains("API_ID_INVALID") || m.contains("API_ID_PUBLISHED_FLOOD")) return "API ID / API hash không hợp lệ";
        if (m.startsWith("Too Many Requests") || m.contains("FLOOD_WAIT")) return "Telegram tạm chặn vì thử quá nhiều lần, hãy đợi rồi thử lại";
        if (m.contains("CHAT_FORWARDS_RESTRICTED") || m.contains("protected")) return "Kênh này chặn lưu nội dung";
        return m.isEmpty() ? "Lỗi Telegram " + e.code : m;
    }

    private static void onUpdate(TdApi.Object o) {
        if (o instanceof TdApi.UpdateAuthorizationState) {
            onAuth(((TdApi.UpdateAuthorizationState) o).authorizationState);
        } else if (o instanceof TdApi.UpdateNewChat) {
            TdApi.Chat ch = ((TdApi.UpdateNewChat) o).chat;
            CHATS.put(ch.id, ch);
            changed();
        } else if (o instanceof TdApi.UpdateChatTitle) {
            TdApi.UpdateChatTitle u = (TdApi.UpdateChatTitle) o;
            TdApi.Chat ch = CHATS.get(u.chatId);
            if (ch != null) { ch.title = u.title; changed(); }
        } else if (o instanceof TdApi.UpdateChatPhoto) {
            TdApi.UpdateChatPhoto u = (TdApi.UpdateChatPhoto) o;
            TdApi.Chat ch = CHATS.get(u.chatId);
            if (ch != null) { ch.photo = u.photo; changed(); }
        } else if (o instanceof TdApi.UpdateChatLastMessage) {
            TdApi.UpdateChatLastMessage u = (TdApi.UpdateChatLastMessage) o;
            TdApi.Chat ch = CHATS.get(u.chatId);
            if (ch != null) {
                ch.lastMessage = u.lastMessage;
                if (u.positions != null && u.positions.length > 0) ch.positions = u.positions;
                changed();
            }
        } else if (o instanceof TdApi.UpdateChatPosition) {
            TdApi.UpdateChatPosition u = (TdApi.UpdateChatPosition) o;
            TdApi.Chat ch = CHATS.get(u.chatId);
            if (ch != null && u.position != null) {
                List<TdApi.ChatPosition> ps = new ArrayList<>();
                if (ch.positions != null) for (TdApi.ChatPosition p : ch.positions) {
                    if (!sameList(p.list, u.position.list)) ps.add(p);
                }
                if (u.position.order != 0) ps.add(u.position);
                ch.positions = ps.toArray(new TdApi.ChatPosition[0]);
                changed();
            }
        } else if (o instanceof TdApi.UpdateChatReadInbox) {
            TdApi.UpdateChatReadInbox u = (TdApi.UpdateChatReadInbox) o;
            TdApi.Chat ch = CHATS.get(u.chatId);
            if (ch != null) { ch.unreadCount = u.unreadCount; changed(); }
        } else if (o instanceof TdApi.UpdateUser) {
            TdApi.User u = ((TdApi.UpdateUser) o).user;
            USERS.put(u.id, u);
        } else if (o instanceof TdApi.UpdateNewMessage) {
            TdApi.Message m = ((TdApi.UpdateNewMessage) o).message;
            App.MAIN.post(() -> { for (MessageListener l : MSG) l.added(m); });
        } else if (o instanceof TdApi.UpdateMessageSendSucceeded) {
            TdApi.UpdateMessageSendSucceeded u = (TdApi.UpdateMessageSendSucceeded) o;
            App.MAIN.post(() -> { for (MessageListener l : MSG) l.replaced(u.oldMessageId, u.message); });
        } else if (o instanceof TdApi.UpdateDeleteMessages) {
            TdApi.UpdateDeleteMessages u = (TdApi.UpdateDeleteMessages) o;
            if (u.isPermanent) App.MAIN.post(() -> { for (MessageListener l : MSG) l.deleted(u.chatId, u.messageIds); });
        } else if (o instanceof TdApi.UpdateMessageContent) {
            TdApi.UpdateMessageContent u = (TdApi.UpdateMessageContent) o;
            App.MAIN.post(() -> { for (MessageListener l : MSG) l.content(u.chatId, u.messageId, u.newContent); });
        } else if (o instanceof TdApi.UpdateFile) {
            TdApi.File f = ((TdApi.UpdateFile) o).file;
            FILES.put(f.id, f);
            fileChanged();
            if (f.local != null && f.local.isDownloadingCompleted) {
                List<App.Done<TdApi.File>> w = FILE_WAIT.remove(f.id);
                if (w != null) for (App.Done<TdApi.File> d : w) App.MAIN.post(() -> d.ok(f));
            }
        }
    }

    private static boolean sameList(TdApi.ChatList a, TdApi.ChatList b) {
        if (a == null || b == null) return a == b;
        if (a.getClass() != b.getClass()) return false;
        if (a instanceof TdApi.ChatListFolder) return ((TdApi.ChatListFolder) a).chatFolderId == ((TdApi.ChatListFolder) b).chatFolderId;
        return true;
    }

    private static void onAuth(TdApi.AuthorizationState s) {
        state = s;
        if (s instanceof TdApi.AuthorizationStateWaitTdlibParameters) {
            TdApi.SetTdlibParameters p = new TdApi.SetTdlibParameters();
            p.useTestDc = false;
            p.databaseDirectory = new File(app.getFilesDir(), "tdlib").getAbsolutePath();
            File ext = app.getExternalFilesDir(null);
            p.filesDirectory = new File(ext != null ? ext : app.getFilesDir(), "telegram").getAbsolutePath();
            p.databaseEncryptionKey = new byte[0];
            p.useFileDatabase = true;
            p.useChatInfoDatabase = true;
            p.useMessageDatabase = true;
            p.useSecretChats = false;
            p.apiId = apiId(app);
            p.apiHash = apiHash(app);
            p.systemLanguageCode = Locale.getDefault().getLanguage();
            p.deviceModel = Build.MANUFACTURER + " " + Build.MODEL;
            p.systemVersion = "Android " + Build.VERSION.RELEASE;
            String ver = "4";
            try { ver = app.getPackageManager().getPackageInfo(app.getPackageName(), 0).versionName; } catch (Exception ignored) { }
            p.applicationVersion = "readerPM " + ver;
            client.send(p, r -> {
                if (r instanceof TdApi.Error) { lastError = errorText((TdApi.Error) r); changed(); }
            });
        } else if (s instanceof TdApi.AuthorizationStateReady) {
            sp(app).edit().putBoolean("ready_once", true).apply();
            client.send(new TdApi.GetMe(), r -> {
                if (r instanceof TdApi.User) { myId = ((TdApi.User) r).id; USERS.put(myId, (TdApi.User) r); changed(); }
            });
            client.send(new TdApi.LoadChats(new TdApi.ChatListMain(), 200), r -> changed());
            trim(3L << 30);
        } else if (s instanceof TdApi.AuthorizationStateClosed) {
            synchronized (Tg.class) { client = null; }
            CHATS.clear();
            FILES.clear();
            // After logging out a new client waits for the next login.
            if (hasKeys(app)) App.MAIN.post(() -> start(app));
        }
        changed();
    }

    public static void setPhone(String phone, App.Fail fail) {
        send(new TdApi.SetAuthenticationPhoneNumber(phone, null), null, fail);
    }

    public static void setCode(String code, App.Fail fail) { send(new TdApi.CheckAuthenticationCode(code), null, fail); }

    public static void setPassword(String pw, App.Fail fail) { send(new TdApi.CheckAuthenticationPassword(pw), null, fail); }

    public static void resendCode(App.Fail fail) { send(new TdApi.ResendAuthenticationCode(), null, fail); }

    public static void logOut() { send(new TdApi.LogOut(), null, null); }

    /** Forgets the keys too (wrong api_id): closes the client and wipes its database. */
    public static void reset(Context c) {
        sp(c).edit().clear().apply();
        Client cl = client;
        client = null;
        state = null;
        CHATS.clear();
        if (cl != null) cl.send(new TdApi.Destroy(), r -> { });
    }

    public static void loadMoreChats() {
        Client c = client;
        if (c != null) c.send(new TdApi.LoadChats(new TdApi.ChatListMain(), 100), r -> changed());
    }

    /** Main-list chats, pinned first, newest first. */
    public static List<TdApi.Chat> mainChats() {
        List<TdApi.Chat> out = new ArrayList<>();
        for (TdApi.Chat ch : CHATS.values()) {
            TdApi.ChatPosition p = pos(ch);
            if (p != null && p.order != 0) out.add(ch);
        }
        Collections.sort(out, (a, b) -> {
            TdApi.ChatPosition pa = pos(a), pb = pos(b);
            if (pa.isPinned != pb.isPinned) return pa.isPinned ? -1 : 1;
            return Long.compare(pb.order, pa.order);
        });
        return out;
    }

    private static TdApi.ChatPosition pos(TdApi.Chat ch) {
        TdApi.ChatPosition[] ps = ch.positions;
        if (ps != null) for (TdApi.ChatPosition p : ps) if (p.list instanceof TdApi.ChatListMain) return p;
        return null;
    }

    public static boolean isChannel(TdApi.Chat ch) {
        return ch.type instanceof TdApi.ChatTypeSupergroup && ((TdApi.ChatTypeSupergroup) ch.type).isChannel;
    }

    public static boolean isGroup(TdApi.Chat ch) {
        return ch.type instanceof TdApi.ChatTypeBasicGroup
                || (ch.type instanceof TdApi.ChatTypeSupergroup && !((TdApi.ChatTypeSupergroup) ch.type).isChannel);
    }

    // ---- messages ------------------------------------------------------------------------------

    /** What a message holds, flattened: a video (or video file), a photo, a file, or text. */
    public static final class Media {
        public static final int VIDEO = 0, PHOTO = 1, FILE = 2, TEXT = 3;
        public int kind;
        public long chatId, messageId;
        public int date;
        public String name = "", caption = "", mime = "";
        public TdApi.FormattedText fmt;   // caption with its links (hidden text links included)
        public int duration;
        public TdApi.File file;
        public TdApi.File thumb;
        public TdApi.Minithumbnail mini;
        public TdApi.Photo photo;

        public long size() { return file == null ? 0 : file.size > 0 ? file.size : file.expectedSize; }

        /** File extension in upper case ("EPUB"), or "" */
        public String ext() {
            int dot = name.lastIndexOf('.');
            return dot > 0 && dot >= name.length() - 6 ? name.substring(dot + 1).toUpperCase(Locale.ROOT) : "";
        }

        public String title() {
            String cap = caption.trim();
            if (!cap.isEmpty()) {
                int nl = cap.indexOf('\n');
                String first = nl > 0 ? cap.substring(0, nl).trim() : cap;
                if (first.length() > 3) return first.length() > 120 ? first.substring(0, 120) + "…" : first;
            }
            return name.isEmpty() ? (kind == PHOTO ? "Ảnh" : kind == VIDEO ? "Video" : "Tin nhắn") : name;
        }

        /** The name a saved copy gets: the file name, or the caption's first line plus an extension. */
        public String fileName() {
            if (!name.isEmpty()) return name;
            String base = title().replaceAll("[\\\\/:*?\"<>|\\n]", " ").trim();
            if (base.length() > 80) base = base.substring(0, 80).trim();
            String ext = kind == PHOTO ? ".jpg" : mime.contains("webm") ? ".webm" : mime.contains("matroska") ? ".mkv" : ".mp4";
            return (base.isEmpty() ? "telegram_" + messageId : base) + ext;
        }
    }

    private static final String[] VIDEO_EXT = {".mp4", ".mkv", ".avi", ".mov", ".wmv", ".m4v", ".ts", ".webm", ".flv", ".rmvb", ".3gp"};

    public static boolean looksVideo(String name, String mime) {
        if (mime != null && mime.startsWith("video/")) return true;
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        for (String e : VIDEO_EXT) if (n.endsWith(e)) return true;
        return false;
    }

    public static Media media(TdApi.Message m) {
        Media x = new Media();
        x.chatId = m.chatId;
        x.messageId = m.id;
        x.date = m.date;
        TdApi.MessageContent c = m.content;
        if (c instanceof TdApi.MessageVideo) {
            TdApi.MessageVideo v = (TdApi.MessageVideo) c;
            x.kind = Media.VIDEO;
            x.file = v.video.video;
            x.name = v.video.fileName == null ? "" : v.video.fileName;
            x.mime = v.video.mimeType == null ? "" : v.video.mimeType;
            x.duration = v.video.duration;
            x.thumb = v.video.thumbnail == null ? null : v.video.thumbnail.file;
            x.mini = v.video.minithumbnail;
            x.caption = v.caption == null ? "" : v.caption.text; x.fmt = v.caption;
        } else if (c instanceof TdApi.MessageDocument) {
            TdApi.MessageDocument d = (TdApi.MessageDocument) c;
            x.file = d.document.document;
            x.name = d.document.fileName == null ? "" : d.document.fileName;
            x.mime = d.document.mimeType == null ? "" : d.document.mimeType;
            x.kind = looksVideo(x.name, x.mime) ? Media.VIDEO : Media.FILE;
            x.thumb = d.document.thumbnail == null ? null : d.document.thumbnail.file;
            x.mini = d.document.minithumbnail;
            x.caption = d.caption == null ? "" : d.caption.text; x.fmt = d.caption;
        } else if (c instanceof TdApi.MessageAnimation) {
            TdApi.MessageAnimation an = (TdApi.MessageAnimation) c;
            x.kind = Media.VIDEO;
            x.file = an.animation.animation;
            x.name = an.animation.fileName == null ? "" : an.animation.fileName;
            x.mime = an.animation.mimeType == null ? "" : an.animation.mimeType;
            x.duration = an.animation.duration;
            x.thumb = an.animation.thumbnail == null ? null : an.animation.thumbnail.file;
            x.mini = an.animation.minithumbnail;
            x.caption = an.caption == null ? "" : an.caption.text; x.fmt = an.caption;
        } else if (c instanceof TdApi.MessageAudio) {
            TdApi.MessageAudio au = (TdApi.MessageAudio) c;
            x.kind = Media.FILE;
            x.file = au.audio.audio;
            x.name = au.audio.fileName == null || au.audio.fileName.isEmpty()
                    ? (au.audio.performer + " - " + au.audio.title + ".mp3") : au.audio.fileName;
            x.mime = au.audio.mimeType == null ? "" : au.audio.mimeType;
            x.duration = au.audio.duration;
            x.caption = au.caption == null ? "" : au.caption.text; x.fmt = au.caption;
        } else if (c instanceof TdApi.MessagePhoto) {
            TdApi.MessagePhoto p = (TdApi.MessagePhoto) c;
            x.kind = Media.PHOTO;
            x.photo = p.photo;
            x.mini = p.photo.minithumbnail;
            TdApi.PhotoSize big = null, small = null;
            for (TdApi.PhotoSize s : p.photo.sizes) {
                if (big == null || s.width * s.height > big.width * big.height) big = s;
                if (s.width >= 240 && (small == null || s.width < small.width)) small = s;
            }
            if (big != null) x.file = big.photo;
            x.thumb = small != null ? small.photo : big != null ? big.photo : null;
            x.caption = p.caption == null ? "" : p.caption.text; x.fmt = p.caption;
        } else if (c instanceof TdApi.MessageText) {
            x.kind = Media.TEXT;
            x.caption = ((TdApi.MessageText) c).text.text; x.fmt = ((TdApi.MessageText) c).text;
        } else {
            x.kind = Media.TEXT;
            x.caption = "";
            return null;
        }
        return x;
    }

    /** Last-message line for the chat list. */
    public static String preview(TdApi.Chat ch) {
        return ch.lastMessage == null ? "" : preview(ch.lastMessage);
    }

    /** One line for a message (chat list, topic list). */
    public static String preview(TdApi.Message m) {
        if (m == null) return "";
        Media x = media(m);
        if (x == null) return other(m.content);
        switch (x.kind) {
            case Media.VIDEO: return "Video · " + (x.size() > 0 ? App.humanSize(x.size()) + " · " : "") + x.title();
            case Media.PHOTO: return x.caption.isEmpty() ? "Ảnh" : "Ảnh · " + x.title();
            case Media.FILE: return "File · " + x.title();
            default: return x.caption.replace('\n', ' ');
        }
    }

    // ---- chat actions --------------------------------------------------------------------------

    private static TdApi.InputMessageReplyTo replyTo(long messageId) {
        if (messageId == 0) return null;
        TdApi.InputMessageReplyToMessage r = new TdApi.InputMessageReplyToMessage();
        r.messageId = messageId;
        return r;
    }

    /** Topic of a group split into topics (0: none, the message goes to the "Chung" topic). */
    private static TdApi.MessageTopic topic(int forumTopicId) {
        if (forumTopicId == 0) return null;
        TdApi.MessageTopicForum t = new TdApi.MessageTopicForum();
        t.forumTopicId = forumTopicId;
        return t;
    }

    /** Whether a message belongs to this topic of a group split into topics. */
    public static boolean inTopic(TdApi.Message m, int forumTopicId) {
        return m.topicId instanceof TdApi.MessageTopicForum
                && ((TdApi.MessageTopicForum) m.topicId).forumTopicId == forumTopicId;
    }

    /** Opens a chat; a group split into topics opens its topic list first. */
    public static void openChat(android.app.Activity a, TdApi.Chat ch) {
        android.content.Intent chat = new android.content.Intent(a, TgChatActivity.class).putExtra("chat", ch.id);
        if (!(ch.type instanceof TdApi.ChatTypeSupergroup) || ((TdApi.ChatTypeSupergroup) ch.type).isChannel) {
            a.startActivity(chat);
            return;
        }
        send(new TdApi.GetSupergroup(((TdApi.ChatTypeSupergroup) ch.type).supergroupId), r -> {
            boolean forum = r instanceof TdApi.Supergroup && ((TdApi.Supergroup) r).isForum;
            a.startActivity(forum ? new android.content.Intent(a, TgTopicsActivity.class).putExtra("chat", ch.id) : chat);
        }, e -> a.startActivity(chat));
    }

    public static void sendText(long chatId, String text, long reply, App.Fail fail) {
        sendText(chatId, 0, text, reply, fail);
    }

    public static void sendText(long chatId, int forumTopicId, String text, long reply, App.Fail fail) {
        TdApi.InputMessageText t = new TdApi.InputMessageText();
        t.text = new TdApi.FormattedText(text, new TdApi.TextEntity[0]);
        t.clearDraft = true;
        TdApi.SendMessage m = new TdApi.SendMessage();
        m.chatId = chatId;
        m.topicId = topic(forumTopicId);
        m.replyTo = replyTo(reply);
        m.inputMessageContent = t;
        send(m, null, fail);
    }

    public static void sendFile(long chatId, String path, String caption, long reply, App.Fail fail) {
        sendFile(chatId, 0, path, caption, reply, fail);
    }

    public static void sendFile(long chatId, int forumTopicId, String path, String caption, long reply, App.Fail fail) {
        TdApi.InputDocument doc = new TdApi.InputDocument();
        doc.document = new TdApi.InputFileLocal(path);
        doc.disableContentTypeDetection = false;
        TdApi.InputMessageDocument d = new TdApi.InputMessageDocument();
        d.document = doc;
        d.caption = new TdApi.FormattedText(caption == null ? "" : caption, new TdApi.TextEntity[0]);
        TdApi.SendMessage m = new TdApi.SendMessage();
        m.chatId = chatId;
        m.topicId = topic(forumTopicId);
        m.replyTo = replyTo(reply);
        m.inputMessageContent = d;
        send(m, null, fail);
    }

    public static void forward(long toChat, long fromChat, long[] ids, App.Done<TdApi.Object> ok, App.Fail fail) {
        TdApi.ForwardMessages f = new TdApi.ForwardMessages();
        f.chatId = toChat;
        f.fromChatId = fromChat;
        f.messageIds = ids;
        send(f, ok, fail);
    }

    public static void delete(long chatId, long[] ids, App.Fail fail) {
        send(new TdApi.DeleteMessages(chatId, ids, true), null, fail);
    }

    public static void markRead(long chatId, long[] ids) {
        TdApi.ViewMessages v = new TdApi.ViewMessages();
        v.chatId = chatId;
        v.messageIds = ids;
        v.forceRead = true;
        send(v, null, null);
    }

    /** "Saved Messages" (the chat with yourself). */
    public static void savedChat(App.Done<TdApi.Chat> done, App.Fail fail) {
        if (myId == 0) { fail.err(new IOException("Chưa sẵn sàng")); return; }
        TdApi.CreatePrivateChat c = new TdApi.CreatePrivateChat();
        c.userId = myId;
        c.force = false;
        send(c, r -> { CHATS.put(((TdApi.Chat) r).id, (TdApi.Chat) r); done.ok((TdApi.Chat) r); }, fail);
    }

    public static boolean isSaved(TdApi.Chat ch) {
        return myId != 0 && ch.type instanceof TdApi.ChatTypePrivate && ((TdApi.ChatTypePrivate) ch.type).userId == myId;
    }

    public static String title(TdApi.Chat ch) { return isSaved(ch) ? "Saved Messages" : ch.title; }

    /** Messages with files in every chat whose text or file name matches. */
    public static void searchAll(String query, TdApi.SearchMessagesFilter filter, String offset,
                                 App.Done<TdApi.FoundMessages> done, App.Fail fail) {
        TdApi.SearchMessages s = new TdApi.SearchMessages();
        s.query = query;
        s.offset = offset == null ? "" : offset;
        s.limit = 100;
        s.filter = filter;
        send(s, r -> done.ok((TdApi.FoundMessages) r), fail);
    }

    /** Downloads a whole file (higher priority) and calls back when it is complete. */
    public static void download(TdApi.File f, App.Done<TdApi.File> done) { download(f, null, done); }

    /**
     * Same, and keeps going with the screen off or the app in the background (with progress in
     * the notification) until the file is complete or the download is stopped.
     */
    public static void download(TdApi.File f, String name, App.Done<TdApi.File> done) {
        fetch(f, 16, done);
        if (f == null || downloaded(f)) return;
        final long since = System.currentTimeMillis();
        final String label = name == null || name.isEmpty() ? "Telegram" : "Telegram · " + name;
        DownloadService.hold(App.MAIN_CONTEXT, "tg:" + f.id, new DownloadService.Bg() {
            @Override public String title() { return label; }
            @Override public String text() {
                TdApi.File l = latest(f);
                if (l == null || l.local == null) return "Đang chờ";
                long total = l.size > 0 ? l.size : l.expectedSize;
                return App.humanSize(l.local.downloadedSize) + (total > 0 ? " / " + App.humanSize(total) : "");
            }
            @Override public int percent() {
                float p = progress(f);
                return p < 0 ? -1 : Math.round(p * 100);
            }
            @Override public boolean active() {
                if (downloaded(f)) return false;
                TdApi.File l = latest(f);
                boolean going = l != null && l.local != null && l.local.isDownloadingActive;
                // the first seconds TDLib may not have reported the download as started yet
                return going || System.currentTimeMillis() - since < 15_000;
            }
        });
    }

    // ---- downloaded files (the "Đã tải" tab of Kho file) ----------------------------------------

    private static final String HISTORY = "tg_downloaded";

    /** Remembers a finished download (newest first, at most 300). */
    public static void remember(android.content.Context c, Media m) {
        try {
            android.content.SharedPreferences sp = c.getSharedPreferences("telegram", android.content.Context.MODE_PRIVATE);
            org.json.JSONArray old = new org.json.JSONArray(sp.getString(HISTORY, "[]"));
            org.json.JSONArray out = new org.json.JSONArray();
            out.put(new org.json.JSONObject().put("c", m.chatId).put("m", m.messageId).put("n", m.fileName())
                    .put("at", System.currentTimeMillis()));
            for (int i = 0; i < old.length() && out.length() < 300; i++) {
                org.json.JSONObject o = old.optJSONObject(i);
                if (o != null && !(o.optLong("c") == m.chatId && o.optLong("m") == m.messageId)) out.put(o);
            }
            sp.edit().putString(HISTORY, out.toString()).apply();
        } catch (Exception ignored) { }
    }

    /** The remembered downloads as {chatId, messageId} pairs, newest first. */
    public static List<long[]> history(android.content.Context c) {
        List<long[]> out = new ArrayList<>();
        try {
            org.json.JSONArray a = new org.json.JSONArray(c.getSharedPreferences("telegram", android.content.Context.MODE_PRIVATE)
                    .getString(HISTORY, "[]"));
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject o = a.optJSONObject(i);
                if (o != null) out.add(new long[]{o.optLong("c"), o.optLong("m")});
            }
        } catch (Exception ignored) { }
        return out;
    }

    public static boolean isEbook(Media m) {
        return m != null && m.ext().matches("EPUB|PDF|MOBI|AZW3|AZW|FB2|DJVU|CBZ|CBR");
    }

    public static void cancel(TdApi.File f) {
        Client c = client;
        if (c != null && f != null) c.send(new TdApi.CancelDownloadFile(f.id, false), r -> { });
    }

    public static boolean downloaded(TdApi.File f) {
        TdApi.File l = latest(f);
        return l != null && l.local != null && l.local.isDownloadingCompleted && new File(l.local.path).exists();
    }

    /** 0..1 while downloading, -1 when not started. */
    public static float progress(TdApi.File f) {
        TdApi.File l = latest(f);
        if (l == null || l.local == null) return -1;
        if (l.local.isDownloadingCompleted) return 1f;
        if (!l.local.isDownloadingActive && l.local.downloadedSize == 0) return -1;
        long total = l.size > 0 ? l.size : l.expectedSize;
        return total <= 0 ? 0f : Math.min(1f, l.local.downloadedSize / (float) total);
    }

    /** Opens a downloaded file with an app on the phone (ebook reader, archive app…). */
    public static void openWith(android.app.Activity a, TdApi.File f, String name, String mime) {
        TdApi.File l = latest(f);
        try {
            File file = new File(l.local.path);
            android.net.Uri uri = androidx.core.content.FileProvider.getUriForFile(a, a.getPackageName() + ".files", file);
            String type = mime == null || mime.isEmpty() || mime.equals("application/octet-stream") ? guessMime(name) : mime;
            android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_VIEW)
                    .setDataAndType(uri, type)
                    .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
            a.startActivity(android.content.Intent.createChooser(i, "Mở " + name));
        } catch (Exception e) {
            Ui.snack(a, "Không có app nào mở được file này");
        }
    }

    public static String guessMime(String name) {
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if (n.endsWith(".epub")) return "application/epub+zip";
        if (n.endsWith(".pdf")) return "application/pdf";
        if (n.endsWith(".mobi") || n.endsWith(".azw") || n.endsWith(".azw3")) return "application/x-mobipocket-ebook";
        if (n.endsWith(".fb2")) return "application/x-fictionbook+xml";
        if (n.endsWith(".djvu")) return "image/vnd.djvu";
        if (n.endsWith(".txt") || n.endsWith(".srt") || n.endsWith(".ass") || n.endsWith(".vtt")) return "text/plain";
        if (n.endsWith(".zip")) return "application/zip";
        if (n.endsWith(".rar")) return "application/vnd.rar";
        if (n.endsWith(".7z")) return "application/x-7z-compressed";
        if (n.endsWith(".apk")) return "application/vnd.android.package-archive";
        if (n.endsWith(".mp3") || n.endsWith(".m4a") || n.endsWith(".flac")) return "audio/*";
        String ext = android.webkit.MimeTypeMap.getFileExtensionFromUrl(n.replace(' ', '_'));
        String m = ext == null ? null : android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        return m == null ? "*/*" : m;
    }

    /** Colour of the file-type tile in lists and bubbles. */
    public static int extColor(String ext) {
        switch (ext) {
            case "EPUB": case "FB2": return 0xFF2A8BD6;
            case "PDF": case "DJVU": return 0xFFD6612A;
            case "MOBI": case "AZW": case "AZW3": return 0xFFB0379B;
            case "ZIP": case "RAR": case "7Z": return 0xFF8A6D1F;
            case "SRT": case "ASS": case "VTT": return 0xFF1F9C8F;
            case "APK": return 0xFF3DA35D;
            case "MP3": case "M4A": case "FLAC": return 0xFFE5532D;
            default: return 0xFF5B5B6B;
        }
    }

    /** Words for content the app does not show (sticker, voice, poll…). */
    public static String other(TdApi.MessageContent c) {
        if (c instanceof TdApi.MessageSticker) return "Sticker";
        if (c instanceof TdApi.MessageVoiceNote) return "Tin nhắn thoại";
        if (c instanceof TdApi.MessageVideoNote) return "Video tròn";
        if (c instanceof TdApi.MessagePoll) return "Bình chọn";
        if (c instanceof TdApi.MessageContact) return "Danh bạ";
        if (c instanceof TdApi.MessageLocation) return "Vị trí";
        if (c instanceof TdApi.MessageCall) return "Cuộc gọi";
        if (c instanceof TdApi.MessageChatAddMembers || c instanceof TdApi.MessageChatJoinByLink) return "Đã tham gia nhóm";
        if (c instanceof TdApi.MessagePinMessage) return "Đã ghim một tin";
        return "Tin nhắn";
    }

    // ---- files & images ------------------------------------------------------------------------

    public static TdApi.File latest(TdApi.File f) {
        TdApi.File u = f == null ? null : FILES.get(f.id);
        return u != null ? u : f;
    }

    /** Downloads a small file (thumbnail, avatar) and calls back with it once it is complete. */
    public static void fetch(TdApi.File f, int priority, App.Done<TdApi.File> done) {
        TdApi.File cur = latest(f);
        if (cur == null) return;
        if (cur.local != null && cur.local.isDownloadingCompleted && new File(cur.local.path).exists()) {
            done.ok(cur);
            return;
        }
        FILE_WAIT.computeIfAbsent(cur.id, k -> new CopyOnWriteArrayList<>()).add(done);
        Client c = client;
        if (c != null) c.send(new TdApi.DownloadFile(cur.id, priority, 0, 0, false), r -> {
            if (r instanceof TdApi.File) {
                TdApi.File nf = (TdApi.File) r;
                FILES.put(nf.id, nf);
                if (nf.local.isDownloadingCompleted) {
                    List<App.Done<TdApi.File>> w = FILE_WAIT.remove(nf.id);
                    if (w != null) for (App.Done<TdApi.File> d : w) App.MAIN.post(() -> d.ok(nf));
                }
            }
        });
    }

    /** Shows the blurred inline preview at once, then the real picture when it has downloaded. */
    public static void image(ImageView iv, TdApi.File f, TdApi.Minithumbnail mini, int maxSide) {
        int key = f != null ? f.id : mini != null ? -System.identityHashCode(mini) : 0;
        iv.setTag(R.id.image_url_tag, key);
        Bitmap hit = f == null ? null : BITMAPS.get(f.id);
        if (hit != null) { iv.setImageBitmap(hit); return; }
        if (mini != null && mini.data != null && mini.data.length > 0) {
            iv.setImageBitmap(BitmapFactory.decodeByteArray(mini.data, 0, mini.data.length));
        } else {
            iv.setImageDrawable(null);
        }
        if (f == null) return;
        fetch(f, 1, done -> App.IO.execute(() -> {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(done.local.path, o);
            int s = 1;
            while (Math.max(o.outWidth, o.outHeight) / (s * 2) >= maxSide) s *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = s;
            Bitmap b = BitmapFactory.decodeFile(done.local.path, o);
            if (b == null) return;
            BITMAPS.put(done.id, b);
            App.MAIN.post(() -> {
                Object tag = iv.getTag(R.id.image_url_tag);
                if (tag instanceof Integer && (Integer) tag == done.id) iv.setImageBitmap(b);
            });
        }));
    }

    /** Asks TDLib to keep at most {@code bytes} of downloaded files (oldest go first). */
    public static void trim(long bytes) {
        Client c = client;
        if (c == null) return;
        TdApi.OptimizeStorage o = new TdApi.OptimizeStorage();
        o.size = bytes;
        o.ttl = bytes == 0 ? 0 : -1;
        o.count = bytes == 0 ? 0 : -1;
        o.immunityDelay = bytes == 0 ? 0 : -1;
        o.fileTypes = new TdApi.FileType[0];
        o.chatIds = new long[0];
        o.excludeChatIds = new long[0];
        o.returnDeletedFileStatistics = false;
        o.chatLimit = 0;
        c.send(o, r -> { });
    }

    public static void storageUsed(App.Done<Long> done) {
        send(new TdApi.GetStorageStatisticsFast(), r -> done.ok(((TdApi.StorageStatisticsFast) r).filesSize), e -> done.ok(0L));
    }

    // ---- streaming -----------------------------------------------------------------------------

    private static final Map<Integer, Integer> OWNER = new ConcurrentHashMap<>();
    private static final Map<Integer, AtomicInteger> READERS = new ConcurrentHashMap<>();
    private static final AtomicInteger STREAM_IDS = new AtomicInteger();

    /**
     * A Telegram file as a seekable source for the local server: a read waits until TDLib has the
     * bytes at its position, and the newest reader decides where TDLib downloads next.
     */
    public static LocalServer.Source source(Media m) {
        final int fileId = m.file.id;
        final long size = m.size();
        final String name = m.fileName();
        return new LocalServer.Source() {
            @Override public long size() { return size; }
            @Override public String name() { return name; }
            @Override public InputStream open(long offset) {
                final int me = STREAM_IDS.incrementAndGet();
                OWNER.put(fileId, me);
                READERS.computeIfAbsent(fileId, k -> new AtomicInteger()).incrementAndGet();
                request(fileId, offset);
                return new InputStream() {
                    long pos = offset;
                    long requestedAt = offset;
                    RandomAccessFile raf;
                    String rafPath;
                    final byte[] one = new byte[1];

                    @Override public int read() throws IOException {
                        int r = read(one, 0, 1);
                        return r <= 0 ? -1 : one[0] & 0xff;
                    }

                    @Override public int read(byte[] b, int off, int len) throws IOException {
                        if (pos >= size) return -1;
                        long waited = 0;
                        while (true) {
                            TdApi.Object r = call(new TdApi.GetFileDownloadedPrefixSize(fileId, pos), 15000);
                            long have = ((TdApi.FileDownloadedPrefixSize) r).size;
                            if (have > 0) {
                                TdApi.File f = FILES.get(fileId);
                                String path = f == null || f.local == null ? "" : f.local.path;
                                int n = (int) Math.min(len, Math.min(have, size - pos));
                                int got;
                                if (path != null && !path.isEmpty() && new File(path).exists()) {
                                    if (raf == null || !path.equals(rafPath)) {
                                        if (raf != null) raf.close();
                                        raf = new RandomAccessFile(path, "r");
                                        rafPath = path;
                                    }
                                    raf.seek(pos);
                                    got = raf.read(b, off, n);
                                } else {
                                    TdApi.Data d = (TdApi.Data) call(new TdApi.ReadFilePart(fileId, pos, n), 15000);
                                    got = Math.min(n, d.data.length);
                                    System.arraycopy(d.data, 0, b, off, got);
                                }
                                if (got > 0) { pos += got; return got; }
                            }
                            Integer owner = OWNER.get(fileId);
                            // A reader that lost its place (the player seeked away) only takes over
                            // the download again after waiting a while.
                            if (owner == null || (owner == me && pos != requestedAt) || waited >= 4000) {
                                OWNER.put(fileId, me);
                                request(fileId, pos);
                                requestedAt = pos;
                                waited = 0;
                            }
                            if (waited > 120000) throw new IOException("Telegram tải quá chậm");
                            try { Thread.sleep(150); } catch (InterruptedException e) { throw new IOException(e); }
                            waited += 150;
                        }
                    }

                    boolean closed;

                    @Override public void close() throws IOException {
                        if (!closed) {
                            closed = true;
                            OWNER.remove(fileId, me);
                            AtomicInteger n = READERS.get(fileId);
                            if (n != null) n.decrementAndGet();
                        }
                        if (raf != null) raf.close();
                    }
                };
            }
        };
    }

    private static void request(int fileId, long offset) {
        Client c = client;
        if (c == null) return;
        c.send(new TdApi.DownloadFile(fileId, 32, offset, 0, false), r -> {
            if (r instanceof TdApi.File) FILES.put(((TdApi.File) r).id, (TdApi.File) r);
        });
    }

    /** Stops a download that nothing reads any more (the player closed). */
    public static void stopIfIdle(int fileId) {
        AtomicInteger n = READERS.get(fileId);
        if (n != null && n.get() > 0) return;
        Client c = client;
        if (c != null) c.send(new TdApi.CancelDownloadFile(fileId, false), r -> { });
    }
}
