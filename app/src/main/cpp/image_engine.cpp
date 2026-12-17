// GENESIS picture engine (Update 31): a thin JNI layer over stable-diffusion.cpp.
// Runs fully on the device. Model files are read only from the folder the app names
// (file access callback); nothing is downloaded or sent anywhere from here.
#include <jni.h>
#include <atomic>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>
#include "stable-diffusion.h"
#ifdef __ANDROID__
#include <android/log.h>
#define GLOG(...) __android_log_print(ANDROID_LOG_INFO, "GENESIS_IMAGE", __VA_ARGS__)
#else
#include <cstdio>
#define GLOG(...) (std::fprintf(stderr, __VA_ARGS__), std::fputc('\n', stderr))
#endif

namespace {
JavaVM* g_vm = nullptr;
std::mutex g_lock;            // one generation or upscale at a time
std::mutex g_ctx_lock;        // protects g_ctx for cancel()
sd_ctx_t* g_ctx = nullptr;
std::string g_ctx_key;
std::string g_root;           // only files below this folder may be read
std::atomic<bool> g_cancel{false};
std::string g_error;

struct Callback {
    JNIEnv* env;
    jobject target;
    jmethodID step;
    jmethodID preview;
};

std::string str(JNIEnv* env, jstring s) {
    if (!s) return std::string();
    const char* c = env->GetStringUTFChars(s, nullptr);
    std::string out(c ? c : "");
    if (c) env->ReleaseStringUTFChars(s, c);
    return out;
}

bool below_root(const char* path) {
    if (g_root.empty() || !path) return false;
    std::string p(path);
    if (p.find("/../") != std::string::npos || p.size() < 3 || p.compare(p.size() - 3, 3, "/..") == 0) return false;
    return p.compare(0, g_root.size(), g_root) == 0 && p.size() > g_root.size() && p[g_root.size()] == '/';
}

bool file_access(const char* path, sd_dgl_file_access_t access, void*) {
    // Reading model files inside the model folder is the only file access the engine gets.
    if (access == SD_DGL_FILE_WRITE) return false;
    bool ok = below_root(path);
    if (!ok) GLOG("blocked file access outside model folder");
    return ok;
}

void log_cb(enum sd_log_level_t level, const char* text, void*) {
    if (level >= SD_LOG_WARN && text) GLOG("%s", text);
}

JNIEnv* attached_env(bool* attached) {
    *attached = false;
    JNIEnv* env = nullptr;
    if (!g_vm) return nullptr;
    if (g_vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) == JNI_OK) return env;
#ifdef __ANDROID__
    if (g_vm->AttachCurrentThread(&env, nullptr) == JNI_OK) { *attached = true; return env; }
#else
    if (g_vm->AttachCurrentThread(reinterpret_cast<void**>(&env), nullptr) == JNI_OK) { *attached = true; return env; }
#endif
    return nullptr;
}

jbyteArray rgb_array(JNIEnv* env, const sd_tensor_t* image, int* w, int* h) {
    if (!image || sd_tensor_type(image) != SD_TENSOR_U8 || sd_tensor_rank(image) < 3) return nullptr;
    int64_t c = sd_tensor_dim(image, 0), width = sd_tensor_dim(image, 1), height = sd_tensor_dim(image, 2);
    if (width <= 0 || height <= 0 || width > 8192 || height > 8192 || (c != 3 && c != 4)) return nullptr;
    const uint8_t* src = static_cast<const uint8_t*>(sd_tensor_data(image));
    size_t n = static_cast<size_t>(width * height);
    std::vector<uint8_t> rgb(n * 3);
    for (size_t i = 0; i < n; i++) {
        rgb[i * 3] = src[i * c]; rgb[i * 3 + 1] = src[i * c + 1]; rgb[i * 3 + 2] = src[i * c + 2];
    }
    jbyteArray out = env->NewByteArray(static_cast<jsize>(rgb.size()));
    if (!out) return nullptr;
    env->SetByteArrayRegion(out, 0, static_cast<jsize>(rgb.size()), reinterpret_cast<const jbyte*>(rgb.data()));
    *w = static_cast<int>(width); *h = static_cast<int>(height);
    return out;
}

void progress_cb(const sd_generation_progress_t* p, void* data) {
    auto* cb = static_cast<Callback*>(data);
    if (!cb || !cb->target || !p) return;
    bool attached = false;
    JNIEnv* env = attached_env(&attached);
    if (!env) return;
    float step_seconds = 0;
    if (p->stage && std::strcmp(p->stage, "sampling") == 0 && p->stage_data) {
        auto* s = static_cast<const sd_sampling_progress_t*>(p->stage_data);
        step_seconds = s->step_seconds;
        if (cb->preview && s->denoised.frame_count > 0 && s->denoised.frames && s->denoised.frames[0]) {
            int w = 0, h = 0;
            jbyteArray rgb = rgb_array(env, s->denoised.frames[0], &w, &h);
            if (rgb) {
                env->CallVoidMethod(cb->target, cb->preview, rgb, w, h);
                env->DeleteLocalRef(rgb);
                if (env->ExceptionCheck()) env->ExceptionClear();
            }
        }
    }
    jstring stage = env->NewStringUTF(p->stage ? p->stage : "");
    env->CallVoidMethod(cb->target, cb->step, stage, static_cast<jlong>(p->completed), static_cast<jlong>(p->total), step_seconds);
    if (stage) env->DeleteLocalRef(stage);
    if (env->ExceptionCheck()) env->ExceptionClear();
    if (attached) g_vm->DetachCurrentThread();
}

bool set_ok(sd_status_t s, const char* what) {
    if (s == SD_STATUS_OK) return true;
    const char* e = sd_get_last_error();
    g_error = std::string(what) + ": " + (e && *e ? e : "invalid setting");
    return false;
}

void free_ctx_locked() {
    std::lock_guard<std::mutex> guard(g_ctx_lock);
    if (g_ctx) sd_ctx_free(g_ctx);
    g_ctx = nullptr;
    g_ctx_key.clear();
}

bool ensure_ctx(const std::string& model, const std::string& vae, const std::string& taesd,
                const std::string& wtype, int threads) {
    std::string key = model + "|" + vae + "|" + taesd + "|" + wtype + "|" + std::to_string(threads);
    if (g_ctx && key == g_ctx_key) return true;
    free_ctx_locked();
    sd_ctx_opt_t* opt = sd_ctx_opt_create();
    if (!opt) { g_error = "out of memory"; return false; }
    bool ok = set_ok(sd_opt_set_string(opt, "model_path", model.c_str()), "model")
        && set_ok(sd_opt_set_int(opt, "n_threads", threads), "threads")
        && set_ok(sd_opt_set_bool(opt, "enable_mmap", true), "mmap")
        && set_ok(sd_opt_set_bool(opt, "vae_conv_direct", false), "vae");
    // Flash attention: measured on the host CPU, sampling took 83 s instead of 144 s for the same picture.
    // Direct convolution was slower (242 s) and stays off. Not fatal if a build does not offer it.
    if (ok && sd_opt_set_string(opt, "attn_type", "flash") != SD_STATUS_OK)
        GLOG("flash attention not available");
    if (ok && !vae.empty()) ok = set_ok(sd_opt_set_string(opt, "vae_path", vae.c_str()), "vae");
    if (ok && !taesd.empty()) {
        ok = set_ok(sd_opt_set_string(opt, "taesd_path", taesd.c_str()), "preview decoder")
            && set_ok(sd_opt_set_bool(opt, "tae_preview_only", true), "preview decoder");
    }
    if (ok && !wtype.empty()) ok = set_ok(sd_opt_set_string(opt, "wtype", wtype.c_str()), "weight type");
    sd_ctx_t* ctx = nullptr;
    if (ok) ok = set_ok(sd_ctx_create(opt, &ctx), "load");
    sd_opt_free(opt);
    if (!ok) return false;
    if (!set_ok(sd_ctx_set_file_access_callback(ctx, file_access, nullptr), "file policy")) { sd_ctx_free(ctx); return false; }
    std::lock_guard<std::mutex> guard(g_ctx_lock);
    g_ctx = ctx;
    g_ctx_key = key;
    return true;
}

void throw_engine(JNIEnv* env, const std::string& message) {
    jclass cls = env->FindClass("java/lang/IllegalStateException");
    if (cls) env->ThrowNew(cls, message.substr(0, 400).c_str());
}
}  // namespace

extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void*) {
    g_vm = vm;
    sd_set_log_callback(log_cb, nullptr, false);
    return JNI_VERSION_1_6;
}

extern "C" JNIEXPORT void JNICALL
Java_org_genesis_preview_ImageEngine_nativeSetRoot(JNIEnv* env, jclass, jstring root) {
    std::lock_guard<std::mutex> guard(g_lock);
    std::string r = str(env, root);
    while (r.size() > 1 && r.back() == '/') r.pop_back();
    g_root = r;
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_org_genesis_preview_ImageEngine_nativeGenerate(
        JNIEnv* env, jclass, jstring jmodel, jstring jvae, jstring jtaesd, jstring jwtype,
        jobjectArray jloras, jfloatArray jstrengths, jstring jprompt, jstring jnegative,
        jint width, jint height, jint steps, jfloat cfg, jlong seed, jstring jmethod, jstring jscheduler,
        jbyteArray jinit, jint init_w, jint init_h, jfloat strength, jint threads,
        jboolean vae_tiling, jstring jhires_model, jint hires_w, jint hires_h, jint hires_steps, jfloat hires_strength,
        jobject jcallback, jintArray jout_size) {
    std::lock_guard<std::mutex> guard(g_lock);
    g_error.clear();
    g_cancel = false;
    std::string model = str(env, jmodel), vae = str(env, jvae), taesd = str(env, jtaesd), wtype = str(env, jwtype);
    for (const std::string* p : {&model, &vae, &taesd}) {
        if (!p->empty() && !below_root(p->c_str())) { throw_engine(env, "Model file outside the GENESIS model folder."); return nullptr; }
    }
    if (width < 64 || height < 64 || width > 2048 || height > 2048 || width % 8 || height % 8) { throw_engine(env, "Unsupported picture size."); return nullptr; }
    if (steps < 1 || steps > 150 || threads < 1 || threads > 16) { throw_engine(env, "Unsupported steps or threads."); return nullptr; }
    if (!ensure_ctx(model, vae, taesd, wtype, threads)) { throw_engine(env, g_error); return nullptr; }

    sd_img_gen_opt_t* opt = sd_img_gen_opt_create();
    if (!opt) { throw_engine(env, "out of memory"); return nullptr; }
    std::string prompt = str(env, jprompt), negative = str(env, jnegative);
    std::string method = str(env, jmethod), scheduler = str(env, jscheduler);
    bool ok = set_ok(sd_opt_set_string(opt, "prompt", prompt.c_str()), "prompt")
        && set_ok(sd_opt_set_string(opt, "negative_prompt", negative.c_str()), "negative prompt")
        && set_ok(sd_opt_set_int(opt, "width", width), "width")
        && set_ok(sd_opt_set_int(opt, "height", height), "height")
        && set_ok(sd_opt_set_int(opt, "seed", seed), "seed")
        && set_ok(sd_opt_set_int(opt, "sample.steps", steps), "steps")
        && set_ok(sd_opt_set_float(opt, "sample.guidance.txt_cfg", cfg), "guidance");
    if (ok && !method.empty()) ok = set_ok(sd_opt_set_string(opt, "sample.method", method.c_str()), "sampler");
    if (ok && !scheduler.empty()) ok = set_ok(sd_opt_set_string(opt, "sample.scheduler", scheduler.c_str()), "scheduler");
    // Tiled VAE: decodes the picture in overlapping tiles, so large pictures need far less memory.
    // 512-pixel tiles with 25 % overlap: about half the work of the default (256 px, 50 %), memory still bounded.
    if (ok && vae_tiling)
        ok = set_ok(sd_opt_set_bool(opt, "vae_tiling.enabled", true), "tiled decoding")
            && set_ok(sd_opt_set_int(opt, "vae_tiling.tile_size_w", 512), "tiled decoding")
            && set_ok(sd_opt_set_int(opt, "vae_tiling.tile_size_h", 512), "tiled decoding")
            && set_ok(sd_opt_set_float(opt, "vae_tiling.target_overlap", 0.25), "tiled decoding");
    // High resolution in two stages (research: generate at the model's native size, then upscale and refine;
    // generating directly at high resolution needs more memory and repeats or distorts subjects).
    // The base picture is enlarged (ESRGAN model, or Lanczos when no model is given) and a short img2img pass adds detail.
    if (ok && hires_w > 0 && hires_h > 0) {
        std::string hires_model = str(env, jhires_model);
        if (hires_w > 2048 || hires_h > 2048 || hires_w % 8 || hires_h % 8 || hires_w < width || hires_h < height
            || hires_steps < 1 || hires_steps > 50 || !(hires_strength > 0.f && hires_strength <= 1.f)) {
            g_error = "Unsupported high-resolution setting."; ok = false;
        } else if (!hires_model.empty() && !below_root(hires_model.c_str())) {
            g_error = "Upscaler outside the GENESIS model folder."; ok = false;
        } else {
            ok = set_ok(sd_opt_set_bool(opt, "hires.enabled", true), "high resolution")
                && set_ok(sd_opt_set_string(opt, "hires.upscaler", hires_model.empty() ? "lanczos" : "model"), "high resolution")
                && (hires_model.empty() || set_ok(sd_opt_set_string(opt, "hires.model_path", hires_model.c_str()), "high resolution"))
                && set_ok(sd_opt_set_int(opt, "hires.target_width", hires_w), "high resolution")
                && set_ok(sd_opt_set_int(opt, "hires.target_height", hires_h), "high resolution")
                && set_ok(sd_opt_set_int(opt, "hires.steps", hires_steps), "high resolution")
                && set_ok(sd_opt_set_float(opt, "hires.denoising_strength", hires_strength), "high resolution");
        }
    }

    // LoRAs (for example the LCM speed-up) are generation options; the model stays loaded.
    std::vector<std::string> lora_paths;
    std::vector<sd_lora_t> loras;
    jsize lora_count = jloras ? env->GetArrayLength(jloras) : 0;
    std::vector<float> strengths(lora_count, 1.0f);
    if (jstrengths && env->GetArrayLength(jstrengths) == lora_count && lora_count > 0)
        env->GetFloatArrayRegion(jstrengths, 0, lora_count, strengths.data());
    for (jsize i = 0; ok && i < lora_count; i++) {
        auto js = static_cast<jstring>(env->GetObjectArrayElement(jloras, i));
        lora_paths.push_back(str(env, js));
        env->DeleteLocalRef(js);
        if (!below_root(lora_paths.back().c_str())) { g_error = "LoRA outside the GENESIS model folder."; ok = false; }
    }
    for (jsize i = 0; ok && i < lora_count; i++) loras.push_back(sd_lora_t{false, strengths[i], lora_paths[i].c_str()});
    if (ok && !loras.empty()) ok = set_ok(sd_opt_set_loras(opt, "loras", loras.data(), loras.size()), "LoRA");

    sd_tensor_t* init = nullptr;
    if (ok && jinit) {
        jsize n = env->GetArrayLength(jinit);
        if (init_w < 64 || init_h < 64 || init_w > 4096 || init_h > 4096 || n != init_w * init_h * 3) { g_error = "Invalid source picture."; ok = false; }
        else {
            std::vector<uint8_t> px(n);
            env->GetByteArrayRegion(jinit, 0, n, reinterpret_cast<jbyte*>(px.data()));
            int64_t shape[3] = {3, init_w, init_h};
            init = sd_tensor_create(SD_TENSOR_U8, 3, shape, px.data(), px.size());
            ok = init && set_ok(sd_opt_set_tensor(opt, "init_image", init), "source picture")
                && set_ok(sd_opt_set_float(opt, "strength", strength), "strength");
        }
    }

    Callback cb{env, jcallback, nullptr, nullptr};
    if (ok && jcallback) {
        jclass cls = env->GetObjectClass(jcallback);
        cb.step = env->GetMethodID(cls, "step", "(Ljava/lang/String;JJF)V");
        cb.preview = env->GetMethodID(cls, "preview", "([BII)V");
        if (env->ExceptionCheck()) { env->ExceptionClear(); cb.preview = nullptr; }
        env->DeleteLocalRef(cls);
        if (cb.step) {
            sd_progress_options_t popt{};
            popt.console_progress = false;
            popt.preview.mode = (!taesd.empty() && cb.preview) ? "tae" : "none";
            popt.preview.interval = 1;
            popt.preview.denoised = true;
            popt.preview.noisy = false;
            ok = set_ok(sd_ctx_set_progress_callback(g_ctx, progress_cb, &cb, &popt), "progress");
        }
    }

    sd_result_t* result = nullptr;
    sd_status_t status = SD_STATUS_GENERATION_FAILED;
    if (ok && !g_cancel) {
        status = sd_generate_image(g_ctx, opt, &result);
        if (status != SD_STATUS_OK && status != SD_STATUS_CANCELLED) set_ok(status, "generation");
    }
    if (g_ctx) sd_ctx_set_progress_callback(g_ctx, nullptr, nullptr, nullptr);
    sd_opt_free(opt);
    if (init) sd_tensor_free(init);

    jbyteArray out = nullptr;
    if (status == SD_STATUS_CANCELLED || g_cancel) {
        sd_result_free(result);
        sd_cancel_generation(g_ctx, SD_CANCEL_RESET);
        throw_engine(env, "cancelled");
        return nullptr;
    }
    if (status == SD_STATUS_OUT_OF_MEMORY) free_ctx_locked();
    if (status == SD_STATUS_OK && result && sd_result_get_image_count(result) > 0) {
        int w = 0, h = 0;
        out = rgb_array(env, sd_result_get_image(result, 0), &w, &h);
        if (out && jout_size && env->GetArrayLength(jout_size) >= 2) {
            jint wh[2] = {w, h};
            env->SetIntArrayRegion(jout_size, 0, 2, wh);
        }
    }
    sd_result_free(result);
    if (!out) throw_engine(env, g_error.empty() ? "The picture engine returned no image." : g_error);
    return out;
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_org_genesis_preview_ImageEngine_nativeUpscale(
        JNIEnv* env, jclass, jstring jmodel, jbyteArray jrgb, jint w, jint h, jint threads,
        jobject jcallback, jintArray jout_size) {
    std::lock_guard<std::mutex> guard(g_lock);
    g_error.clear();
    g_cancel = false;
    std::string model = str(env, jmodel);
    if (!below_root(model.c_str())) { throw_engine(env, "Upscaler outside the GENESIS model folder."); return nullptr; }
    jsize n = jrgb ? env->GetArrayLength(jrgb) : 0;
    if (w < 16 || h < 16 || w > 2048 || h > 2048 || n != w * h * 3) { throw_engine(env, "Invalid picture."); return nullptr; }
    // Free the generator first: the phone cannot hold both large models at once.
    free_ctx_locked();
    sd_upscaler_opt_t* load = sd_upscaler_opt_create();
    sd_upscaler_t* up = nullptr;
    bool ok = load && set_ok(sd_opt_set_string(load, "model_path", model.c_str()), "upscaler")
        && set_ok(sd_opt_set_int(load, "n_threads", threads), "threads")
        && set_ok(sd_upscaler_create(load, &up), "upscaler load");
    if (load) sd_opt_free(load);
    Callback cb{env, jcallback, nullptr, nullptr};
    if (ok && jcallback) {
        jclass cls = env->GetObjectClass(jcallback);
        cb.step = env->GetMethodID(cls, "step", "(Ljava/lang/String;JJF)V");
        env->DeleteLocalRef(cls);
        if (cb.step) sd_upscaler_set_progress_callback(up, progress_cb, &cb, nullptr);
    }
    std::vector<uint8_t> px(n);
    env->GetByteArrayRegion(jrgb, 0, n, reinterpret_cast<jbyte*>(px.data()));
    int64_t shape[3] = {3, w, h};
    sd_tensor_t* image = ok ? sd_tensor_create(SD_TENSOR_U8, 3, shape, px.data(), px.size()) : nullptr;
    sd_upscale_opt_t* opt = image ? sd_upscale_opt_create() : nullptr;
    sd_result_t* result = nullptr;
    if (opt) ok = set_ok(sd_opt_set_tensor(opt, "image", image), "image") && set_ok(sd_upscale(up, opt, &result), "upscale");
    else ok = false;
    jbyteArray out = nullptr;
    if (ok && result && sd_result_get_image_count(result) > 0) {
        int ow = 0, oh = 0;
        out = rgb_array(env, sd_result_get_image(result, 0), &ow, &oh);
        if (out && jout_size && env->GetArrayLength(jout_size) >= 2) { jint wh[2] = {ow, oh}; env->SetIntArrayRegion(jout_size, 0, 2, wh); }
    }
    sd_result_free(result);
    if (opt) sd_opt_free(opt);
    if (image) sd_tensor_free(image);
    if (up) sd_upscaler_free(up);
    if (!out) throw_engine(env, g_error.empty() ? "The upscaler returned no image." : g_error);
    return out;
}

extern "C" JNIEXPORT void JNICALL
Java_org_genesis_preview_ImageEngine_nativeCancel(JNIEnv*, jclass) {
    g_cancel = true;
    std::lock_guard<std::mutex> guard(g_ctx_lock);
    if (g_ctx) sd_cancel_generation(g_ctx, SD_CANCEL_ALL);
}

extern "C" JNIEXPORT void JNICALL
Java_org_genesis_preview_ImageEngine_nativeRelease(JNIEnv*, jclass) {
    // Waits for a running job to end, then frees the model memory.
    std::lock_guard<std::mutex> guard(g_lock);
    free_ctx_locked();
}

// One-time 8-bit conversion of an SDXL checkpoint (plus its VAE) into a single GGUF file. Measured on the host:
// peak memory while generating fell from 6.8 GB (16-bit file, converted while loading) to about 4.3 GB.
extern "C" JNIEXPORT jboolean JNICALL
Java_org_genesis_preview_ImageEngine_nativeConvert(
        JNIEnv* env, jclass, jstring jmodel, jstring jvae, jstring jout, jint threads) {
    std::lock_guard<std::mutex> guard(g_lock);
    g_error.clear();
    std::string model = str(env, jmodel), vae = str(env, jvae), out = str(env, jout);
    for (const std::string* p : {&model, &vae, &out}) {
        if (p != &vae || !p->empty()) {
            if (!below_root(p->c_str())) { throw_engine(env, "Model file outside the GENESIS model folder."); return JNI_FALSE; }
        }
    }
    free_ctx_locked();  // the converter needs the memory
    bool ok = convert_with_components(model.c_str(), "", "", "", "", vae.c_str(), out.c_str(), SD_TYPE_Q8_0, "",
                                      false, threads, nullptr, 0);
    if (!ok) {
        const char* e = sd_get_last_error();
        throw_engine(env, std::string("Model conversion failed") + (e && *e ? std::string(": ") + e : std::string()));
        return JNI_FALSE;
    }
    return JNI_TRUE;
}
