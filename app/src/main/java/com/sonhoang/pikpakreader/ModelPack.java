package com.sonhoang.pikpakreader;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPInputStream;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * One optional on-device AI model: a few files downloaded only when the user wants them, from releases of the
 * public repo PrimoGin/readerPM-Public-APK (the CI mirrors them there with their licences), checked by SHA-256,
 * and kept in Android/data/com.sonhoang.pikpakreader/files/models/&lt;id&gt; until "Xoá".
 */
final class ModelPack {

    private static final String REPO = "https://github.com/PrimoGin/readerPM-Public-APK/releases/download/";

    /** One file: name on the release, name on the phone, size (-1 = not known ahead) and SHA-256 on the phone. */
    static final class Part {
        final String asset, local, sha;
        final long size, transfer;
        final boolean gz;
        Part(String asset, String local, long size, String sha, boolean gz, long transfer) {
            this.asset = asset; this.local = local; this.size = size; this.sha = sha; this.gz = gz;
            this.transfer = transfer;
        }
        static Part plain(String asset, String local, long size, String sha) {
            return new Part(asset, local, size, sha, false, size);
        }
    }

    /**
     * One version of a model. A newer one is downloaded into a folder of its own and the old one goes only when the new
     * one is whole, so a film can be heard all the time.
     */
    static final class Edition {
        /** Counts up: the higher one is newer. */
        final int n;
        /** "v1.5"; "" for a model that has had one version only. */
        final String name;
        /** Its folder inside the model's; "" is the model's folder itself. */
        final String folder;
        final String downloadSize, note;
        final Part[] parts;
        Edition(int n, String name, String folder, String downloadSize, String note, Part... parts) {
            this.n = n; this.name = name; this.folder = folder; this.downloadSize = downloadSize; this.note = note;
            this.parts = parts;
        }
    }

    // ------------------------------------------------------------------ the packs

    /** SenseVoice (Chinese, English, Japanese, Korean, Cantonese) + the Silero voice detector. */
    static final ModelPack SENSEVOICE = new ModelPack("sensevoice", "SenseVoice",
            "nghe tiếng Trung, Anh, Nhật, Hàn, Quảng Đông", "asr-models", "khoảng 160 MB", "khoảng 240 MB",
            Part.plain("silero_vad.onnx", "silero_vad.onnx", 643_854L,
                    "9e2449e1087496d8d4caba907f23e0bd3f78d91fa552479bb9c23ac09cbb1fd6"),
            Part.plain("sensevoice-tokens.txt", "tokens.txt", 315_894L,
                    "f449eb28dc567533d7fa59be34e2abca8784f771850c78a47fb731a31429a1dc"),
            new Part("sensevoice-int8-2024-07-17.onnx.gz", "model.int8.onnx", 239_233_841L,
                    "c71f0ce00bec95b07744e116345e33d8cbbe08cef896382cf907bf4b51a2cd51", true, 160_300_000L));

    /** Zipformer Vietnamese (about 70 000 hours of speech, int8, 2025-04-20) + the Silero voice detector. */
    static final ModelPack VIET = new ModelPack("vi", "Zipformer tiếng Việt",
            "nghe tiếng Việt", "asr-models", "khoảng 78 MB", "khoảng 78 MB",
            Part.plain("silero_vad.onnx", "silero_vad.onnx", 643_854L,
                    "9e2449e1087496d8d4caba907f23e0bd3f78d91fa552479bb9c23ac09cbb1fd6"),
            Part.plain("vi-zipformer-tokens.txt", "tokens.txt", 25_847L,
                    "f536d03c2e95ebd2930cf0abec88e823bd17d3c1933da7ae6a82db3b80605e15"),
            Part.plain("vi-zipformer-decoder.onnx", "decoder.onnx", 5_165_084L,
                    "d1d27cca84c824a8acf5ce6edf0f2c0880cfe295d2e69b95134de1707e1d9998"),
            Part.plain("vi-zipformer-joiner.int8.onnx", "joiner.int8.onnx", 1_033_417L,
                    "38ec49e1c18e4feb0cad4de13e25c83a866cf56f4a66f22e8ff579d591a69a46"),
            Part.plain("vi-zipformer-encoder.int8.onnx", "encoder.int8.onnx", 70_876_129L,
                    "b3abdef7a660fea7faf5e076b3c7613b0fc98406707103784d018189bb522124"));

    /** Hy-MT3 1.8B (Tencent, Apache-2.0), 4-bit GGUF, run by llama.cpp: translates between 30-odd languages. */
    static final ModelPack HYMT = new ModelPack("mt", "Hy-MT3 1.8B",
            "dịch trên máy, không cần mạng", "mt-models", "khoảng 1,35 GB", "khoảng 1,35 GB",
            new Part("Hy-MT3-1.8B-Q4_K_M.gguf", "hy-mt3-1.8b-q4_k_m.gguf", -1L,
                    "bae6e591103654ff43ef0de7d1492f6e6df1f955505f6bb2cc52e86fc399a942", false, 1_350_000_000L));

    /**
     * Parakeet Ultra (Moondream's post-training of NVIDIA's Parakeet TDT 0.6B v3, CC BY 4.0; ONNX int8 export by
     * sherpa-onnx): English and 24 other European languages, more exact than SenseVoice there. Sơn picked Ultra
     * over plain v3 (18/12/2026): fewer mistakes in every language sherpa-onnx measured. Optional: once SenseVoice has settled a film on English (or the
     * audio track says a European language SenseVoice does not know), the film is heard by Parakeet instead. It has
     * no voice detector of its own: it uses SenseVoice's, so SenseVoice stays needed.
     */
    static final ModelPack PARAKEET = new ModelPack("parakeet", "Parakeet Ultra",
            "nghe tiếng Anh và 24 tiếng châu Âu chính xác hơn, tự đổi sang khi phim là các tiếng đó",
            "asr-models", "khoảng 485 MB", "khoảng 670 MB",
            Part.plain("parakeet-ultra-tokens.txt", "tokens.txt", 93_939L,
                    "d58544679ea4bc6ac563d1f545eb7d474bd6cfa467f0a6e2c1dc1c7d37e3c35d"),
            Part.plain("parakeet-ultra-decoder.int8.onnx", "decoder.int8.onnx", 11_845_274L,
                    "1fab98fe6c12aded87d2da66272cc9e148d0a0044ce3850a12fe56302ec4a922"),
            Part.plain("parakeet-ultra-joiner.int8.onnx", "joiner.int8.onnx", 6_355_277L,
                    "8a71aaccfdba3d451775507a889afd2257d2e754463fd81095a8c8f290f924c2"),
            new Part("parakeet-ultra-encoder.int8.onnx.gz", "encoder.int8.onnx", 652_282_345L,
                    "b43072e1b721f18a3df03fcfeb763ff7c4debdf29843598a3aba2f703e2780a3", true, 464_656_087L));

    // ---- added 20/12/2026 (Sơn: "làm cả 4"): all mirrored by the CI from k2-fsa/sherpa-onnx's releases

    private static final Part SILERO = Part.plain("silero_vad.onnx", "silero_vad.onnx", 643_854L,
            "9e2449e1087496d8d4caba907f23e0bd3f78d91fa552479bb9c23ac09cbb1fd6");

    /**
     * Qwen3-ASR 0.6B (Qwen, Alibaba; Apache-2.0), int8 export of sherpa-onnx: 30 languages and 22 Chinese dialects in
     * one model, tells the language itself, holds up under music and song. Heavy (about 1 GB) and slower than
     * SenseVoice on a phone: made for hearing ahead. Carries its own voice detector.
     */
    static final ModelPack QWEN3 = new ModelPack("qwen3", "Qwen3-ASR 0.6B",
            "nghe 30 thứ tiếng (cả tiếng Việt) trong một mô hình, chịu được nhạc nền · nặng, chậm hơn SenseVoice",
            "asr-models", "khoảng 985 MB", "khoảng 985 MB",
            SILERO,
            Part.plain("qwen3-asr-merges.txt", "tokenizer/merges.txt", 1_671_853L,
                    "8831e4f1a044471340f7c0a83d7bd71306a5b867e95fd870f74d0c5308a904d5"),
            Part.plain("qwen3-asr-tokenizer_config.json", "tokenizer/tokenizer_config.json", 12_487L,
                    "4942d005604266809309cabc9f4e9cb89ce855d59b14681fdc0e1cc62ea26c4c"),
            Part.plain("qwen3-asr-vocab.json", "tokenizer/vocab.json", 2_776_833L,
                    "ca10d7e9fb3ed18575dd1e277a2579c16d108e32f27439684afa0e10b1440910"),
            Part.plain("qwen3-asr-conv_frontend.onnx", "conv_frontend.onnx", 44_148_281L,
                    "d22dc4423e0940e49884e903d2ea2f7e5567c14fc1aed97e4e26d6b8f208ef9e"),
            Part.plain("qwen3-asr-encoder.int8.onnx", "encoder.int8.onnx", 182_491_662L,
                    "60748d3e6744a57c9c91e1b17424a6c2990567e8adceb0783940c03ed98fa9d9"),
            Part.plain("qwen3-asr-decoder.int8.onnx", "decoder.int8.onnx", 755_914_231L,
                    "4f6885be5959ae26af3089d38ee7972c5fafbeeb1cf8d5e76eab6d8b61ca5771"));

    /**
     * Cohere Transcribe 2.0 Nano (Cohere Labs, Apache-2.0; 450M), sherpa-onnx's int8 export wrapped by
     * tools/wrap_cohere_nano.py so the 2.0.4 runtime can read it: 14 languages, writes punctuation. About three times
     * as fast as Qwen3-ASR and half its memory (measured on a PC, 23/12/2026). Carries its own voice detector.
     */
    static final ModelPack NANO = new ModelPack("nano", "Cohere Nano",
            "nghe 14 thứ tiếng (Việt, Anh, Nhật, Hàn, Trung, châu Âu), có dấu câu · nhẹ và nhanh hơn Qwen3-ASR",
            "asr-models", "khoảng 580 MB", "khoảng 955 MB",
            SILERO,
            Part.plain("cohere-nano-tokens.txt", "tokens.txt", 207_432L,
                    "21ab6cd6f8e45f78021764f2e904e66434ff3a82508463a7f0a218eada320899"),
            new Part("cohere-nano-decoder.int8.onnx.gz", "decoder.int8.onnx", 199_824_695L,
                    "002d10a92376fc06bd10a83974fc464349eea85f693912be4432ba4f01f1ffd9", true, 118_500_000L),
            new Part("cohere-nano-encoder.int8.onnx.gz", "encoder.int8.onnx", 754_558_800L,
                    "178e6ab1e93f4e3f19fcaef52d7051c18fa948ada3546018881d6beee968d04a", true, 459_800_000L));

    /**
     * Haas-ja (Third Intelligence, Apache-2.0; Parakeet-TDT with a Kimi Delta Attention prediction network): hears only
     * Japanese. Used by itself once SenseVoice has settled a film on Japanese, as Parakeet is for English, or for every
     * film when Sơn picks it. v1.5 (18/12/2026): sherpa-onnx's 4-bit export, decoder wired by tools/wrap_haas_ja.py to
     * leave out "um" and false starts. Made-up talk, wrong characters against v1.0: 11.5 -> 8.6 % (15cl in HANDOFF).
     */
    static final ModelPack HAAS = new ModelPack("haas", "Haas-ja (tiếng Nhật)",
            "nghe phim tiếng Nhật chính xác hơn SenseVoice, tự đổi sang khi phim là tiếng Nhật", "asr-models",
            new Edition(2, "v1.5", "v1.5", "khoảng 335 MB", "nghe hội thoại tốt hơn, nhẹ hơn, bỏ tiếng ậm ừ",
                    SILERO,
                    Part.plain("haas-ja-tokens.txt", "tokens.txt", 28_704L,
                            "ec78b13c5d9f156cf0d5fdbd6b5aec5785680f319c92630c11d5d11b14b83a84"),
                    Part.plain("haas-ja-v1.5-decoder.int8.onnx", "decoder.int8.onnx", 4_001_073L,
                            "89fcd645b0f276f909878d78ee4bcdad1c8dba6b28a8ae3c4deecec68f78b150"),
                    Part.plain("haas-ja-v1.5-joiner.int8.onnx", "joiner.int8.onnx", 3_057_993L,
                            "7c0b79d8e7191984aef2e41e30fd53e3e36c398ce8e9fbbbd621e11063064b2b"),
                    // the encoder's graph names its weights file: both keep their names, side by side
                    new Part("haas-ja-v1.5-encoder.int4.onnx.gz", "encoder.int4.onnx", 41_939_117L,
                            "988723e640db6731a6b362b2605018cd60b847c656a521c93f0ff47859b462ff", true, 37_347_118L),
                    new Part("haas-ja-v1.5-encoder.int4.weights.gz", "encoder.int4.weights", 346_660_864L,
                            "e2a15518a27915f00ad4d2ebbe1e179275e9687d150af751232871ed2cced000", true, 290_280_557L)),
            new Edition(1, "v1.0", "", "khoảng 660 MB", "",
                    Part.plain("haas-ja-tokens.txt", "tokens.txt", 28_704L,
                            "ec78b13c5d9f156cf0d5fdbd6b5aec5785680f319c92630c11d5d11b14b83a84"),
                    Part.plain("haas-ja-decoder.int8.onnx", "decoder.int8.onnx", 3_999_407L,
                            "908f927904f173b887df5c8b856a0111b813371f92971084ec8bc1eaff996dfa"),
                    Part.plain("haas-ja-joiner.int8.onnx", "joiner.int8.onnx", 3_057_993L,
                            "bbd7583a0cad71cc5314d2076057cf7a36de62f9298f708211d9584a6dbbf196"),
                    Part.plain("haas-ja-encoder.int8.onnx", "encoder.int8.onnx", 652_283_116L,
                            "3c9223f05eb8fb24901709c8b56cfe56459fa01f6702c824085ca16fd979e16f")));

    private static final String MOON_TOKENS = "2870d843e14c1e187bf1913a521562a63b53933814bd7f2145120468f494a049";

    private static ModelPack moon(String lang, String name, String size, long enc, String encSha, long dec, String decSha) {
        return new ModelPack("moon-" + lang, "Moonshine " + name,
                "nghe nhanh tiếng " + name + " khi xem trực tiếp (phim web, PikPak) · giấy phép Moonshine dùng riêng, không thương mại",
                "asr-models", size, size,
                Part.plain("moonshine-" + lang + "-tokens.txt", "tokens.txt", 549_350L, MOON_TOKENS),
                Part.plain("moonshine-" + lang + "-encoder_model.ort", "encoder_model.ort", enc, encSha),
                Part.plain("moonshine-" + lang + "-decoder_model_merged.ort", "decoder_model_merged.ort", dec, decSha));
    }

    /** Moonshine "flavors" (Moonshine AI): tiny models for one language each, fast enough to hear while playing. */
    static final ModelPack MOON_JA = moon("ja", "Nhật", "khoảng 72 MB", 13_238_184L,
            "86ece73812604b9b5f1274b4d1e6eec0d783b96088ff46d49e30a53f881cad73", 58_327_272L,
            "9fcd9b71323a496b307e20dd305c4e9a1b533c7bedd6e4f660e974967dd60bb6");
    static final ModelPack MOON_KO = moon("ko", "Hàn", "khoảng 72 MB", 13_238_176L,
            "947260d46252f48eada86a34986b3f70c01d68a343959949a77375b94debd055", 58_327_336L,
            "95aa9f2e764b80625d2889d6ec9f05c965808e540ac50c16abd10c7ea33fe44b");
    static final ModelPack MOON_ZH = moon("zh", "Trung", "khoảng 141 MB", 31_326_816L,
            "c725a24b58595905921ea2a47e2bcf0f18c78f4d171d96136f2dcbc8c77a58a6", 109_424_520L,
            "bf79fce626e123739ec37eceb2b2a010a93d720da266dd5d8ef9a47ef9a7dc36");
    static final ModelPack MOON_VI = moon("vi", "Việt", "khoảng 141 MB", 31_326_816L,
            "5a63cf0e248ef463776fbad50784813b4185eb73136f1fb062c5722e667130dc", 109_424_520L,
            "0a4f007e9d585348d94124d8de47f7aefbc3e2d3fa44152646af7b94c639770d");

    /** The Moonshine model for a language (ja, ko, zh, vi), or null. */
    static ModelPack moonFor(String lang) {
        if (lang == null) return null;
        switch (lang) {
            case "ja": return MOON_JA;
            case "ko": return MOON_KO;
            case "zh": return MOON_ZH;
            case "vi": return MOON_VI;
            default: return null;
        }
    }

    private static ModelPack tiny(String id, String name, String size, String asset, long bytes, long gz, String sha) {
        return new ModelPack("tiny-" + id, "TinyASR " + name,
                "nghe tiếng " + name + " · rất nhẹ, có dấu câu",
                "asr-models", size, size,
                new Part("tinyasr-silero_vad.onnx.gz", "tiny_vad.onnx", 2_204_103L,
                        "f6f4407b41e05e277e7f5cfd9b9ae957b1dfe763c6076a934734c0b448e09b31", true, 1_936_861L),
                SILERO,
                new Part("tinyasr-lid.bin.gz", "lid.bin", 4_443_098L,
                        "fd4535843d26625a3267b5ca269e145007c62188da718672930bb409653e64bc", true, 3_878_012L),
                new Part("tinyasr-" + asset + ".tzf.gz", "asr.tzf", bytes, sha, true, gz));
    }

    /** TinyASR (Telegram, Apache-2.0, pinned c2e03f2): one small model a language, run by {@link TinyAsr}. */
    static final ModelPack TINY_JA = tiny("ja", "Nhật", "khoảng 45 MB", "ja", 43_302_166L, 38_764_152L,
            "a26b9d0a81371d26fd8bb53feff6488051496d9843da86a74f5838dc560b6da8");
    static final ModelPack TINY_VI = tiny("vi", "Việt", "khoảng 43 MB", "vi", 41_179_177L, 36_794_081L,
            "6c4f2ad58ad6444bae8c636c98d0ed6ef8305f266bac5769d948dcb366ade31f");
    static final ModelPack TINY_ZH = tiny("zh", "Trung", "khoảng 44 MB", "zh", 49_852_403L, 37_248_441L,
            "77e634e6b16298862169df056b9f279dc9d4fd13f982eccc4f690c86a35e1bdd");
    static final ModelPack TINY_KO = tiny("ko", "Hàn", "khoảng 44 MB", "ko", 42_241_406L, 37_771_646L,
            "e35c44fd5da9f41daed7a7a2f18ef5cf3c00946a828de698258a28dce367dc4b");
    static final ModelPack TINY_EN = tiny("en", "Anh, Nga, Ukraina", "khoảng 40 MB", "en-ru-uk", 38_257_705L, 33_400_935L,
            "78ab8bfdf294829dcc804ec9403283bb9ce4e69483ea59812c49ea5934b7ee69");
    static final ModelPack[] TINY = {TINY_JA, TINY_VI, TINY_ZH, TINY_KO, TINY_EN};

    /** The TinyASR model that hears a language, or null. */
    static ModelPack tinyFor(String lang) {
        if (lang == null) return null;
        switch (lang) {
            case "ja": return TINY_JA;
            case "vi": return TINY_VI;
            case "zh": return TINY_ZH;
            case "ko": return TINY_KO;
            case "en": case "ru": case "uk": return TINY_EN;
            default: return null;
        }
    }

    /** A TinyASR model that is there, when this build can run it; else null. */
    static ModelPack someTiny(Context c) {
        for (ModelPack m : TINY) if (m.ready(c)) return TinyAsr.available() ? m : null;
        return null;
    }

    static boolean anyTiny(Context c) { return someTiny(c) != null; }

    /** DPDFNet2 16 kHz (Ceva, Apache-2.0): takes noise and much of the music off each line before it is heard. */
    static final ModelPack DENOISE = new ModelPack("denoise", "DPDFNet (lọc nhạc nền)",
            "lọc tiếng ồn, nhạc nền ra khỏi lời nói trước khi máy nghe", "asr-models", "khoảng 10 MB", "khoảng 10 MB",
            Part.plain("dpdfnet2.onnx", "dpdfnet2.onnx", 10_249_356L,
                    "ce35d6025fc71df0ef10d1540e1b7916837bbfe5f6896deb744508d2cad487a9"));

    static final ModelPack[] ALL = {SENSEVOICE, VIET, PARAKEET, HAAS, NANO, QWEN3, MOON_JA, MOON_KO, MOON_ZH, MOON_VI,
            TINY_JA, TINY_VI, TINY_ZH, TINY_KO, TINY_EN, DENOISE, HYMT};

    // ------------------------------------------------------------------ one pack

    interface Listener {
        /** Main thread. {@code error} set when it stopped with an error; {@code done} when everything is there. */
        void on(long got, long total, boolean done, String error);
    }

    final String id, title, use, release;
    /** The versions this app knows, the newest first. */
    private final Edition[] own;
    /** A newer one from {@link ModelNews}, or null. */
    private volatile Edition offered;
    /** One from there that is on the phone, read from its folder: known also when the list no longer has it. */
    private volatile Edition kept;
    private volatile boolean keptRead;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private volatile Thread job;
    private volatile boolean cancel;
    private volatile long got, total;
    private volatile String lastError;

    private ModelPack(String id, String title, String use, String release, String downloadSize, String diskSize,
                      Part... parts) {
        this(id, title, use, release, new Edition(1, "", "", downloadSize, "", parts));
    }

    private ModelPack(String id, String title, String use, String release, Edition... own) {
        this.id = id; this.title = title; this.use = use; this.release = release; this.own = own;
    }

    void offer(Edition e) { offered = e; }

    /** The title without what stands in brackets. */
    String shortTitle() { return title.replaceAll("\\s*\\(.*", ""); }

    /** The version a download gets. */
    Edition newest() {
        Edition e = offered;
        return e != null && e.n > own[0].n ? e : own[0];
    }

    String downloadSize() { return newest().downloadSize; }

    /** "335 MB", for the end of a row. */
    String shortSize() { return downloadSize().replace("khoảng ", ""); }

    /** The version in use: the newest one that is whole; null when there is none. */
    private Edition active(Context c) {
        if (!keptRead) readKept(c);
        Edition best = null;
        Edition[] more = {offered, kept};
        for (Edition e : more) if (e != null && (best == null || e.n > best.n) && whole(c, e)) best = e;
        for (Edition e : own) if ((best == null || e.n > best.n) && whole(c, e)) best = e;
        return best;
    }

    /** The version in use ("v1.5"), "" when it has no name. */
    String version(Context c) {
        Edition e = active(c);
        return e == null ? "" : e.name;
    }

    /** A newer version than the one on the phone, or null (also when none is there). */
    Edition update(Context c) {
        ModelNews.load(c);
        Edition on = active(c), e = newest();
        return on != null && e.n > on.n ? e : null;
    }

    private static final String KEPT = "edition.json";

    private void readKept(Context c) {
        keptRead = true;
        File[] fs = dir(c).listFiles(File::isDirectory);
        if (fs != null) for (File f : fs) try (InputStream in = new FileInputStream(new File(f, KEPT))) {
            Edition e = ModelNews.edition(new org.json.JSONObject(PikPakApi.readAll(in)));
            if (e != null && e.folder.equals(f.getName()) && (kept == null || e.n > kept.n)) kept = e;
        } catch (Exception ignored) { }
    }

    private static void writeKept(File d, Edition e) throws Exception {
        org.json.JSONArray a = new org.json.JSONArray();
        for (Part p : e.parts) a.put(new org.json.JSONObject().put("asset", p.asset).put("local", p.local).put("size", p.size)
                .put("sha256", p.sha).put("gz", p.gz).put("transfer", p.transfer));
        AppDirs.writeAtomic(new File(d, KEPT), new org.json.JSONObject().put("n", e.n).put("name", e.name).put("size", e.downloadSize)
                .put("note", e.note).put("parts", a).toString().getBytes(StandardCharsets.UTF_8));
    }

    private File dir(Context c, Edition e) { return e.folder.isEmpty() ? dir(c) : new File(dir(c), e.folder); }

    private boolean whole(Context c, Edition e) {
        File d = dir(c, e);
        for (Part p : e.parts) if (!have(d, p)) return false;
        return true;
    }

    /** The folder that holds every model: Android/data/…/files/models. */
    static File root(Context c) {
        migrate(c);
        return AppDirs.keep(c, "models");
    }

    /** The models folder as the user would find it with a file manager. */
    static String rootDisplay(Context c) {
        String p = root(c).getAbsolutePath();
        int i = p.indexOf("/Android/");
        return i >= 0 ? "Bộ nhớ máy/" + p.substring(i + 1) : p;
    }

    /** All models together, for the settings row. */
    static long allOnDisk(Context c) {
        long n = 0;
        for (ModelPack m : ALL) n += m.onDisk(c);
        return n;
    }

    private static volatile boolean migrated;

    /** Before 4.6.7 the SenseVoice files sat in files/asr: move them into files/models/sensevoice. */
    private static void migrate(Context c) {
        if (migrated) return;
        migrated = true;
        File old = AppDirs.keep(c, "asr");
        File[] fs = old.listFiles();
        File to = new File(AppDirs.keep(c, "models"), "sensevoice");
        //noinspection ResultOfMethodCallIgnored
        to.mkdirs();
        if (fs != null) for (File f : fs) {
            File dst = new File(to, f.getName());
            if (!dst.exists() && !f.renameTo(dst)) { //noinspection ResultOfMethodCallIgnored
                f.delete(); }
            else if (f.exists()) { //noinspection ResultOfMethodCallIgnored
                f.delete(); }
        }
        //noinspection ResultOfMethodCallIgnored
        old.delete();
    }

    File dir(Context c) {
        File d = new File(root(c), id);
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    /** A file of the version in use. */
    File file(Context c, String local) {
        Edition e = active(c);
        return new File(dir(c, e == null ? newest() : e), local);
    }

    /** All files there and whole (each was checked by SHA-256 when it was downloaded). */
    boolean ready(Context c) {
        return active(c) != null;
    }

    private static boolean have(File d, Part p) {
        File f = new File(d, p.local);
        if (!f.isFile()) return false;
        if (p.size > 0) return f.length() == p.size;
        // size not known ahead: a note written after the SHA-256 check holds the length that was checked
        try (InputStream in = new FileInputStream(new File(d, p.local + ".ok"))) {
            byte[] b = new byte[32];
            int n = in.read(b);
            return n > 0 && Long.parseLong(new String(b, 0, n, StandardCharsets.US_ASCII).trim()) == f.length();
        } catch (Exception e) {
            return false;
        }
    }

    boolean downloading() { return job != null; }

    long onDisk(Context c) {
        return size(dir(c));
    }

    private static long size(File d) {
        long n = 0;
        File[] fs = d.listFiles();
        if (fs != null) for (File f : fs) n += f.isDirectory() ? size(f) : f.length();
        return n;
    }

    private static void wipe(File d) {
        File[] fs = d.listFiles();
        if (fs != null) for (File f : fs) {
            if (f.isDirectory()) wipe(f);
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    /** For the settings row. */
    String summary(Context c) {
        if (downloading()) {
            long t = total;
            return t > 0 ? "Đang tải " + Math.min(100, got * 100 / t) + "% (" + App.humanSize(got) + " / "
                    + App.humanSize(t) + ")" : "Đang tải…";
        }
        String e = lastError;
        Edition on = active(c);
        if (on != null) return (e != null ? "Lỗi lần trước: " + e + " · " : "") + "Đã tải" + (on.name.isEmpty() ? "" : " bản " + on.name)
                + " · " + App.humanSize(onDisk(c)) + " trên máy";
        long part = onDisk(c);
        return (e != null ? "Lỗi lần trước: " + e + " · " : "") + "Chưa tải · tải về " + downloadSize()
                + (part > 0 ? " · đã có " + App.humanSize(part) + ", tải tiếp từ đó" : "");
    }

    void listen(Listener l) { if (l != null) listeners.addIfAbsent(l); }
    void unlisten(Listener l) { listeners.remove(l); }

    /** Starts the download (or carries on with a stopped one). Nothing happens if it is already running. */
    synchronized void download(Context ctx) {
        if (job != null) return;
        Context c = ctx.getApplicationContext();
        cancel = false;
        lastError = null;
        Edition want = newest();
        Thread t = new Thread(() -> {
            String err = null;
            boolean whole = false;
            try {
                fetchAll(c, want);
                if (want == offered) {
                    writeKept(dir(c, want), want);
                    kept = want;
                }
                whole = true;
                dropOthers(c, want);
            } catch (Exception e) {
                err = cancel ? null : App.errorText(e);
            } finally {
                lastError = err;
                job = null;
                final String fe = err;
                final boolean ok = whole;
                MAIN.post(() -> { for (Listener l : listeners) l.on(got, total, ok, fe); });
            }
        }, "model-download-" + id);
        job = t;
        t.start();
    }

    void cancel() { cancel = true; }

    /** Deletes the model (and any half-downloaded file). */
    void delete(Context c) {
        cancel();
        if (this == HYMT) LocalMt.release();
        wipe(dir(c));
        kept = null;
    }

    /** The new version is whole: the old one's files go. (A film being heard with it keeps its open files.) */
    private void dropOthers(Context c, Edition e) {
        if (e.folder.isEmpty()) return;
        File[] fs = dir(c).listFiles();
        if (fs != null) for (File f : fs) {
            if (f.getName().equals(e.folder)) continue;
            if (f.isDirectory()) wipe(f);
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    // ------------------------------------------------------------------ download

    private void fetchAll(Context c, Edition want) throws Exception {
        Part[] parts = want.parts;
        OkHttpClient http = new OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .followRedirects(true)
                .build();
        File d = dir(c, want);
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        long all = 0, have = 0;
        for (Part p : parts) {
            all += p.transfer;
            if (have(d, p)) have += p.transfer;
        }
        total = all;
        got = have;
        progress();
        long need = 50L << 20;
        for (Part p : parts) if (!have(d, p)) need += p.transfer + (p.gz ? p.size : 0);
        long free = d.getUsableSpace();
        if (free > 0 && free < need)
            throw new IOException("Máy còn trống " + App.humanSize(free) + ", cần khoảng " + App.humanSize(need));
        for (Part p : parts) {
            if (have(d, p)) continue;
            File f = new File(d, p.local);
            File part = new File(d, p.asset + ".part");
            long before = got;
            long real = fetch(http, REPO + release + "/" + p.asset, part, before);
            if (cancel) throw new IOException("Đã dừng");
            if (real > 0 && real != p.transfer) {          // the server told the real size: keep the bar honest
                total += real - p.transfer;
            }
            File tmp = new File(d, p.local + ".tmp");
            //noinspection ResultOfMethodCallIgnored
            tmp.getParentFile().mkdirs();          // a pack may keep files in a folder (Qwen3's tokenizer/)
            if (p.gz) {
                try (InputStream in = new GZIPInputStream(new FileInputStream(part), 1 << 16);
                     OutputStream out = new FileOutputStream(tmp)) {
                    copy(in, out);
                }
            } else {
                AppDirs.replace(part, tmp);
            }
            if ((p.size > 0 && tmp.length() != p.size) || !p.sha.equalsIgnoreCase(sha256(tmp))) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
                //noinspection ResultOfMethodCallIgnored
                part.delete();
                throw new IOException("File " + p.local + " tải về bị hỏng, thử tải lại");
            }
            AppDirs.replace(tmp, f);
            if (p.size <= 0) AppDirs.writeAtomic(new File(d, p.local + ".ok"),
                    String.valueOf(f.length()).getBytes(StandardCharsets.US_ASCII));
            //noinspection ResultOfMethodCallIgnored
            part.delete();
        }
    }

    /**
     * Downloads {@code url} into {@code part}, carrying on from what is already there.
     * Returns the whole file's size when the server said it, else -1.
     */
    private long fetch(OkHttpClient http, String url, File part, long before) throws IOException {
        for (int attempt = 0; ; attempt++) {
            long from = part.isFile() ? part.length() : 0;
            Request.Builder rb = new Request.Builder().url(url).header("User-Agent", "readerPM");
            if (from > 0) rb.header("Range", "bytes=" + from + "-");
            try (Response r = http.newCall(rb.build()).execute()) {
                if (r.code() == 416) return from;                 // already complete
                if (r.code() == 404) throw new IOException("Chưa có mô hình trên máy chủ (cần dựng bản mới)");
                if (!r.isSuccessful() || r.body() == null) throw new IOException("Máy chủ trả lỗi " + r.code());
                boolean append = from > 0 && r.code() == 206;
                if (!append) from = 0;
                long len = r.body().contentLength();
                long whole = len > 0 ? from + len : -1;
                got = before + from;
                byte[] buf = new byte[1 << 16];
                try (InputStream in = r.body().byteStream(); OutputStream out = new FileOutputStream(part, append)) {
                    long last = 0;
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        if (cancel) return whole;
                        out.write(buf, 0, n);
                        got += n;
                        long now = System.currentTimeMillis();
                        if (now - last > 400) { last = now; progress(); }
                    }
                }
                return whole;
            } catch (IOException e) {
                if (cancel || attempt >= 4) throw e;
                try { Thread.sleep(2000L * (attempt + 1)); } catch (InterruptedException ie) { throw e; }
            }
        }
    }

    private void progress() {
        final long g = got, t = total;
        MAIN.post(() -> { for (Listener l : listeners) l.on(g, t, false, null); });
    }

    private void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[1 << 16];
        int n;
        while ((n = in.read(buf)) > 0) {
            if (cancel) throw new IOException("Đã dừng");
            out.write(buf, 0, n);
        }
    }

    private static String sha256(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        }
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest()) sb.append(String.format("%02x", b & 0xff));
        return sb.toString();
    }
}
