// JNI bridge for com.sonhoang.pikpakreader.LocalMt: loads a GGUF model with llama.cpp and generates one reply.
// Text crosses JNI as UTF-8 byte arrays so no character is changed on the way.
#include <jni.h>
#include <atomic>
#include <string>
#include <vector>
#include "llama.h"

namespace {
struct Engine {
    llama_model *model = nullptr;
    llama_context *ctx = nullptr;
    llama_batch_ext *batch = nullptr;
    std::atomic<bool> stop{false};
};

bool abort_cb(void *data) { return static_cast<Engine *>(data)->stop.load(); }

std::string bytes(JNIEnv *env, jbyteArray a) {
    if (!a) return {};
    jsize n = env->GetArrayLength(a);
    std::string s(static_cast<size_t>(n), '\0');
    if (n > 0) env->GetByteArrayRegion(a, 0, n, reinterpret_cast<jbyte *>(&s[0]));
    return s;
}

jbyteArray toBytes(JNIEnv *env, const std::string &s) {
    jbyteArray a = env->NewByteArray(static_cast<jsize>(s.size()));
    if (a && !s.empty()) env->SetByteArrayRegion(a, 0, static_cast<jsize>(s.size()), reinterpret_cast<const jbyte *>(s.data()));
    return a;
}

bool decode(Engine *e, const llama_token *toks, int n, int pos0) {
    int nb = static_cast<int>(llama_n_batch(e->ctx));
    for (int i = 0; i < n; i += nb) {
        int m = n - i < nb ? n - i : nb;
        llama_batch_ext_clear(e->batch);
        for (int j = 0; j < m; ++j) {
            int idx = llama_batch_ext_add_token(e->batch, 0, toks[i + j]);
            if (idx < 0) return false;
            llama_pos p = pos0 + i + j;
            llama_batch_ext_set_pos(e->batch, idx, &p);
        }
        if (i + m == n) llama_batch_ext_set_output_logits(e->batch, m - 1, true);
        if (llama_process(e->ctx, LLAMA_PROCESS_TYPE_DECODE, e->batch) != 0) return false;
    }
    return true;
}
}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL Java_com_sonhoang_pikpakreader_LocalMt_nInit(JNIEnv *env, jclass, jstring jpath, jint nCtx, jint threads) {
    static bool once = false;
    if (!once) { llama_backend_init(); once = true; }
    const char *path = env->GetStringUTFChars(jpath, nullptr);
    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = 0;
    llama_model *model = llama_model_load_from_file(path, mp);
    env->ReleaseStringUTFChars(jpath, path);
    if (!model) return 0;
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = static_cast<uint32_t>(nCtx);
    cp.n_batch = 512;
    cp.n_ubatch = 512;
    cp.n_seq_max = 1;
    cp.n_threads = threads;
    cp.n_threads_batch = threads;
    llama_context *ctx = llama_init_from_model(model, cp);
    if (!ctx) { llama_model_free(model); return 0; }
    auto *e = new Engine();
    e->model = model;
    e->ctx = ctx;
    e->batch = llama_batch_ext_init(ctx);
    llama_set_abort_callback(ctx, abort_cb, e);
    return reinterpret_cast<jlong>(e);
}

// Returns the reply as UTF-8, or null when it failed or was stopped.
JNIEXPORT jbyteArray JNICALL Java_com_sonhoang_pikpakreader_LocalMt_nGenerate(JNIEnv *env, jclass, jlong h, jbyteArray jprompt,
        jint maxTokens, jfloat temp, jint topK, jfloat topP, jfloat repeat, jint seed) {
    auto *e = reinterpret_cast<Engine *>(h);
    if (!e) return nullptr;
    e->stop.store(false);
    const llama_vocab *vocab = llama_model_get_vocab(e->model);
    std::string prompt = bytes(env, jprompt);
    // the prompt carries its own begin token, so the tokenizer adds none and reads the special tokens
    int n = -llama_tokenize(vocab, prompt.data(), static_cast<int32_t>(prompt.size()), nullptr, 0, false, true);
    if (n <= 0) return nullptr;
    std::vector<llama_token> toks(static_cast<size_t>(n));
    if (llama_tokenize(vocab, prompt.data(), static_cast<int32_t>(prompt.size()), toks.data(), n, false, true) < 0) return nullptr;
    int nctx = static_cast<int>(llama_n_ctx(e->ctx));
    if (n + 8 >= nctx) return nullptr;
    if (maxTokens > nctx - n - 1) maxTokens = nctx - n - 1;
    llama_memory_clear(llama_get_memory(e->ctx), true);
    if (!decode(e, toks.data(), n, 0)) return nullptr;

    llama_sampler *smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
    if (temp <= 0.0f) {
        // the surest token each time, still kept from repeating itself
        llama_sampler_chain_add(smpl, llama_sampler_init_penalties(llama_vocab_n_tokens(vocab), 64, repeat, 0.0f, 0.0f));
        llama_sampler_chain_add(smpl, llama_sampler_init_greedy());
    } else {
        llama_sampler_chain_add(smpl, llama_sampler_init_top_k(topK));
        llama_sampler_chain_add(smpl, llama_sampler_init_penalties(llama_vocab_n_tokens(vocab), 64, repeat, 0.0f, 0.0f));
        llama_sampler_chain_add(smpl, llama_sampler_init_top_p(topP, 1));
        llama_sampler_chain_add(smpl, llama_sampler_init_temp(temp));
        llama_sampler_chain_add(smpl, llama_sampler_init_dist(static_cast<uint32_t>(seed)));
    }
    std::string out;
    int pos = n;
    bool ok = true;
    char buf[256];
    for (int i = 0; i < maxTokens; ++i) {
        if (e->stop.load()) { ok = false; break; }
        llama_token t = llama_sampler_sample(smpl, e->ctx, -1);
        if (llama_vocab_is_eog(vocab, t)) break;
        int k = llama_token_to_piece(vocab, t, buf, sizeof(buf), 0, false);
        if (k > 0) out.append(buf, static_cast<size_t>(k));
        if (!decode(e, &t, 1, pos)) { ok = false; break; }
        ++pos;
    }
    llama_sampler_free(smpl);
    if (!ok) return nullptr;
    return toBytes(env, out);
}

JNIEXPORT void JNICALL Java_com_sonhoang_pikpakreader_LocalMt_nStop(JNIEnv *, jclass, jlong h) {
    auto *e = reinterpret_cast<Engine *>(h);
    if (e) e->stop.store(true);
}

JNIEXPORT void JNICALL Java_com_sonhoang_pikpakreader_LocalMt_nFree(JNIEnv *, jclass, jlong h) {
    auto *e = reinterpret_cast<Engine *>(h);
    if (!e) return;
    if (e->batch) llama_batch_ext_free(e->batch);
    if (e->ctx) llama_free(e->ctx);
    if (e->model) llama_model_free(e->model);
    delete e;
}

}  // extern "C"
