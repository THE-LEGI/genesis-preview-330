// Her eyes for paper (Update 78): a page that is only a picture becomes text. A small reading model and its projector (llama.cpp, mtmd)
// stay loaded for all pages of a document, so only the first page has to wait for them. native_vision.cpp loads its model for one
// picture and writes freely; here every word has to be the one on the paper:
//   it always takes the most likely word piece, and nothing is held against saying something twice, because tables and forms do that;
//   a circle the model runs into is noticed, cut off and told, so nobody takes such a page for a complete one.
// Everything runs on the phone's processor. No picture leaves the phone, and none is written to a file.

#include <jni.h>
#include <ggml.h>
#include <gguf.h>
#include <llama.h>
#include <mtmd.h>
#include <mtmd-helper.h>
#include <algorithm>
#include <atomic>
#include <chrono>
#include <cmath>
#include <cstdlib>
#include <cstring>
#include <functional>
#include <memory>
#include <mutex>
#include <stdexcept>
#include <string>
#include <vector>
#if defined(__aarch64__) && defined(GENESIS_REQUIRE_DOTPROD)
#include <sys/auxv.h>
#include <asm/hwcap.h>
#endif

/** 0..1000 of the page that is being read. */
using ReaderNotify = std::function<void(int)>;

namespace {
using Clock = std::chrono::steady_clock;
constexpr int SEEN = 500;                       // looking at the page is about half of the work, writing it down the other half
std::atomic<bool> reader_cancelled{false};
std::mutex reader_mutex;
std::once_flag reader_backend;
Clock::time_point reader_end = Clock::now();

bool reader_stopped(void *) { return reader_cancelled.load() || Clock::now() >= reader_end; }
void need(bool ok, const char *why) { if (!ok) throw std::runtime_error(why); }
const char *reader_reason() { return reader_cancelled.load() ? "Cancelled." : "Time limit reached while reading the page."; }

struct Reader {
    std::unique_ptr<llama_model, decltype(&llama_model_free)> model{nullptr, llama_model_free};
    std::unique_ptr<mtmd_context, decltype(&mtmd_free)> eyes{nullptr, mtmd_free};
    std::unique_ptr<llama_context, decltype(&llama_free)> ctx{nullptr, llama_free};
    int layers = 0, room = 0;
    const ReaderNotify *notify = nullptr;
};
std::unique_ptr<Reader> reader;

/** Called after every layer of the seeing half: says how far it is and may stop it. */
bool reader_layer(ggml_tensor *t, bool ask, void *) {
    const bool layer = std::strncmp(t->name, "layer_out-", 10) == 0;
    if (ask) return layer;
    if (layer && reader && reader->layers > 0 && reader->notify && *reader->notify) (*reader->notify)(std::min(SEEN, (std::atoi(t->name + 10) + 1) * SEEN / reader->layers));
    return !reader_stopped(nullptr);
}

/** How many layers the seeing half has; 0 when the file does not say it. */
int reader_layers(const std::string &path) {
    std::unique_ptr<gguf_context, decltype(&gguf_free)> file(gguf_init_from_file(path.c_str(), gguf_init_params{true, nullptr}), gguf_free);
    if (!file) return 0;
    const int64_t at = gguf_find_key(file.get(), "clip.vision.block_count");
    return at >= 0 && gguf_get_kv_type(file.get(), at) == GGUF_TYPE_UINT32 ? static_cast<int>(gguf_get_val_u32(file.get(), at)) : 0;
}

/**
 * How many word pieces at the end only repeat what stands before them; 0 when nothing goes round in circles. A row of dots, an empty row
 * of a table or the same amount in twenty rows may stand on a paper, so it has to be long and often.
 */
int reader_circle(const std::vector<llama_token> &ids) {
    const int n = static_cast<int>(ids.size());
    for (int p = 1; p <= 96; ++p) {
        const int times = std::max(p < 24 ? 12 : 6, (199 + p) / p);
        if (n < p * times) continue;
        bool same = true;
        for (int i = n - 1; same && i >= n - p * (times - 1); --i) same = ids[static_cast<size_t>(i)] == ids[static_cast<size_t>(i - p)];
        if (same) return p * (times - 1);
    }
    return 0;
}
}

void genesis_reader_release() { std::lock_guard<std::mutex> lock(reader_mutex); reader.reset(); }
void genesis_reader_cancel(bool on) { reader_cancelled.store(on); }

/** @param picture how many steps a page may be cut into; more steps see smaller letters and take longer
 *  @param words how many word pieces a page may have at most */
void genesis_reader_load(const std::string &text, const std::string &projector, int threads, int picture, int words) {
    std::lock_guard<std::mutex> lock(reader_mutex);
    reader.reset();
#if defined(__aarch64__) && defined(GENESIS_REQUIRE_DOTPROD)
    need((getauxval(AT_HWCAP) & HWCAP_ASIMDDP) != 0, "This phone's processor is older than the engine requires (it needs ARM dot-product instructions, 2018 or newer).");
#endif
    std::call_once(reader_backend, [] { llama_backend_init(); });
    // The messages of the libraries would name files of the owner in the phone's log.
    llama_log_set([](enum ggml_log_level, const char *, void *) {}, nullptr);
    mtmd_helper_log_set([](enum ggml_log_level, const char *, void *) {}, nullptr);
    threads = std::clamp(threads, 1, 8); picture = std::clamp(picture, 64, 4096); words = std::clamp(words, 64, 8192);
    reader_end = Clock::now() + std::chrono::minutes(5);
    auto fresh = std::make_unique<Reader>();

    auto mp = llama_model_default_params();
    mp.n_gpu_layers = 0;
    mp.progress_callback = [](float, void *p) { return !reader_stopped(p); };
    fresh->model.reset(llama_model_load_from_file(text.c_str(), mp));
    need(!reader_stopped(nullptr), reader_reason());
    need(bool(fresh->model), "The reading model could not be loaded. Download it again or free some memory.");

    fresh->layers = reader_layers(projector);
    auto vp = mtmd_context_params_default();
    vp.use_gpu = false; vp.print_timings = false; vp.warmup = false; vp.n_threads = threads; vp.image_max_tokens = picture; vp.cb_eval = reader_layer;
    fresh->eyes.reset(mtmd_init_from_file(projector.c_str(), fresh->model.get(), vp));
    need(bool(fresh->eyes) && mtmd_support_vision(fresh->eyes.get()), "The reading model could not be loaded. Download it again or free some memory.");

    auto cp = llama_context_default_params();
    fresh->room = (picture + words + 128 + 255) / 256 * 256;
    cp.n_ctx = static_cast<uint32_t>(fresh->room);
    cp.n_batch = 512;
    cp.n_ubatch = 256;
    cp.n_seq_max = 1;
    cp.n_threads = threads;
    cp.n_threads_batch = threads;
    cp.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_AUTO;
    cp.no_perf = true;
    cp.abort_callback = reader_stopped;
    fresh->ctx.reset(llama_init_from_model(fresh->model.get(), cp));
    need(bool(fresh->ctx), "Not enough memory to read this page.");
    reader = std::move(fresh);
}

/**
 * Reads one page. before and after are what the model needs around the picture. The first row of the result tells how it went, parted by tabs:
 * 1 when the page was read to its end (0 when it was cut off or went round in circles), how sure the model was (0..100), how many word pieces; the text begins behind it.
 */
std::string genesis_reader_page(const unsigned char *rgb, int width, int height, const std::string &before, const std::string &after, int seconds, const ReaderNotify &notify) {
    std::lock_guard<std::mutex> lock(reader_mutex);
    need(bool(reader), "The reading model is not loaded.");
    need(rgb && width >= 28 && height >= 28 && width <= 8192 && height <= 8192, "The picture has an unusable size.");
    need(before.size() + after.size() <= 4000, "The question about the picture is empty or too long.");
    reader_end = Clock::now() + std::chrono::seconds(std::clamp(seconds, 30, 3600));
    struct Tell { const ReaderNotify *&place; Tell(const ReaderNotify *&p, const ReaderNotify *n) : place(p) { p = n; } ~Tell() { place = nullptr; } } tell(reader->notify, &notify);
    llama_context *ctx = reader->ctx.get();
    const llama_vocab *vocab = llama_model_get_vocab(reader->model.get());
    llama_memory_clear(llama_get_memory(ctx), true);

    std::unique_ptr<mtmd_bitmap, decltype(&mtmd_bitmap_free)> bitmap(mtmd_bitmap_init(static_cast<uint32_t>(width), static_cast<uint32_t>(height), rgb), mtmd_bitmap_free);
    std::unique_ptr<mtmd_input_chunks, decltype(&mtmd_input_chunks_free)> chunks(mtmd_input_chunks_init(), mtmd_input_chunks_free);
    std::unique_ptr<llama_batch_ext, decltype(&llama_batch_ext_free)> batch(llama_batch_ext_init(ctx), llama_batch_ext_free);
    need(bool(bitmap) && bool(chunks) && bool(batch), "Not enough memory to read this page.");
    const std::string prompt = before + mtmd_default_marker() + after;
    const mtmd_input_text text{prompt.c_str(), prompt.size(), false, true};
    const mtmd_bitmap *bitmaps[1] = {bitmap.get()};
    need(mtmd_tokenize(reader->eyes.get(), chunks.get(), &text, bitmaps, 1) == 0, "The picture could not be prepared for the model.");
    const int asked = static_cast<int>(mtmd_helper_get_n_tokens(chunks.get()));
    need(asked + 64 < reader->room, "The picture is too large for this model.");
    llama_pos pos = 0;
    const int seen = mtmd_helper_eval_chunks(reader->eyes.get(), ctx, chunks.get(), 0, 0, 512, true, &pos);
    need(!reader_stopped(nullptr), reader_reason());
    need(seen == 0, "The model could not process the picture.");

    const int most = reader->room - asked - 8, all = llama_vocab_n_tokens(vocab);
    std::vector<llama_token> ids;
    double sure = 0;
    bool ended = false;
    while (static_cast<int>(ids.size()) < most) {
        const float *next = llama_get_logits_ith(ctx, -1);
        need(next != nullptr, "The model could not process the picture.");
        const llama_token id = static_cast<llama_token>(std::max_element(next, next + all) - next);
        double sum = 0;
        for (int i = 0; i < all; ++i) if (next[i] > next[id] - 16.0f) sum += std::exp(static_cast<double>(next[i] - next[id]));
        if (llama_vocab_is_eog(vocab, id)) { ended = true; break; }
        ids.push_back(id); sure += 1.0 / sum;
        if (const int again = reader_circle(ids)) { ids.resize(ids.size() - static_cast<size_t>(again)); break; }
        llama_batch_ext_clear(batch.get());
        const int at = llama_batch_ext_add_token(batch.get(), 0, id);
        need(at >= 0 && llama_batch_ext_set_pos(batch.get(), at, &pos) && llama_batch_ext_set_output_logits(batch.get(), at, true), "The model could not process the picture.");
        const int done = llama_process(ctx, LLAMA_PROCESS_TYPE_DECODE, batch.get());
        need(!reader_stopped(nullptr), reader_reason());        // half a page is never kept as a whole one
        need(done == 0, "The model could not process the picture.");
        ++pos;
        if (notify && ids.size() % 8 == 0) notify(SEEN + std::min(1000 - SEEN - 10, static_cast<int>(ids.size()) * (1000 - SEEN) / (static_cast<int>(ids.size()) + 400)));
    }
    std::string out = std::string(ended ? "1" : "0") + "\t" + std::to_string(ids.empty() ? 0 : static_cast<int>(100.0 * sure / static_cast<double>(std::max<size_t>(1, ids.size())) + 0.5)) + "\t" + std::to_string(ids.size()) + "\n";
    for (const llama_token id : ids) {
        char piece[256];
        const int n = llama_token_to_piece(vocab, id, piece, sizeof(piece), 0, true);
        if (n > 0) out.append(piece, static_cast<size_t>(n));
    }
    return out;
}

namespace {
std::string bytes(JNIEnv *env, jbyteArray value) {
    if (!value) return {};
    const jsize n = env->GetArrayLength(value);
    std::string out(static_cast<size_t>(n), '\0');
    if (n > 0) env->GetByteArrayRegion(value, 0, n, reinterpret_cast<jbyte *>(&out[0]));
    return out;
}
void tell(JNIEnv *env, const std::exception &e) {
    jclass type = env->FindClass("java/lang/IllegalStateException");
    if (type) env->ThrowNew(type, e.what());
}
}

extern "C" JNIEXPORT void JNICALL Java_org_genesis_preview_NativeReader_resetCancel(JNIEnv *, jclass) { genesis_reader_cancel(false); }
extern "C" JNIEXPORT void JNICALL Java_org_genesis_preview_NativeReader_cancel(JNIEnv *, jclass) { genesis_reader_cancel(true); }
extern "C" JNIEXPORT void JNICALL Java_org_genesis_preview_NativeReader_release(JNIEnv *, jclass) { genesis_reader_release(); }

extern "C" JNIEXPORT void JNICALL Java_org_genesis_preview_NativeReader_load(JNIEnv *env, jclass, jbyteArray text, jbyteArray projector, jint threads, jint picture, jint words) {
    try { genesis_reader_load(bytes(env, text), bytes(env, projector), threads, picture, words); }
    catch (const std::exception &e) { tell(env, e); }
}

extern "C" JNIEXPORT jbyteArray JNICALL Java_org_genesis_preview_NativeReader_page(JNIEnv *env, jclass, jbyteArray rgb, jint width, jint height, jbyteArray before, jbyteArray after, jint seconds, jobject progress) {
    try {
        const std::string pixels = bytes(env, rgb);
        need(width > 0 && height > 0 && pixels.size() == static_cast<size_t>(width) * static_cast<size_t>(height) * 3, "The picture data does not match its size.");
        jmethodID method = nullptr;
        if (progress) {
            jclass type = env->GetObjectClass(progress);
            method = env->GetMethodID(type, "onProgress", "(I)V");
            env->DeleteLocalRef(type);
            if (env->ExceptionCheck()) return nullptr;
        }
        const ReaderNotify notify = [&](int part) {
            if (!method) return;
            env->CallVoidMethod(progress, method, static_cast<jint>(part));
            if (env->ExceptionCheck()) { env->ExceptionClear(); genesis_reader_cancel(true); }
        };
        const std::string text = genesis_reader_page(reinterpret_cast<const unsigned char *>(pixels.data()), width, height, bytes(env, before), bytes(env, after), seconds, notify);
        jbyteArray out = env->NewByteArray(static_cast<jsize>(text.size()));
        if (out) env->SetByteArrayRegion(out, 0, static_cast<jsize>(text.size()), reinterpret_cast<const jbyte *>(text.data()));
        return out;
    } catch (const std::exception &e) { tell(env, e); return nullptr; }
}
