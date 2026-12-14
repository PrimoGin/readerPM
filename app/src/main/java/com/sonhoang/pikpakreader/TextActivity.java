package com.sonhoang.pikpakreader;

import android.graphics.Typeface;
import android.os.Bundle;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Simple reader for small text files (txt, srt, json, log…). */
public class TextActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String name = getIntent().getStringExtra("name");
        String url = getIntent().getStringExtra("url");
        setTitle(name);
        ScrollView sv = new ScrollView(this);
        TextView tv = new TextView(this);
        tv.setPadding(36, 36, 36, 36);
        tv.setTextIsSelectable(true);
        tv.setTextSize(15);
        if (name != null && name.toLowerCase().matches(".*\\.(json|xml|log|csv|ini|cfg|yml|yaml)$")) {
            tv.setTypeface(Typeface.MONOSPACE);
            tv.setTextSize(13);
        }
        tv.setText("Đang tải…");
        sv.addView(tv);
        setContentView(sv);

        App.bg(() -> {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestProperty("User-Agent", PikPakApi.USER_AGENT);
            c.setConnectTimeout(20000);
            c.setReadTimeout(30000);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0 && bo.size() < 5 * 1024 * 1024) bo.write(buf, 0, n);
                byte[] b = bo.toByteArray();
                int off = (b.length >= 3 && (b[0] & 0xff) == 0xEF && (b[1] & 0xff) == 0xBB && (b[2] & 0xff) == 0xBF) ? 3 : 0;
                return new String(b, off, b.length - off, StandardCharsets.UTF_8);
            }
        }, tv::setText, e -> tv.setText(App.errorText(e)));
    }
}
