package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.widget.EditText;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoSession.PromptDelegate;

import java.util.ArrayList;
import java.util.List;

/** Dialogs pages ask for: alert/confirm/prompt, drop-down lists (<select>), HTTP sign-in. */
public class WebPrompts implements PromptDelegate {

    private final Activity a;

    public WebPrompts(Activity a) { this.a = a; }

    private int dp(int v) { return Math.round(v * a.getResources().getDisplayMetrics().density); }

    @Nullable
    @Override
    public GeckoResult<PromptResponse> onAlertPrompt(@NonNull GeckoSession session, @NonNull AlertPrompt prompt) {
        GeckoResult<PromptResponse> r = new GeckoResult<>();
        new AlertDialog.Builder(a)
                .setTitle(prompt.title)
                .setMessage(prompt.message)
                .setPositiveButton("OK", (d, w) -> r.complete(prompt.dismiss()))
                .setOnCancelListener(d -> r.complete(prompt.dismiss()))
                .show();
        return r;
    }

    @Nullable
    @Override
    public GeckoResult<PromptResponse> onButtonPrompt(@NonNull GeckoSession session, @NonNull ButtonPrompt prompt) {
        GeckoResult<PromptResponse> r = new GeckoResult<>();
        new AlertDialog.Builder(a)
                .setTitle(prompt.title)
                .setMessage(prompt.message)
                .setPositiveButton("OK", (d, w) -> r.complete(prompt.confirm(ButtonPrompt.Type.POSITIVE)))
                .setNegativeButton("Huỷ", (d, w) -> r.complete(prompt.confirm(ButtonPrompt.Type.NEGATIVE)))
                .setOnCancelListener(d -> r.complete(prompt.dismiss()))
                .show();
        return r;
    }

    @Nullable
    @Override
    public GeckoResult<PromptResponse> onTextPrompt(@NonNull GeckoSession session, @NonNull TextPrompt prompt) {
        GeckoResult<PromptResponse> r = new GeckoResult<>();
        EditText in = new EditText(a);
        in.setSingleLine(true);
        if (prompt.defaultValue != null) in.setText(prompt.defaultValue);
        FrameLayout box = new FrameLayout(a);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(in);
        new AlertDialog.Builder(a)
                .setTitle(prompt.title)
                .setMessage(prompt.message)
                .setView(box)
                .setPositiveButton("OK", (d, w) -> r.complete(prompt.confirm(in.getText().toString())))
                .setNegativeButton("Huỷ", (d, w) -> r.complete(prompt.dismiss()))
                .setOnCancelListener(d -> r.complete(prompt.dismiss()))
                .show();
        return r;
    }

    @Nullable
    @Override
    public GeckoResult<PromptResponse> onChoicePrompt(@NonNull GeckoSession session, @NonNull ChoicePrompt prompt) {
        GeckoResult<PromptResponse> r = new GeckoResult<>();
        final boolean[] done = {false};
        // flatten <optgroup>s
        List<ChoicePrompt.Choice> flat = new ArrayList<>();
        for (ChoicePrompt.Choice c : prompt.choices) {
            if (c.separator) continue;
            if (c.items != null) {
                for (ChoicePrompt.Choice x : c.items) if (!x.separator) flat.add(x);
            } else flat.add(c);
        }
        String[] labels = new String[flat.size()];
        boolean[] checked = new boolean[flat.size()];
        int sel = -1;
        for (int i = 0; i < labels.length; i++) {
            labels[i] = flat.get(i).label;
            checked[i] = flat.get(i).selected;
            if (checked[i] && sel < 0) sel = i;
        }
        AlertDialog.Builder b = new AlertDialog.Builder(a).setTitle(prompt.title);
        if (prompt.type == ChoicePrompt.Type.MULTIPLE) {
            b.setMultiChoiceItems(labels, checked, (d, w, on) -> checked[w] = on)
                    .setPositiveButton("OK", (d, w) -> {
                        done[0] = true;
                        List<ChoicePrompt.Choice> out = new ArrayList<>();
                        for (int i = 0; i < checked.length; i++) if (checked[i]) out.add(flat.get(i));
                        r.complete(prompt.confirm(out.toArray(new ChoicePrompt.Choice[0])));
                    })
                    .setNegativeButton("Huỷ", (d, w) -> { done[0] = true; r.complete(prompt.dismiss()); });
        } else {
            b.setSingleChoiceItems(labels, sel, (d, w) -> {
                done[0] = true;
                if (!flat.get(w).disabled) r.complete(prompt.confirm(flat.get(w)));
                else r.complete(prompt.dismiss());
                d.dismiss();
            });
        }
        b.setOnCancelListener(d -> { if (!done[0]) { done[0] = true; r.complete(prompt.dismiss()); } });
        b.show();
        return r;
    }

    @Nullable
    @Override
    public GeckoResult<PromptResponse> onAuthPrompt(@NonNull GeckoSession session, @NonNull AuthPrompt prompt) {
        GeckoResult<PromptResponse> r = new GeckoResult<>();
        android.widget.LinearLayout box = new android.widget.LinearLayout(a);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        EditText user = new EditText(a);
        user.setHint("Tên đăng nhập");
        user.setSingleLine(true);
        EditText pass = new EditText(a);
        pass.setHint("Mật khẩu");
        pass.setSingleLine(true);
        pass.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(user);
        box.addView(pass);
        new AlertDialog.Builder(a)
                .setTitle(prompt.title)
                .setMessage(prompt.message)
                .setView(box)
                .setPositiveButton("Đăng nhập", (d, w) ->
                        r.complete(prompt.confirm(user.getText().toString(), pass.getText().toString())))
                .setNegativeButton("Huỷ", (d, w) -> r.complete(prompt.dismiss()))
                .setOnCancelListener(d -> r.complete(prompt.dismiss()))
                .show();
        return r;
    }

    /** Pages asking to open a pop-up window: refuse (the browser opens real links in place). */
    @Nullable
    @Override
    public GeckoResult<PromptResponse> onPopupPrompt(@NonNull GeckoSession session, @NonNull PopupPrompt prompt) {
        return GeckoResult.fromValue(prompt.confirm(org.mozilla.geckoview.AllowOrDeny.DENY));
    }
}
