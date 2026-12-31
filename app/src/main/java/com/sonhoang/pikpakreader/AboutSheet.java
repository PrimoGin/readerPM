package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.bottomsheet.BottomSheetDialog;

/**
 * "Giới thiệu readerPM", laid out like readestPM's: the icon, name and version, then who built it,
 * what it is built on and the licences, each a block under a hairline.
 */
public final class AboutSheet {

    private AboutSheet() { }

    /** A library the app ships: name, licence, project page. */
    private static final String[][] LIBS = {
            {"adblock-rust (Brave), bản Android của mlm-games", "MPL 2.0", "https://github.com/mlm-games/adblock-android"},
            {"libVLC (VideoLAN)", "LGPL 2.1+", "https://code.videolan.org/videolan/vlc-android"},
            {"AndroidX Media3 ExoPlayer", "Apache 2.0", "https://github.com/androidx/media"},
            {"TDLib (Telegram)", "Boost 1.0", "https://github.com/tdlib/td"},
            {"libtorrent4j", "MIT", "https://github.com/aldenml/libtorrent4j"},
            {"smbj", "Apache 2.0", "https://github.com/hierynomus/smbj"},
            {"Bouncy Castle", "MIT", "https://www.bouncycastle.org/"},
            {"Apache Commons Net", "Apache 2.0", "https://commons.apache.org/proper/commons-net/"},
            {"OkHttp", "Apache 2.0", "https://square.github.io/okhttp/"},
            {"jsoup", "MIT", "https://jsoup.org/"},
            {"AndroidX, Material Components", "Apache 2.0", "https://github.com/material-components/material-components-android"},
            {"Uicons (icon)", "Flaticon, ghi nguồn", "https://www.flaticon.com/uicons"},
            {"Lucian UX/UI Prompt (giao diện)", "MIT", "https://lucianlabs.dev/uxui-prompt/"},
            {"Fragma UI (Giao diện Fragma, làm lại kiểu dáng)", "MIT", "https://github.com/minh-kendo25/Fragma-UI"},
            {"sherpa-onnx (k2-fsa, Next-gen Kaldi)", "Apache 2.0", "https://github.com/k2-fsa/sherpa-onnx"},
            {"llama.cpp (ggml-org)", "MIT", "https://github.com/ggml-org/llama.cpp"},
    };

    /**
     * The speech and translation models the app can download (from readerPM-Public-APK), with who made them.
     * Sơn asked (18/12/2026) for their sources to be named here.
     */
    private static final String[][] MODELS = {
            {"SenseVoice Small (Alibaba, FunAudioLLM)", "Nghe tiếng Trung, Anh, Nhật, Hàn, Quảng Đông · bản int8 của sherpa-onnx",
                    "https://github.com/FunAudioLLM/SenseVoice"},
            {"VietASR Zipformer (ĐH Giao thông Thượng Hải, Tencent AI Lab)",
                    "Nghe tiếng Việt, học khoảng 70.000 giờ · đăng ở Hugging Face zzasdf/viet_iter3_pseudo_label, bản int8 của sherpa-onnx",
                    "https://arxiv.org/abs/2505.21527"},
            {"bkai-gipformer (Foundation Models Lab, BKAI, ĐH Bách khoa Hà Nội)",
                    "Nghe tiếng Việt · giấy phép CC BY-NC 4.0, chỉ dùng phi thương mại (creativecommons.org/licenses/by-nc/4.0) · "
                            + "dựa trên GipFormer 1.5 của G-Group AI Lab, app không sửa mô hình",
                    "https://huggingface.co/bkai-foundation-models/bkai-gipformer-rs"},
            {"Parakeet Ultra (Moondream, dựa trên Parakeet TDT 0.6B v3 của NVIDIA)",
                    "Nghe tiếng Anh và 24 tiếng châu Âu · giấy phép CC BY 4.0 (creativecommons.org/licenses/by/4.0) · "
                            + "Moondream huấn luyện thêm từ mô hình của NVIDIA, bản ONNX int8 do sherpa-onnx chuyển, "
                            + "app không sửa mô hình · NVIDIA và Moondream không bảo trợ app này",
                    "https://huggingface.co/moondream/parakeet-ultra"},
            {"Hy-MT3 1.8B (Tencent Hunyuan)", "Dịch trên máy · Apache 2.0 · bản GGUF Q4_K_M, chạy bằng llama.cpp",
                    "https://github.com/Tencent-Hunyuan/Hy-MT3"},
            {"Cohere Transcribe 2.0 Nano (Cohere Labs)", "Nghe 14 thứ tiếng, có dấu câu · Apache 2.0 · bản int8 của sherpa-onnx, đã bọc lại lối vào",
                    "https://huggingface.co/CohereLabs/cohere-transcribe-2.0-nano"},
            {"Qwen3-ASR 0.6B (Qwen, Alibaba Cloud)", "Nghe 30 thứ tiếng trong một mô hình · Apache 2.0 · bản int8 của sherpa-onnx",
                    "https://huggingface.co/Qwen/Qwen3-ASR-0.6B"},
            {"TinyASR (Telegram, Dmytro Karaush)", "Nghe tiếng Nhật, Việt, Trung, Hàn, Anh, Nga, Ukraina · Apache 2.0 · tắt bộ dò giọng riêng của nó",
                    "https://github.com/dkaraush/tinyasr"},
            {"Haas-ja-v1.5 (Third Intelligence)", "Nghe tiếng Nhật · Apache 2.0 · bản 4 bit của sherpa-onnx",
                    "https://huggingface.co/third-intelligence/Haas-ja-v1.5"},
            {"Moonshine (Moonshine AI)", "Nghe nhanh tiếng Nhật, Hàn, Trung, Việt · Moonshine Community License (dùng riêng, không thương mại)",
                    "https://github.com/moonshine-ai/moonshine"},
            {"DPDFNet (Ceva)", "Lọc tiếng ồn, nhạc nền trước khi nghe · Apache 2.0", "https://github.com/ceva-ip/DPDFNet"},
            {"Silero VAD (Silero)", "Tìm đoạn có tiếng nói · MIT", "https://github.com/snakers4/silero-vad"},
    };

    public static void show(Activity a) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(a, 8), 0, Ui.dp(a, 8), Ui.dp(a, 18));

        // back arrow + centred title
        LinearLayout bar = new LinearLayout(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        ImageView back = new ImageView(a);
        back.setImageResource(R.drawable.ic_arrow_back);
        back.setImageTintList(android.content.res.ColorStateList.valueOf(a.getColor(R.color.text)));
        back.setPadding(Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 8));
        bar.addView(back, new LinearLayout.LayoutParams(Ui.dp(a, 42), Ui.dp(a, 42)));
        TextView title = Ui.text(a, "Giới thiệu readerPM", 18, a.getColor(R.color.text));
        title.setTypeface(null, Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        bar.addView(new View(a), new LinearLayout.LayoutParams(Ui.dp(a, 42), 1));
        box.addView(bar);

        // icon, name, version
        LinearLayout head = new LinearLayout(a);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setGravity(Gravity.CENTER_HORIZONTAL);
        head.setPadding(0, Ui.dp(a, 22), 0, Ui.dp(a, 22));
        ImageView icon = new ImageView(a);
        int set = ColorSet.current(a);
        icon.setImageResource(ColorSet.ICONS[set]);
        icon.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable ib = new GradientDrawable();
        ib.setColor(ColorSet.ICON_BG[set]);
        ib.setCornerRadius(Ui.dp(a, 30));
        icon.setBackground(ib);
        icon.setClipToOutline(true);
        head.addView(icon, new LinearLayout.LayoutParams(Ui.dp(a, 108), Ui.dp(a, 108)));
        TextView name = Ui.text(a, "readerPM", 28, a.getColor(R.color.text));
        name.setTypeface(null, Typeface.BOLD);
        name.setPadding(0, Ui.dp(a, 14), 0, 0);
        head.addView(name);
        TextView ver = Ui.text(a, "Phiên bản " + CrashLog.version(a), 15, a.getColor(R.color.text2));
        ver.setPadding(0, Ui.dp(a, 4), 0, 0);
        head.addView(ver);
        box.addView(head);

        LinearLayout blocks = new LinearLayout(a);
        blocks.setOrientation(LinearLayout.VERTICAL);
        blocks.setPadding(Ui.dp(a, 22), 0, Ui.dp(a, 22), 0);
        blocks.addView(block(a, "Build bởi", "PrimoGin,\ngithub.com/PrimoGin/readerPM-Public-APK",
                () -> open(a, "https://github.com/PrimoGin/readerPM-Public-APK")));
        blocks.addView(block(a, "Dựa trên", "WebView, adblock-rust, libVLC, Media3 ExoPlayer,\nTDLib, smbj, OkHttp, libtorrent4j",
                () -> licences(a)));
        blocks.addView(block(a, "Mô hình AI", "SenseVoice, Zipformer, BKAI, Parakeet, Haas-ja, Cohere Nano, Qwen3-ASR, Moonshine, TinyASR, DPDFNet, Hy-MT3, Silero VAD\nchạy bằng sherpa-onnx và llama.cpp",
                () -> models(a)));
        blocks.addView(block(a, "Giấy phép", "Giấy phép các thư viện mã nguồn mở", () -> licences(a)));
        blocks.addView(rule(a));
        TextView foot = Ui.text(a, "Icon: Uicons by Flaticon. Thành phần giao diện: Lucian UX/UI, Fragma UI.", 13,
                a.getColor(R.color.text2));
        foot.setLineSpacing(0, 1.3f);
        foot.setPadding(0, Ui.dp(a, 14), 0, 0);
        // the icons' licence asks for this credit, reachable in the app
        foot.setOnClickListener(v -> open(a, "https://www.flaticon.com/uicons"));
        blocks.addView(foot);
        box.addView(blocks);

        BottomSheetDialog d = new Ui.Sheet(a).view(box).show();
        back.setOnClickListener(v -> d.dismiss());
    }

    /** Grey label, then an underlined value that opens something. */
    private static View block(Activity a, String label, String value, Runnable click) {
        LinearLayout b = new LinearLayout(a);
        b.setOrientation(LinearLayout.VERTICAL);
        b.addView(rule(a));
        TextView l = Ui.text(a, label, 14, a.getColor(R.color.text2));
        l.setPadding(0, Ui.dp(a, 14), 0, Ui.dp(a, 4));
        b.addView(l);
        TextView v = Ui.text(a, value, 16, a.getColor(R.color.text));
        v.setTypeface(null, Typeface.BOLD);
        v.setPaintFlags(v.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
        v.setLineSpacing(0, 1.25f);
        v.setPadding(0, 0, 0, Ui.dp(a, 14));
        b.addView(v);
        b.setOnClickListener(x -> click.run());
        return b;
    }

    private static View rule(Activity a) {
        View r = new View(a);
        r.setBackgroundColor(a.getColor(R.color.stroke));
        r.setLayoutParams(new LinearLayout.LayoutParams(-1, Math.max(1, Ui.dp(a, 1) / 2 + 1)));
        return r;
    }

    /** Each library with its licence; tapping one opens its project page. */
    private static void licences(Activity a) {
        Ui.Sheet s = new Ui.Sheet(a).title("Giấy phép mã nguồn mở");
        for (String[] l : LIBS) s.add(R.drawable.ic_link, l[0], l[1], null, false, () -> open(a, l[2]));
        s.show();
    }

    /** Each downloadable model with who made it; tapping one opens its source. */
    private static void models(Activity a) {
        Ui.Sheet s = new Ui.Sheet(a).title("Nguồn các mô hình AI");
        for (String[] m : MODELS) s.add(R.drawable.ic_link, m[0], m[1], null, false, () -> open(a, m[2]));
        s.show();
    }

    private static void open(Activity a, String url) {
        try {
            a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Toasts.show(a, "Không mở được: " + url);
        }
    }
}
