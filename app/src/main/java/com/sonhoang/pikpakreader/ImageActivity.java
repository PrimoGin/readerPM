package com.sonhoang.pikpakreader;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;

/** Full-screen image viewer. Swipe left/right for next/previous image in the folder. */
public class ImageActivity extends AppCompatActivity {

    private ArrayList<String> ids, names;
    /** Direct image URLs (sample gallery) instead of PikPak file ids. */
    private ArrayList<String> urls;
    private int index;
    private int seq = 0;
    private ImageView image;
    private ProgressBar progress;
    private TextView error;
    private GestureDetector gestures;
    private PikPakApi.Share share;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // players and the picture viewer stay dark in the light theme too
        getDelegate().setLocalNightMode(androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES);
        super.onCreate(savedInstanceState);
        ids = getIntent().getStringArrayListExtra("ids");
        names = getIntent().getStringArrayListExtra("names");
        urls = getIntent().getStringArrayListExtra("urls");
        if (urls != null && !urls.isEmpty()) {
            ids = urls;
            names = new ArrayList<>();
            for (int k = 0; k < urls.size(); k++) names.add("Ảnh " + (k + 1));
        }
        index = savedInstanceState != null ? savedInstanceState.getInt("i")
                : getIntent().getIntExtra("start", 0);
        share = (PikPakApi.Share) getIntent().getSerializableExtra("share");
        if (ids == null || ids.isEmpty()) { finish(); return; }

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        root.addView(image, new FrameLayout.LayoutParams(-1, -1));
        progress = new ProgressBar(this);
        root.addView(progress, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        error = new TextView(this);
        error.setTextColor(0xFFFFFFFF);
        error.setGravity(Gravity.CENTER);
        error.setPadding(48, 48, 48, 48);
        root.addView(error, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        setContentView(root);

        gestures = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onFling(MotionEvent e1, @NonNull MotionEvent e2, float vx, float vy) {
                if (e1 == null) return false;
                float dx = e2.getX() - e1.getX();
                if (Math.abs(dx) > 120 && Math.abs(vx) > Math.abs(vy)) {
                    go(dx < 0 ? 1 : -1);
                    return true;
                }
                return false;
            }

            @Override
            public boolean onDoubleTap(@NonNull MotionEvent e) {
                image.setScaleType(image.getScaleType() == ImageView.ScaleType.FIT_CENTER
                        ? ImageView.ScaleType.CENTER_CROP : ImageView.ScaleType.FIT_CENTER);
                return true;
            }
        });
        show();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (gestures != null) gestures.onTouchEvent(ev);
        return super.dispatchTouchEvent(ev);
    }

    private void go(int d) {
        int n = index + d;
        if (n < 0 || n >= ids.size()) return;
        index = n;
        show();
    }

    private void show() {
        final int my = ++seq;
        setTitle((index + 1) + "/" + ids.size() + "  " + names.get(index));
        progress.setVisibility(ProgressBar.VISIBLE);
        error.setText("");
        image.setImageDrawable(null);
        final String id = ids.get(index);
        final int maxSide = Math.max(getResources().getDisplayMetrics().widthPixels,
                getResources().getDisplayMetrics().heightPixels) * 2;
        App.bg(() -> {
            if (urls != null) return ImageLoader.loadLarge(this, id, Math.min(maxSide, 4096));
            PikPakApi.PFile f = share == null ? App.api(this).getFile(id) : App.api(this).shareFile(share, id);
            String link = f.originalLink();
            if (link == null || link.isEmpty()) throw new Exception("Chưa có link cho ảnh này");
            return decode(link, Math.min(maxSide, 4096));
        }, bmp -> {
            if (my != seq) return;
            progress.setVisibility(ProgressBar.GONE);
            if (bmp == null) error.setText("Không đọc được ảnh (định dạng chưa hỗ trợ?)");
            else image.setImageBitmap(bmp);
        }, e -> {
            if (my != seq) return;
            progress.setVisibility(ProgressBar.GONE);
            error.setText(e instanceof PikPakApi.NeedCaptchaException
                    ? "PikPak cần xác minh lại. Quay lại danh sách và kéo xuống để làm mới."
                    : App.errorText(e));
        });
    }

    private static Bitmap decode(String link, int maxSide) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(link).openConnection();
        c.setRequestProperty("User-Agent", PikPakApi.USER_AGENT);
        c.setConnectTimeout(20000);
        c.setReadTimeout(30000);
        byte[] data;
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            int n;
            long total = 0;
            while ((n = in.read(buf)) > 0) {
                bo.write(buf, 0, n);
                total += n;
                if (total > 60L * 1024 * 1024) throw new Exception("Ảnh quá lớn để xem trong app, hãy tải về");
            }
            data = bo.toByteArray();
        }
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, o);
        int sample = 1;
        while (Math.max(o.outWidth, o.outHeight) / sample > maxSide) sample *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = sample;
        return BitmapFactory.decodeByteArray(data, 0, data.length, o2);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("i", index);
    }
}
