package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.style.URLSpan;
import android.text.util.Linkify;
import android.view.View;
import android.widget.Toast;

import org.drinkless.tdlib.TdApi;

/** PikPak share links tapped anywhere in the app open in the library (Thư viện), not in the PikPak app. */
final class PikLinks {
    private PikLinks() { }

    /** Opens a PikPak share link in the library. False for any other link. */
    static boolean open(Activity a, String url) {
        if (a == null || url == null || !url.contains("mypikpak.com/s/")) return false;
        PikPakApi.Share sh = PikPakApi.Share.parse(url, null);
        if (sh == null) return false;
        open(a, sh);
        return true;
    }

    /** Saves the link to "Link chia sẻ đã lưu" and opens it in the library (needs a PikPak login). */
    static void open(Activity a, PikPakApi.Share sh) {
        Prefs.addShareLink(a, sh.id, sh.passCode, null);
        if (!App.api(a).isLoggedIn()) {
            Toast.makeText(a, "Đã lưu link. Đăng nhập PikPak (tab Thư viện) để mở.", Toast.LENGTH_LONG).show();
            return;
        }
        a.startActivity(new Intent(a, MainActivity.class).putExtra("share", sh));
    }

    /**
     * Message text with tappable links: web addresses written in the text and Telegram's hidden text links.
     * A PikPak share opens in the library; any other web link opens in the app's own browser (tab Duyệt web);
     * other kinds (tg:, mailto:, tel:) go to the phone's apps, as before.
     */
    static CharSequence linkify(String text, TdApi.FormattedText fmt) {
        if (text == null) return null;
        SpannableString s = new SpannableString(text);
        Linkify.addLinks(s, Linkify.WEB_URLS);
        if (fmt != null && fmt.entities != null && text.equals(fmt.text)) {
            for (TdApi.TextEntity e : fmt.entities) {
                if (!(e.type instanceof TdApi.TextEntityTypeTextUrl)) continue;
                int st = e.offset, en = e.offset + e.length;
                if (st < 0 || en > text.length() || st >= en) continue;
                for (URLSpan old : s.getSpans(st, en, URLSpan.class)) s.removeSpan(old);
                s.setSpan(new URLSpan(((TdApi.TextEntityTypeTextUrl) e.type).url), st, en, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        for (URLSpan u : s.getSpans(0, s.length(), URLSpan.class)) {
            int st = s.getSpanStart(u), en = s.getSpanEnd(u);
            s.removeSpan(u);
            s.setSpan(new Link(u.getURL()), st, en, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return s;
    }

    static boolean hasLinks(CharSequence t) {
        return t instanceof Spannable && ((Spannable) t).getSpans(0, t.length(), Link.class).length > 0;
    }

    private static Activity activity(Context c) {
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) return (Activity) c;
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }

    /** Opens a web link in the app's own browser as a new tab. False when it isn't a web link. */
    static boolean openInBrowser(Activity a, String url) {
        if (a == null || url == null) return false;
        String u = url.trim();
        String low = u.toLowerCase(java.util.Locale.ROOT);
        if (!low.startsWith("http://") && !low.startsWith("https://")) {
            if (low.contains(":") && !low.matches("^[a-z0-9.-]+:\\d+.*")) return false;   // tg:, mailto:, tel: …
            if (!low.matches("^[a-z0-9-]+(\\.[a-z0-9-]+)+([/:?#].*)?$")) return false;
            u = "https://" + u;
        }
        try {
            a.startActivity(new Intent(a, Prefs.browserClass(a)).putExtra("url", u).putExtra("fromLink", true)
                    .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static final class Link extends URLSpan {
        Link(String url) { super(url); }

        @Override
        public void onClick(View w) {
            Activity a0 = activity(w.getContext());
            if (open(a0, getURL())) return;
            if (openInBrowser(a0, getURL())) return;
            try { super.onClick(w); } catch (Exception e) {
                Activity a = activity(w.getContext());
                if (a != null) Ui.snack(a, "Không có app nào mở được link này");
            }
        }
    }
}
