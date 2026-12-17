package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

/**
 * The app's one "nothing here" look (layout view_empty: icon in a soft circle, bold title, grey
 * line, optional button) for screens built in code. It stands in for the plain grey TextView those
 * screens used, so {@link #setText} and {@link #setVisibility} keep working at the old call sites.
 */
public class EmptyBox extends FrameLayout {

    private final View box;
    private final int icon;

    public EmptyBox(Activity a, int icon) {
        super(a);
        this.icon = icon;
        box = a.getLayoutInflater().inflate(R.layout.view_empty, this, false);
        box.setId(View.NO_ID);
        box.setVisibility(View.VISIBLE);
        box.setPadding(box.getPaddingLeft(), Ui.dp(a, 24), box.getPaddingRight(), Ui.dp(a, 24));
        addView(box, new LayoutParams(-1, -2, android.view.Gravity.CENTER));
        setVisibility(View.GONE);
    }

    /** A title with this screen's icon and no second line. */
    public void setText(CharSequence title) { show(icon, title == null ? "" : title.toString(), null); }

    /** Something went wrong: info icon, "Chưa tải được", the reason under it. */
    public void error(String why) { show(R.drawable.ic_info, "Chưa tải được", why); }

    public void show(int ic, String title, String body) {
        ImageView iv = box.findViewById(R.id.emptyIcon);
        if (ic != 0) iv.setImageResource(ic);
        iv.setVisibility(ic == 0 ? View.GONE : View.VISIBLE);
        ((TextView) box.findViewById(R.id.emptyTitle)).setText(title);
        TextView b = box.findViewById(R.id.emptyBody);
        b.setText(body == null ? "" : body);
        b.setVisibility(body == null || body.isEmpty() ? View.GONE : View.VISIBLE);
        box.findViewById(R.id.emptyButton).setVisibility(View.GONE);
    }
}
