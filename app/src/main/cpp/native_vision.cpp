// Picture understanding (Update 35): a vision-language model reads one picture and answers a question
// about it. Uses llama.cpp's multimodal library (mtmd) with a language model plus its projector file.
// The model is loaded for one request and freed afterwards, so it never sits in memory next to the
// chat model. Everything runs on the device's processor; no picture leaves the phone.

#include <jni.h>
#include <llama.h>
#include <mtmd.h>
#include <mtmd-helper.h>
#include <algorithm>
#include <atomic>
#include <chrono>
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

namespace {
using Clock = std::chrono::steady_clock;
std::atomic<bool> vision_cancelled{false};
std::mutex vision_mutex;
std::once_flag vision_backend;
Clock::time_point vision_end = Clock::now();

bool vision_stopped(void *) { return vision_cancelled.load() || Clock::now() >= vision_end; }
void need(bool ok, const char *why) { if (!ok) throw std::runtime_error(why); }
const char *stop_reason() { return vision_cancelled.load() ? "Cancelled." : "Time limit reached while looking at the picture."; }

using ModelPtr = std::unique_ptr<llama_model, decltype(&llama_model_free)>;
using ContextPtr = std::unique_ptr<llama_context, decltype(&llama_free)>;
using BatchPtr = std::unique_ptr<llama_batch_ext, decltype(&llama_batch_ext_free)>;
using SamplerPtr = std::unique_ptr<llama_sampler, decltype(&llama_sampler_free)>;
using MtmdPtr = std::unique_ptr<mtmd_context, decltype(&mtmd_free)>;
using BitmapPtr = std::unique_ptr<mtmd_bitmap, decltype(&mtmd_bitmap_free)>;
using ChunksPtr = std::unique_ptr<mtmd_input_chunks, decltype(&mtmd_input_chunks_free)>;

std::string chat_prompt(const llama_model *model, const std::string &content) {
    const char *tmpl = llama_model_chat_template(model, nullptr);
    if (tmpl) {
        llama_chat_message msg{"user", content.c_str()};
        std::vector<char> buf(content.size() + 4096);
        const int n = llama_chat_apply_template(tmpl, &msg, 1, true, buf.data(), static_cast<int>(buf.size()));
        if (n > 0 && n <= static_cast<int>(buf.size())) return std::string(buf.data(), static_cast<size_t>(n));
    }
    // Models whose template the engine does not recognise (for example SmolVLM) use this plain form.
    return "<|im_start|>User:" + content + "<end_of_utterance>\nAssistant:";
}
}

/** stage 1: model loaded, 2: picture understood, 3: writing (value = tokens so far). */
using VisionNotify = std::function<void(int, int)>;

std::string genesis_vision_describe(const std::string &model_path, const std::string &projector_path, const unsigned char *rgb, int width, int height,
                                    const std::string &question, int threads, int max_tokens, int seconds, int image_tokens, const VisionNotify &notify) {
    std::lock_guard<std::mutex> lock(vision_mutex);
#if defined(__aarch64__) && defined(GENESIS_REQUIRE_DOTPROD)
    need((getauxval(AT_HWCAP) & HWCAP_ASIMDDP) != 0, "This processor lacks the ARMv8.2 dot-product instructions the GENESIS engine needs.");
#endif
    need(rgb && width >= 16 && height >= 16 && width <= 4096 && height <= 4096, "The picture has an unusable size.");
    need(!question.empty() && question.size() <= 4000, "The question about the picture is empty or too long.");
    std::call_once(vision_backend, [] {
        llama_backend_init();
        llama_log_set([](enum ggml_log_level, const char *, void *) {}, nullptr);
    });
    mtmd_helper_log_set([](enum ggml_log_level, const char *, void *) {}, nullptr);
    threads = std::clamp(threads, 1, 8);
    max_tokens = std::clamp(max_tokens, 16, 1024);
    image_tokens = std::clamp(image_tokens, 64, 1024);
    vision_end = Clock::now() + std::chrono::seconds(std::clamp(seconds, 30, 900));

    auto mp = llama_model_default_params();
    mp.n_gpu_layers = 0;
    mp.progress_callback = [](float, void *p) { return !vision_stopped(p); };
    ModelPtr model(llama_model_load_from_file(model_path.c_str(), mp), llama_model_free);
    need(!vision_stopped(nullptr), stop_reason());
    need(bool(model), "The vision model could not be loaded. Download it again or free some memory.");

    auto vp = mtmd_context_params_default();
    vp.use_gpu = false;
    vp.print_timings = false;
    vp.n_threads = threads;
    vp.warmup = false;
    vp.image_max_tokens = image_tokens;
    MtmdPtr vision(mtmd_init_from_file(projector_path.c_str(), model.get(), vp), mtmd_free);
    need(bool(vision), "The picture part of the vision model could not be loaded. Download it again.");
    need(mtmd_support_vision(vision.get()), "This model cannot look at pictures.");
    if (notify) notify(1, 0);

    BitmapPtr bitmap(mtmd_bitmap_init(static_cast<uint32_t>(width), static_cast<uint32_t>(height), rgb), mtmd_bitmap_free);
    need(bool(bitmap), "The picture could not be prepared.");
    const std::string prompt = chat_prompt(model.get(), std::string(mtmd_default_marker()) + "\n" + question);
    mtmd_input_text text{prompt.c_str(), prompt.size(), true, true};
    ChunksPtr chunks(mtmd_input_chunks_init(), mtmd_input_chunks_free);
    const mtmd_bitmap *bitmaps[1] = {bitmap.get()};
    need(mtmd_tokenize(vision.get(), chunks.get(), &text, bitmaps, 1) == 0, "The picture could not be prepared for the model.");
    const int prompt_tokens = static_cast<int>(mtmd_helper_get_n_tokens(chunks.get()));

    auto cp = llama_context_default_params();
    cp.n_ctx = static_cast<uint32_t>(std::clamp((prompt_tokens + max_tokens + 64 + 255) / 256 * 256, 1024, 8192));
    need(prompt_tokens + 32 < static_cast<int>(cp.n_ctx), "The picture is too large for this model.");
    cp.n_batch = 256;
    cp.n_ubatch = 128;
    cp.n_seq_max = 1;
    cp.n_threads = threads;
    cp.n_threads_batch = threads;
    cp.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_AUTO;
    cp.no_perf = true;
    cp.abort_callback = vision_stopped;
    cp.abort_callback_data = nullptr;
    ContextPtr ctx(llama_init_from_model(model.get(), cp), llama_free);
    need(bool(ctx), "Not enough memory to look at this picture.");

    llama_pos pos = 0;
    const int evaluated = mtmd_helper_eval_chunks(vision.get(), ctx.get(), chunks.get(), 0, 0, static_cast<int32_t>(cp.n_batch), true, &pos);
    need(!vision_stopped(nullptr), stop_reason());
    need(evaluated == 0, "The model could not process the picture.");
    if (notify) notify(2, 0);

    BatchPtr batch(llama_batch_ext_init(ctx.get()), llama_batch_ext_free);
    need(bool(batch), "Batch allocation failed.");
    SamplerPtr sampler(llama_sampler_chain_init(llama_sampler_chain_default_params()), llama_sampler_free);
    const llama_vocab *vocab = llama_model_get_vocab(model.get());
    llama_sampler_chain_add(sampler.get(), llama_sampler_init_penalties(llama_vocab_n_tokens(vocab), 64, 1.1f, 0.0f, 0.0f));
    llama_sampler_chain_add(sampler.get(), llama_sampler_init_top_k(40));
    llama_sampler_chain_add(sampler.get(), llama_sampler_init_top_p(0.9f, 1));
    llama_sampler_chain_add(sampler.get(), llama_sampler_init_temp(0.2f));
    llama_sampler_chain_add(sampler.get(), llama_sampler_init_dist(LLAMA_DEFAULT_SEED));

    std::string out;
    for (int produced = 0; produced < max_tokens; ++produced) {
        if (vision_stopped(nullptr)) { need(!out.empty(), stop_reason()); break; }
        const llama_token token = llama_sampler_sample(sampler.get(), ctx.get(), -1);
        if (llama_vocab_is_eog(vocab, token)) break;
        char piece[256];
        const int n = llama_token_to_piece(vocab, token, piece, sizeof(piece), 0, false);
        if (n > 0) out.append(piece, static_cast<size_t>(n));
        if (static_cast<uint32_t>(pos) + 1 >= cp.n_ctx) break;
        llama_batch_ext_clear(batch.get());
        const int idx = llama_batch_ext_add_token(batch.get(), 0, token);
        need(idx >= 0 && llama_batch_ext_set_pos(batch.get(), idx, &pos), "Batch preparation failed.");
        llama_batch_ext_set_output_logits(batch.get(), idx, true);
        if (llama_process(ctx.get(), LLAMA_PROCESS_TYPE_DECODE, batch.get()) != 0) { need(!out.empty(), stop_reason()); break; }
        ++pos;
        if (notify && (produced & 7) == 7) notify(3, produced + 1);
    }
    need(!out.empty(), "The model gave no description of the picture.");
    return out;
}

void genesis_vision_cancel(bool on) { vision_cancelled.store(on); }

namespace {
std::string bytes(JNIEnv *env, jbyteArray value) {
    if (!value) return {};
    const jsize n = env->GetArrayLength(value);
    std::string out(static_cast<size_t>(n), '\0');
    if (n > 0) env->GetByteArrayRegion(value, 0, n, reinterpret_cast<jbyte *>(&out[0]));
    return out;
}
}

extern "C" JNIEXPORT void JNICALL Java_org_genesis_preview_NativeVision_resetCancel(JNIEnv *, jclass) { genesis_vision_cancel(false); }
extern "C" JNIEXPORT void JNICALL Java_org_genesis_preview_NativeVision_cancel(JNIEnv *, jclass) { genesis_vision_cancel(true); }

extern "C" JNIEXPORT jbyteArray JNICALL Java_org_genesis_preview_NativeVision_describe(JNIEnv *env, jclass, jbyteArray model, jbyteArray projector, jbyteArray rgb,
        jint width, jint height, jbyteArray question, jint threads, jint maxTokens, jint seconds, jint imageTokens, jobject progress) {
    try {
        const std::string pixels = bytes(env, rgb);
        need(width > 0 && height > 0 && pixels.size() == static_cast<size_t>(width) * static_cast<size_t>(height) * 3, "The picture data does not match its size.");
        jmethodID method = nullptr;
        if (progress) {
            jclass type = env->GetObjectClass(progress);
            method = env->GetMethodID(type, "onProgress", "(II)V");
            env->DeleteLocalRef(type);
            if (env->ExceptionCheck()) return nullptr;
        }
        VisionNotify notify = [&](int stage, int value) {
            if (!method) return;
            env->CallVoidMethod(progress, method, static_cast<jint>(stage), static_cast<jint>(value));
            if (env->ExceptionCheck()) { env->ExceptionClear(); genesis_vision_cancel(true); }
        };
        const std::string text = genesis_vision_describe(bytes(env, model), bytes(env, projector), reinterpret_cast<const unsigned char *>(pixels.data()),
            width, height, bytes(env, question), threads, maxTokens, seconds, imageTokens, notify);
        jbyteArray out = env->NewByteArray(static_cast<jsize>(text.size()));
        if (out) env->SetByteArrayRegion(out, 0, static_cast<jsize>(text.size()), reinterpret_cast<const jbyte *>(text.data()));
        return out;
    } catch (const std::exception &e) {
        jclass type = env->FindClass("java/lang/IllegalStateException");
        if (type) env->ThrowNew(type, e.what());
        return nullptr;
    }
}
