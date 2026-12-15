package com.sonhoang.pikpakreader;

import android.content.Context;

/** Where a movie's files live: the user's PikPak drive, a PikPak share link, or a NAS. */
public final class Where {
    public static final String PIKPAK = "pikpak", SHARE = "share", NAS = "nas";

    private Where() { }

    public static String kind(Library.Entry e) {
        if (Stream.isNas(e)) return NAS;
        if (e.shareId != null && !e.shareId.isEmpty()) return SHARE;
        return PIKPAK;
    }

    public static String kindLabel(String k) {
        switch (k) {
            case NAS: return "NAS";
            case SHARE: return "Link chia sẻ";
            default: return "PikPak";
        }
    }

    public static int icon(String k) {
        switch (k) {
            case NAS: return R.drawable.ic_desktop;
            case SHARE: return R.drawable.ic_link;
            default: return R.drawable.ic_cloud;
        }
    }

    /** One line for the detail page, e.g. "NAS · Nhà" or "PikPak · Drive của bạn". */
    public static String label(Context c, Library.Entry e, PikPakApi.Share share) {
        String k = share != null ? SHARE : kind(e);
        switch (k) {
            case NAS: {
                Nas n = Stream.nasOf(c, e.videos.get(0));
                return "NAS · " + (n == null ? "đã xoá khỏi app" : n.name);
            }
            case SHARE:
                return "PikPak · link chia sẻ" + (e.linkTitle != null && !e.linkTitle.isEmpty() ? " · " + e.linkTitle : "");
            default:
                return "PikPak · Drive của bạn";
        }
    }

    /** A small pill with the source's icon and label (the detail page, the preview card). */
    public static android.widget.LinearLayout badge(android.app.Activity a, Library.Entry e, PikPakApi.Share share) {
        android.widget.LinearLayout b = new android.widget.LinearLayout(a);
        b.setGravity(android.view.Gravity.CENTER_VERTICAL);
        b.setPadding(Ui.dp(a, 10), Ui.dp(a, 5), Ui.dp(a, 12), Ui.dp(a, 5));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(a.getColor(R.color.surface2));
        bg.setCornerRadius(Ui.dp(a, 14));
        b.setBackground(bg);
        String k = share != null ? SHARE : kind(e);
        android.widget.ImageView ic = new android.widget.ImageView(a);
        ic.setImageResource(icon(k));
        ic.setImageTintList(android.content.res.ColorStateList.valueOf(a.getColor(R.color.accent)));
        b.addView(ic, new android.widget.LinearLayout.LayoutParams(Ui.dp(a, 16), Ui.dp(a, 16)));
        android.widget.TextView t = Ui.text(a, label(a, e, share), 12, a.getColor(R.color.text));
        t.setPadding(Ui.dp(a, 6), 0, 0, 0);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        b.addView(t);
        android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = Ui.dp(a, 6);
        b.setLayoutParams(lp);
        b.setTag(t);
        return b;
    }

    // ---- which sources "Xem gì hôm nay?" draws from ----------------------------------------------

    public static boolean deckUses(Context c, String k) {
        return c.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("deck_" + k, true);
    }

    public static void setDeckUses(Context c, String k, boolean on) {
        c.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("deck_" + k, on).apply();
    }
}
