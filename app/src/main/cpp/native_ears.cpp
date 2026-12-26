// Her ears (Update 78): speech in a piece of sound becomes text, with the time of every word. Three parts work together:
//   Pauses  tells for every 32 ms how likely somebody speaks (Silero VAD 6.2, MIT licence),
//   mtmd    (llama.cpp) listens: the large half of Cohere Transcribe 2 Nano turns up to 30 seconds of sound into steps of 80 ms,
//   Writer  writes: the small other half of the same model puts one word piece after the other.
// llama.cpp can run the writer's half too, but it works the whole piece of sound through again for every single word piece,
// and it does not tell where in the sound a word was heard. Here that work is done once, and the attention gives the times.
// Everything runs on the phone's processor. No sound leaves the phone, and none is written to a file.

#include <jni.h>
#include <ggml.h>
#include <ggml-cpu.h>
#include <gguf.h>
#include <llama.h>
#include <mtmd.h>
#include <mtmd-helper.h>
#include <algorithm>
#include <atomic>
#include <cmath>
#include <cstring>
#include <functional>
#include <initializer_list>
#include <memory>
#include <mutex>
#include <stdexcept>
#include <string>
#include <unordered_map>
#include <vector>
#if defined(__aarch64__) && defined(GENESIS_REQUIRE_DOTPROD)
#include <sys/auxv.h>
#include <asm/hwcap.h>
#endif

namespace {
constexpr int RATE = 16000;
std::atomic<bool> ears_cancelled{false};
std::mutex ears_mutex;
std::once_flag ears_backend;

bool ears_stopped(void *) { return ears_cancelled.load(); }
void need(bool ok, const char *why) { if (!ok) throw std::runtime_error(why); }

/** One file with weights. It is read into the memory completely: the memory card it lies on may be pulled out at any time. */
class Weights {
public:
    explicit Weights(const std::string &path) {
        gguf_init_params how{false, &data};
        head = gguf_init_from_file(path.c_str(), how);
        if (!head || !data) { close(); throw std::runtime_error("The hearing model could not be read. Download it again or free some memory."); }
    }
    ~Weights() { close(); }
    Weights(const Weights &) = delete;
    Weights &operator=(const Weights &) = delete;
    /** A tensor of exactly this shape; another file would otherwise be read as noise. */
    ggml_tensor *get(const std::string &name, std::initializer_list<int64_t> shape) const {
        ggml_tensor *t = ggml_get_tensor(data, name.c_str());
        bool fits = t != nullptr; int i = 0;
        if (fits) { for (int64_t n : shape) fits = fits && t->ne[i++] == n; while (i < GGML_MAX_DIMS) fits = fits && t->ne[i++] == 1; }
        need(fits, "The hearing model does not fit this version. Download it again.");
        return t;
    }
    std::vector<float> floats(const std::string &name, std::initializer_list<int64_t> shape) const {
        const ggml_tensor *t = get(name, shape);
        need(t->type == GGML_TYPE_F32, "The hearing model does not fit this version. Download it again.");
        const float *from = static_cast<const float *>(t->data);
        return std::vector<float>(from, from + ggml_nelements(t));
    }
    int64_t key(const char *name) const { return gguf_find_key(head, name); }
    gguf_context *head = nullptr;
private:
    ggml_context *data = nullptr;
    void close() { if (head) gguf_free(head); if (data) ggml_free(data); head = nullptr; data = nullptr; }
};

/**
 * How likely somebody speaks, one number for every 512 samples (32 ms). A short Fourier step, four small convolutions, one memory
 * cell and one output. It is written out by hand because it is tiny and has to keep its memory from one call to the next.
 * The weights are turned so that the innermost loops run along the outputs; the compiler makes vector code of that.
 */
class Pauses {
public:
    static constexpr int FRAME = 512;
    explicit Pauses(const std::string &path) {
        const Weights file(path);
        wave = turned(file.floats("frontend.stft_basis", {WINDOW, 2 * BINS}), WINDOW, 2 * BINS);
        const int sizes[5] = {BINS, 128, 64, 64, CELL}, steps[4] = {1, 2, 2, 1};
        for (int i = 0; i < 4; ++i) {
            const std::string name = "enc." + std::to_string(i) + ".conv.";
            Conv &c = conv[i]; c.in = sizes[i]; c.out = sizes[i + 1]; c.stride = steps[i];
            c.bias = file.floats(name + "bias", {c.out});
            c.weight = turned(file.floats(name + "weight", {3, c.in, c.out}), 3 * c.in, c.out);
        }
        fresh = turned(file.floats("lstm.weight_ih", {CELL, 4 * CELL}), CELL, 4 * CELL);
        kept = turned(file.floats("lstm.weight_hh", {CELL, 4 * CELL}), CELL, 4 * CELL);
        bias = file.floats("lstm.bias_ih", {4 * CELL});
        const std::vector<float> more = file.floats("lstm.bias_hh", {4 * CELL});
        for (int i = 0; i < 4 * CELL; ++i) bias[i] += more[i];
        head = file.floats("head.weight", {CELL});
        lift = file.floats("head.bias", {1})[0];
        reset();
    }
    /** Forgets what it has heard: another file begins. */
    void reset() { std::fill(std::begin(hidden), std::end(hidden), 0.0f); std::fill(std::begin(cell), std::end(cell), 0.0f); std::fill(std::begin(last), std::end(last), 0.0f); }

    float next(const float *sound) {
        // the last 64 samples of the frame before, the frame, and its own end mirrored
        float x[BEFORE + FRAME + BEFORE];
        std::copy(last, last + BEFORE, x);
        std::copy(sound, sound + FRAME, x + BEFORE);
        for (int i = 0; i < BEFORE; ++i) x[BEFORE + FRAME + i] = x[BEFORE + FRAME - 2 - i];
        std::copy(sound + FRAME - BEFORE, sound + FRAME, last);
        a.assign(static_cast<size_t>(COLUMNS * BINS), 0.0f);
        for (int t = 0; t < COLUMNS; ++t) {
            float both[2 * BINS] = {0};
            for (int i = 0; i < WINDOW; ++i) add(both, &wave[static_cast<size_t>(i * 2 * BINS)], x[t * (WINDOW / 2) + i], 2 * BINS);
            for (int f = 0; f < BINS; ++f) a[static_cast<size_t>(t * BINS + f)] = std::sqrt(both[f] * both[f] + both[BINS + f] * both[BINS + f]);
        }
        int columns = COLUMNS;
        for (const Conv &c : conv) { columns = pass(c, a, columns, b); a.swap(b); }
        // the memory cell: what to let in, what to forget, what is new, what to show
        float g[4 * CELL];
        std::copy(bias.begin(), bias.end(), g);
        for (int i = 0; i < CELL; ++i) { add(g, &fresh[static_cast<size_t>(i * 4 * CELL)], a[static_cast<size_t>(i)], 4 * CELL); add(g, &kept[static_cast<size_t>(i * 4 * CELL)], hidden[i], 4 * CELL); }
        float sum = lift;
        for (int i = 0; i < CELL; ++i) {
            cell[i] = squash(g[CELL + i]) * cell[i] + squash(g[i]) * std::tanh(g[2 * CELL + i]);
            hidden[i] = squash(g[3 * CELL + i]) * std::tanh(cell[i]);
            sum += head[static_cast<size_t>(i)] * std::max(0.0f, hidden[i]);
        }
        return squash(sum);
    }
private:
    static constexpr int BEFORE = 64, WINDOW = 256, BINS = 129, COLUMNS = 4, CELL = 128;
    struct Conv { int in = 0, out = 0, stride = 1; std::vector<float> weight, bias; };
    Conv conv[4];
    std::vector<float> wave, fresh, kept, bias, head, a, b;
    float lift = 0, hidden[CELL], cell[CELL], last[BEFORE];

    static float squash(float v) { return 1.0f / (1.0f + std::exp(-v)); }
    static void add(float *to, const float *from, float times, int n) { for (int i = 0; i < n; ++i) to[i] += times * from[i]; }
    /** One row per input instead of one row per output. */
    static std::vector<float> turned(const std::vector<float> &m, int in, int out) {
        std::vector<float> r(m.size());
        for (int o = 0; o < out; ++o) for (int i = 0; i < in; ++i) r[static_cast<size_t>(i * out + o)] = m[static_cast<size_t>(o * in + i)];
        return r;
    }
    /** A convolution over three neighbouring columns; missing neighbours count as silence. */
    static int pass(const Conv &c, const std::vector<float> &from, int columns, std::vector<float> &to) {
        const int n = (columns + c.stride - 1) / c.stride;
        to.resize(static_cast<size_t>(n * c.out));
        for (int t = 0; t < n; ++t) {
            float *o = &to[static_cast<size_t>(t * c.out)];
            std::copy(c.bias.begin(), c.bias.end(), o);
            for (int k = 0; k < 3; ++k) {
                const int s = t * c.stride + k - 1;
                if (s < 0 || s >= columns) continue;
                for (int i = 0; i < c.in; ++i) {      // the weights were stored as [output][input][neighbour]
                    const float v = from[static_cast<size_t>(s * c.in + i)];
                    if (v != 0.0f) add(o, &c.weight[static_cast<size_t>((i * 3 + k) * c.out)], v, c.out);
                }
            }
            for (int i = 0; i < c.out; ++i) o[i] = std::max(0.0f, o[i]);
        }
        return n;
    }
};

/** The writing half of Cohere Transcribe 2: four layers that look back at their own words and at the sound. */
class Writer {
public:
    /** 80 ms: this long is one step of the listening half. */
    static constexpr int STEP_MS = 80;
    Writer(const std::string &path, int threads_) : file(path), threads(threads_), arena(ARENA), pool(nullptr, ggml_threadpool_free), work(nullptr, ggml_free) {
        embed = file.get("token_embd.weight", {WIDTH, VOCABULARY});
        last = file.get("output_norm.weight", {WIDTH});
        for (int i = 0; i < LAYERS; ++i) {
            const std::string own = "blk." + std::to_string(i) + ".", cross = "dec." + own + "cross_attn_";
            Layer &l = layer[i];
            l.norm = file.get(own + "attn_norm.weight", {WIDTH}); l.q = file.get(own + "attn_q.weight", {WIDTH, WIDTH}); l.k = file.get(own + "attn_k.weight", {WIDTH, WIDTH / 2});
            l.v = file.get(own + "attn_v.weight", {WIDTH, WIDTH / 2}); l.o = file.get(own + "attn_output.weight", {WIDTH, WIDTH});
            l.qn = file.get(own + "attn_q_norm.weight", {DEEP}); l.kn = file.get(own + "attn_k_norm.weight", {DEEP});
            l.xnorm = file.get(cross + "norm.weight", {WIDTH}); l.xq = file.get(cross + "q.weight", {WIDTH, WIDTH}); l.xk = file.get(cross + "k.weight", {WIDTH, WIDTH});
            l.xv = file.get(cross + "v.weight", {WIDTH, WIDTH}); l.xo = file.get(cross + "o.weight", {WIDTH, WIDTH});
            l.xqn = file.get(cross + "q_norm.weight", {DEEP}); l.xkn = file.get(cross + "k_norm.weight", {DEEP});
            l.fnorm = file.get(own + "ffn_norm.weight", {WIDTH}); l.gate = file.get(own + "ffn_gate.weight", {WIDTH, 3 * WIDTH}); l.up = file.get(own + "ffn_up.weight", {WIDTH, 3 * WIDTH});
            l.down = file.get(own + "ffn_down.weight", {3 * WIDTH, WIDTH});
            l.keys.resize(static_cast<size_t>(DEEP * PAIRS * MOST)); l.values.resize(l.keys.size());
        }
        const int64_t names = file.key("tokenizer.ggml.tokens"), start = file.key("cohere_asr_v2.decoder_start_token_id"), eps = file.key("cohere_asr_v2.attention.layer_norm_rms_epsilon");
        need(names >= 0 && start >= 0 && eps >= 0 && gguf_get_arr_n(file.head, names) == static_cast<size_t>(VOCABULARY), "The hearing model does not fit this version. Download it again.");
        for (int i = 0; i < VOCABULARY; ++i) { pieces.emplace_back(gguf_get_arr_str(file.head, names, static_cast<size_t>(i))); if (pieces.back().rfind("<|", 0) == 0) sign[pieces.back()] = i; }
        begin = static_cast<int>(gguf_get_val_u32(file.head, start)); tiny = gguf_get_val_f32(file.head, eps);
        need(sign.count("<|endoftext|>") == 1, "The hearing model does not fit this version. Download it again.");
        finish = sign["<|endoftext|>"];
        for (int i = 0; i < VOCABULARY; ++i) if (pieces[static_cast<size_t>(i)] == "," || pieces[static_cast<size_t>(i)] == "." || pieces[static_cast<size_t>(i)] == "?" || pieces[static_cast<size_t>(i)] == "!") marks.push_back(i);
        ggml_init_params room{arena.size(), arena.data(), false};
        work.reset(ggml_init(room));
        need(bool(work), "Not enough memory for the hearing model.");
        ggml_threadpool_params how = ggml_threadpool_params_default(threads);
        pool.reset(ggml_threadpool_new(&how));
        need(bool(pool), "Not enough memory for the hearing model.");
    }

    /** Takes in what the listening half has understood: the part of the attention that stays the same for the whole piece. */
    void listen(const float *steps, int count) {
        need(count > 0 && count <= FRAMES, "The piece of sound is too long.");
        frames = count; used = 0;
        for (Layer &l : layer) {
            ggml_reset(work.get());
            ggml_context *c = work.get();
            ggml_tensor *in = ggml_new_tensor_2d(c, GGML_TYPE_F32, WIDTH, count);
            std::memcpy(in->data, steps, ggml_nbytes(in));
            ggml_tensor *k = ggml_cont(c, ggml_permute(c, normed(heads(ggml_mul_mat(c, l.xk, in), HEADS), l.xkn), 0, 2, 1, 3));
            ggml_tensor *v = ggml_cont(c, ggml_permute(c, heads(ggml_mul_mat(c, l.xv, in), HEADS), 1, 2, 0, 3));
            ggml_cgraph *g = ggml_new_graph(c);
            ggml_build_forward_expand(g, k); ggml_build_forward_expand(g, v);
            run(g);
            const float *kd = static_cast<const float *>(k->data), *vd = static_cast<const float *>(v->data);
            l.heardKeys.assign(kd, kd + ggml_nelements(k)); l.heardValues.assign(vd, vd + ggml_nelements(v));
        }
    }

    /** Goes back to where only so many pieces were written; what stood behind is forgotten. */
    void back(int count) { used = std::min(used, count); }

    /** Goes on by these word pieces and tells how likely each piece of the vocabulary comes next. */
    const float *next(const int32_t *ids, int n) {
        need(used + n <= MOST, "The piece of sound has too many words.");
        ggml_reset(work.get());
        ggml_context *c = work.get();
        ggml_cgraph *g = ggml_new_graph(c);
        ggml_tensor *in = ggml_new_tensor_1d(c, GGML_TYPE_I32, n), *place = ggml_new_tensor_1d(c, GGML_TYPE_I32, n);
        for (int i = 0; i < n; ++i) { static_cast<int32_t *>(in->data)[i] = ids[i]; static_cast<int32_t *>(place->data)[i] = used + i; }
        const int all = used + n;
        ggml_tensor *before = nullptr;      // a word piece must not look at the ones behind it
        if (n > 1) {
            before = ggml_new_tensor_2d(c, GGML_TYPE_F32, all, n);
            for (int i = 0; i < n; ++i) for (int j = 0; j < all; ++j) static_cast<float *>(before->data)[i * all + j] = j <= used + i ? 0.0f : -INFINITY;
        }
        const float scale = 1.0f / std::sqrt(static_cast<float>(DEEP));
        ggml_tensor *x = ggml_get_rows(c, embed, in), *looks[LAYERS];
        for (int i = 0; i < LAYERS; ++i) {
            Layer &l = layer[i];
            // back at its own words
            ggml_tensor *a = normed(x, l.norm);
            ggml_tensor *q = turn(normed(heads(ggml_mul_mat(c, l.q, a), HEADS), l.qn), place);
            ggml_tensor *k = turn(normed(heads(ggml_mul_mat(c, l.k, a), PAIRS), l.kn), place);
            ggml_tensor *v = ggml_permute(c, heads(ggml_mul_mat(c, l.v, a), PAIRS), 1, 2, 0, 3);
            ggml_tensor *keys = kept(l.keys, DEEP, PAIRS, MOST), *values = kept(l.values, MOST, DEEP, PAIRS);
            ggml_build_forward_expand(g, ggml_cpy(c, k, ggml_view_3d(c, keys, DEEP, PAIRS, n, keys->nb[1], keys->nb[2], static_cast<size_t>(used) * keys->nb[2])));
            ggml_build_forward_expand(g, ggml_cpy(c, v, ggml_view_3d(c, values, n, DEEP, PAIRS, values->nb[1], values->nb[2], static_cast<size_t>(used) * values->nb[0])));
            ggml_tensor *w = ggml_mul_mat(c, ggml_permute(c, ggml_view_3d(c, keys, DEEP, PAIRS, all, keys->nb[1], keys->nb[2], 0), 0, 2, 1, 3), ggml_permute(c, q, 0, 2, 1, 3));
            w = ggml_soft_max_ext(c, w, before, scale, 0.0f);
            x = ggml_add(c, ggml_mul_mat(c, l.o, joined(ggml_mul_mat(c, ggml_view_3d(c, values, all, DEEP, PAIRS, values->nb[1], values->nb[2], 0), w), n)), x);
            // at the sound
            q = ggml_permute(c, normed(heads(ggml_mul_mat(c, l.xq, normed(x, l.xnorm)), HEADS), l.xqn), 0, 2, 1, 3);
            looks[i] = w = ggml_soft_max_ext(c, ggml_mul_mat(c, kept(l.heardKeys, DEEP, frames, HEADS), q), nullptr, scale, 0.0f);
            x = ggml_add(c, ggml_mul_mat(c, l.xo, joined(ggml_mul_mat(c, kept(l.heardValues, frames, DEEP, HEADS), w), n)), x);
            // and thinks about it
            a = normed(x, l.fnorm);
            x = ggml_add(c, ggml_mul_mat(c, l.down, ggml_mul(c, ggml_silu(c, ggml_mul_mat(c, l.gate, a)), ggml_mul_mat(c, l.up, a))), x);
        }
        x = ggml_view_2d(c, x, WIDTH, 1, x->nb[1], static_cast<size_t>(n - 1) * x->nb[1]);
        ggml_tensor *out = ggml_mul_mat(c, embed, normed(x, last));
        ggml_build_forward_expand(g, out);
        run(g);
        used = all;
        // where each head looked while the next piece was chosen
        look.resize(static_cast<size_t>(LAYERS * HEADS * frames));
        for (int i = 0; i < LAYERS; ++i) for (int h = 0; h < HEADS; ++h)
            std::memcpy(&look[static_cast<size_t>((i * HEADS + h) * frames)], static_cast<const char *>(looks[i]->data) + static_cast<size_t>(h) * looks[i]->nb[2] + static_cast<size_t>(n - 1) * looks[i]->nb[1], static_cast<size_t>(frames) * sizeof(float));
        return static_cast<const float *>(out->data);
    }

    static constexpr int WIDTH = 1024, HEADS = 8, PAIRS = 4, DEEP = 128, LAYERS = 4, VOCABULARY = 16384;
    /** Most word pieces for one piece of sound, and most steps of sound (a little more than 30 seconds). */
    static constexpr int MOST = 448, FRAMES = 440;
    std::unordered_map<std::string, int> sign;
    std::vector<std::string> pieces;
    /** The numbers of comma, full stop, question mark and exclamation mark. */
    std::vector<int> marks;
    /** [layer × head][step]: the attention to the sound at the last call of next(). */
    std::vector<float> look;
    int begin = 0, finish = 0, frames = 0, used = 0;

private:
    static constexpr size_t ARENA = 24u * 1024 * 1024;
    struct Layer {
        ggml_tensor *norm, *q, *k, *v, *o, *qn, *kn, *xnorm, *xq, *xk, *xv, *xo, *xqn, *xkn, *fnorm, *gate, *up, *down;
        std::vector<float> keys, values, heardKeys, heardValues;
    };
    Weights file;
    int threads;
    float tiny = 0;
    std::vector<uint8_t> arena, desk;
    std::unique_ptr<ggml_threadpool, decltype(&ggml_threadpool_free)> pool;
    std::unique_ptr<ggml_context, decltype(&ggml_free)> work;
    Layer layer[LAYERS];
    ggml_tensor *embed = nullptr, *last = nullptr;

    ggml_tensor *normed(ggml_tensor *x, ggml_tensor *by) { return ggml_mul(work.get(), ggml_rms_norm(work.get(), x, tiny), by); }
    ggml_tensor *heads(ggml_tensor *x, int n) { return ggml_reshape_3d(work.get(), x, DEEP, n, x->ne[1]); }
    ggml_tensor *turn(ggml_tensor *x, ggml_tensor *place) { return ggml_rope_ext(work.get(), x, place, nullptr, DEEP, GGML_ROPE_TYPE_NEOX, 0, 10000.0f, 1.0f, 0.0f, 1.0f, 0.0f, 0.0f); }
    ggml_tensor *joined(ggml_tensor *x, int n) { return ggml_cont_2d(work.get(), ggml_permute(work.get(), x, 0, 2, 1, 3), WIDTH, n); }
    /** Memory that outlives the single step, seen as a tensor. */
    ggml_tensor *kept(std::vector<float> &memory, int64_t a, int64_t b, int64_t c) {
        ggml_set_no_alloc(work.get(), true);
        ggml_tensor *t = ggml_new_tensor_3d(work.get(), GGML_TYPE_F32, a, b, c);
        ggml_set_no_alloc(work.get(), false);
        t->data = memory.data();
        return t;
    }
    void run(ggml_cgraph *g) {
        ggml_cplan plan = ggml_graph_plan(g, threads, pool.get());
        if (desk.size() < plan.work_size) desk.resize(plan.work_size);
        plan.work_data = desk.data(); plan.abort_callback = ears_stopped;
        const ggml_status how = ggml_graph_compute(g, &plan);
        need(!ears_cancelled.load(), "Cancelled.");
        need(how == GGML_STATUS_SUCCESS, "The hearing model could not work on this piece.");
    }
};
}

/** 0..1000 of the piece of sound that is being worked on. */
using EarsNotify = std::function<void(int)>;

namespace {
struct Ears {
    std::unique_ptr<mtmd_context, decltype(&mtmd_free)> sound{nullptr, mtmd_free};
    std::unique_ptr<Writer> writer;
    const EarsNotify *notify = nullptr;
};
std::unique_ptr<Ears> ears;
std::unique_ptr<Pauses> ears_pauses;
std::mutex pauses_mutex;

/** Called after every layer of the listening half: says how far it is and may stop it. Listening is by far the longer part of the work. */
bool ears_layer(ggml_tensor *t, bool ask, void *) {
    const bool layer = std::strncmp(t->name, "layer_out-", 10) == 0;
    if (ask) return layer;
    if (layer && ears && ears->notify && *ears->notify) (*ears->notify)(std::min(24, std::atoi(t->name + 10) + 1) * 35);
    return !ears_cancelled.load();
}

/** "<|verbatim|><|de|>" as the numbers of the control signs. */
std::vector<int32_t> ears_task(const Writer &writer, const std::string &task) {
    std::vector<int32_t> ids{writer.begin};
    const std::string all = "<|startofcontext|><|startoftranscript|><|pnc|>" + task;
    for (size_t at = 0; at < all.size();) {
        const size_t end = all.find("|>", at);
        const auto sign = end == std::string::npos ? writer.sign.end() : writer.sign.find(all.substr(at, end + 2 - at));
        need(sign != writer.sign.end(), "This way of writing down speech is unknown.");
        ids.push_back(sign->second); at = end + 2;
    }
    return ids;
}

/** How many word pieces at the end only repeat what stands before them; 0 when nothing goes round in circles. */
int ears_circle(const std::vector<int> &ids) {
    const int n = static_cast<int>(ids.size());
    for (int p = 1; p <= 24; ++p) {
        const int times = p < 3 ? 6 : 4;      // "no, no, no, no" is speech, the sixth time it is not
        if (n < p * times) break;
        bool same = true;
        for (int i = n - 1; same && i >= n - p * (times - 1); --i) same = ids[static_cast<size_t>(i)] == ids[static_cast<size_t>(i - p)];
        if (same) return p * (times - 1);
    }
    return 0;
}

/**
 * Where in the sound every word piece begins. The rows of the table are the word pieces (and the end), the columns the steps of the sound,
 * and each number tells how much the writer looked there. The best way through the table never goes back, because speech does not either.
 */
std::vector<int> ears_places(const std::vector<float> &table, int rows, int steps) {
    const size_t wide = static_cast<size_t>(steps);
    std::vector<float> best(static_cast<size_t>(rows) * wide, -INFINITY);
    std::vector<uint8_t> came(best.size(), 0);      // 1 = from the step before, 2 = from the piece before, 3 = both at once
    for (int r = 0; r < rows; ++r) for (int s = 0; s < steps; ++s) {
        const size_t i = static_cast<size_t>(r) * wide + static_cast<size_t>(s);
        float from = r == 0 && s == 0 ? 0.0f : -INFINITY;
        if (s > 0 && best[i - 1] > from) { from = best[i - 1]; came[i] = 1; }
        if (r > 0 && best[i - wide] > from) { from = best[i - wide]; came[i] = 2; }
        if (r > 0 && s > 0 && best[i - wide - 1] >= from) { from = best[i - wide - 1]; came[i] = 3; }
        best[i] = from + table[i];
    }
    std::vector<int> begin(static_cast<size_t>(rows), 0);
    for (int r = rows - 1, s = steps - 1; r >= 0 && s >= 0;) {
        begin[static_cast<size_t>(r)] = s;
        const uint8_t how = came[static_cast<size_t>(r) * wide + static_cast<size_t>(s)];
        if (how == 0) break;
        if (how != 2) --s;
        if (how != 1) --r;
    }
    return begin;
}

/**
 * The heads of the writer that look at the word they are about to write: {layer, head}, and how many steps late they see the first word behind a sign.
 * Chosen with 138 known borders between two sentences in 56 recordings; that is little, and other recordings would have led to other heads. So the
 * places stay rough, in English more than in German, and EarsRules.placed() puts the words beside every pause right.
 */
constexpr int FOLLOW[][2] = {{2, 2}, {3, 1}, {1, 5}}, BEHIND = 3;

/** How far a comma or a full stop may lie behind the likeliest word piece to be written all the same, when a whole piece has none (see genesis_ears_hear). Between two sentences it was 0 to 6, elsewhere mostly 10 to 30. */
constexpr float REACH = -6.5f;

/** Adds the row of the next word piece to the table for ears_places(). */
void ears_look(const Writer &w, std::vector<float> &table) {
    const size_t at = table.size(), steps = static_cast<size_t>(w.frames);
    table.resize(at + steps, 0.0f);
    for (const auto &h : FOLLOW) {
        const float *look = &w.look[static_cast<size_t>(h[0] * Writer::HEADS + h[1]) * steps];
        for (size_t i = 0; i < steps; ++i) table[at + i] += std::log(look[i] + 1e-3f);
    }
}

/** True for a character of a script that is written without blanks (Chinese, Japanese): there every character counts as a word. */
bool ears_wide(const std::string &s) { return s.size() >= 3 && static_cast<unsigned char>(s[0]) >= 0xE3 && static_cast<unsigned char>(s[0]) <= 0xE9; }

/** Puts the word pieces together to words, each with its place in milliseconds and how sure the writer was of its weakest piece. */
std::string ears_words(const Writer &w, const std::vector<int> &ids, const std::vector<float> &sure, const std::vector<int> &begin) {
    struct Part { int from; float sure; std::string text; };
    std::vector<Part> words;
    for (size_t i = 0; i < ids.size(); ++i) {
        std::string piece = w.pieces[static_cast<size_t>(ids[i])];
        if (piece.rfind("<|", 0) == 0 || piece == "<unk>" || piece == "<pad>") continue;     // a control sign
        if (piece.size() == 6 && piece.rfind("<0x", 0) == 0) piece.assign(1, static_cast<char>(std::stoi(piece.substr(3, 2), nullptr, 16)));      // a single byte of a rare character
        for (size_t at; (at = piece.find("\xE2\x96\x81")) != std::string::npos;) piece.replace(at, 3, " ");
        for (char &c : piece) if (static_cast<unsigned char>(c) < 32) c = ' ';
        if (words.empty() || piece[0] == ' ' || ears_wide(piece) || ears_wide(words.back().text)) {
            const bool late = i > 0 && std::find(w.marks.begin(), w.marks.end(), ids[i - 1]) != w.marks.end();
            words.push_back({words.empty() ? begin[i] : std::max(words.back().from + 1, begin[i] - (late ? BEHIND : 0)), sure[i], piece});
        } else { words.back().text += piece; words.back().sure = std::min(words.back().sure, sure[i]); }
    }
    std::string out;
    for (size_t i = 0; i < words.size(); ++i) {
        const int to = i + 1 < words.size() ? words[i + 1].from : begin[ids.size()];
        out += std::to_string(words[i].from * Writer::STEP_MS) + "\t" + std::to_string(std::max(to, words[i].from + 1) * Writer::STEP_MS) + "\t" + std::to_string(static_cast<int>(words[i].sure * 100.0f + 0.5f)) + "\t" + words[i].text + "\n";
    }
    return out;
}
}

/** Loads the pause finder: small, so it is ready at once and may stay. */
void genesis_ears_pauses(const std::string &path) {
    std::lock_guard<std::mutex> lock(pauses_mutex);
    ears_pauses = std::make_unique<Pauses>(path);
}

/** One number for every 512 samples: how likely somebody speaks there. */
std::vector<float> genesis_ears_speech(const float *sound, size_t count, bool fresh) {
    std::lock_guard<std::mutex> lock(pauses_mutex);
    need(bool(ears_pauses), "The hearing model is not loaded.");
    if (fresh) ears_pauses->reset();
    std::vector<float> out;
    for (size_t i = 0; i + Pauses::FRAME <= count; i += Pauses::FRAME) out.push_back(ears_pauses->next(sound + i));
    return out;
}

void genesis_ears_release() {
    std::lock_guard<std::mutex> lock(ears_mutex);
    ears.reset();
}

/** Loads both halves of the hearing model. */
void genesis_ears_load(const std::string &text, const std::string &sound, int threads) {
    std::lock_guard<std::mutex> lock(ears_mutex);
    ears.reset();
#if defined(__aarch64__) && defined(GENESIS_REQUIRE_DOTPROD)
    need((getauxval(AT_HWCAP) & HWCAP_ASIMDDP) != 0, "This phone's processor is older than the engine requires (it needs ARM dot-product instructions, 2018 or newer).");
#endif
    std::call_once(ears_backend, [] { llama_backend_init(); });
    // The messages of the libraries would name files of the owner in the phone's log.
    llama_log_set([](enum ggml_log_level, const char *, void *) {}, nullptr);
    mtmd_helper_log_set([](enum ggml_log_level, const char *, void *) {}, nullptr);
    auto fresh = std::make_unique<Ears>();
    fresh->writer = std::make_unique<Writer>(text, threads);
    mtmd_context_params p = mtmd_context_params_default();
    p.use_gpu = false; p.print_timings = false; p.warmup = false; p.n_threads = threads; p.cb_eval = ears_layer;
    fresh->sound.reset(mtmd_init_from_file(sound.c_str(), nullptr, p));
    need(bool(fresh->sound) && mtmd_support_audio(fresh->sound.get()), "The hearing model could not be read. Download it again or free some memory.");
    ears = std::move(fresh);
}

/**
 * What is said in a piece of sound of at most 30 seconds (16,000 samples a second, one channel).
 * One row for every word: begin, end (milliseconds), how sure (0..100), text; parted by tabs.
 */
std::string genesis_ears_hear(const float *sound, size_t count, const std::string &task, const EarsNotify &notify) {
    std::lock_guard<std::mutex> lock(ears_mutex);
    need(bool(ears), "The hearing model is not loaded.");
    need(count <= static_cast<size_t>(RATE) * 30, "The piece of sound is too long.");
    if (count < static_cast<size_t>(RATE) / 10) return {};
    struct Tell { const EarsNotify *&place; Tell(const EarsNotify *&p, const EarsNotify *n) : place(p) { p = n; } ~Tell() { place = nullptr; } } tell(ears->notify, &notify);
    Writer &w = *ears->writer;
    const std::vector<int32_t> say = ears_task(w, task);

    std::unique_ptr<mtmd_bitmap, decltype(&mtmd_bitmap_free)> bitmap(mtmd_bitmap_init_from_audio(count, sound), mtmd_bitmap_free);
    std::unique_ptr<mtmd_input_chunks, decltype(&mtmd_input_chunks_free)> chunks(mtmd_input_chunks_init(), mtmd_input_chunks_free);
    need(bool(bitmap) && bool(chunks), "Not enough memory for the hearing model.");
    const mtmd_input_part part{nullptr, bitmap.get()};
    const mtmd_input_part *parts[1] = {&part};
    need(mtmd_tokenize_from_parts(ears->sound.get(), chunks.get(), parts, 1, false) == 0 && mtmd_input_chunks_size(chunks.get()) == 1, "The hearing model could not work on this piece.");
    const mtmd_input_chunk *chunk = mtmd_input_chunks_get(chunks.get(), 0);
    const int32_t listened = mtmd_encode_chunk(ears->sound.get(), chunk);
    need(!ears_cancelled.load(), "Cancelled.");
    const int steps = static_cast<int>(mtmd_input_chunk_get_n_tokens(chunk));
    need(listened == 0 && steps > 0, "The hearing model could not work on this piece.");
    w.listen(mtmd_get_output_embd(ears->sound.get()), steps);

    // Nobody says more than about seven words a second; a piece that would need more goes round in circles.
    const int most = std::min(Writer::MOST - static_cast<int>(say.size()) - 1, 24 + steps * 5 / 4);
    const float *next = w.next(say.data(), static_cast<int>(say.size()));
    std::vector<int> ids; std::vector<float> sure, table;
    int words = 0, place = -1, mark = 0; float near = REACH; bool marked = false, back = false;
    while (true) {
        int id = static_cast<int>(std::max_element(next, next + Writer::VOCABULARY) - next);
        const bool over = id == w.finish || static_cast<int>(ids.size()) >= most;
        if (over && !marked && !back && words >= 10 && place >= 0) {
            // Now and then the model writes a whole piece without a single comma or full stop. Then it goes back to where one was likeliest and writes on from there.
            back = true; id = mark; ids.resize(static_cast<size_t>(place)); sure.resize(ids.size()); w.back(static_cast<int>(say.size()) + place);
            table.resize((ids.size() + 1) * static_cast<size_t>(steps)); sure.push_back(1.0f);
        } else {
            if (!marked && words > 1 && !over) for (const int m : w.marks) if (next[m] - next[id] > near) { near = next[m] - next[id]; place = static_cast<int>(ids.size()); mark = m; }
            ears_look(w, table);
            if (over) break;
            double all = 0; for (int i = 0; i < Writer::VOCABULARY; ++i) all += std::exp(static_cast<double>(next[i] - next[id]));
            sure.push_back(static_cast<float>(1.0 / all));
        }
        ids.push_back(id);
        marked = marked || std::find(w.marks.begin(), w.marks.end(), id) != w.marks.end();
        words += w.pieces[static_cast<size_t>(id)].rfind("\xE2\x96\x81", 0) == 0;
        const int32_t one = id; next = w.next(&one, 1);
        if (const int again = ears_circle(ids)) { ids.resize(ids.size() - static_cast<size_t>(again)); sure.resize(ids.size()); break; }
        if (notify) notify(840 + std::min(150, static_cast<int>(ids.size()) * 150 / most));
    }
    table.resize((ids.size() + 1) * static_cast<size_t>(steps));      // rows of a circle that was cut off
    return ears_words(w, ids, sure, ears_places(table, static_cast<int>(ids.size()) + 1, steps));
}

void genesis_ears_cancel(bool on) { ears_cancelled.store(on); }

namespace {
std::string bytes(JNIEnv *env, jbyteArray value) {
    if (!value) return {};
    const jsize n = env->GetArrayLength(value);
    std::string out(static_cast<size_t>(n), '\0');
    if (n > 0) env->GetByteArrayRegion(value, 0, n, reinterpret_cast<jbyte *>(&out[0]));
    return out;
}
std::vector<float> samples(JNIEnv *env, jshortArray value, jint count) {
    need(value != nullptr && count >= 0 && count <= env->GetArrayLength(value), "The sound data does not match its size.");
    std::vector<jshort> in(static_cast<size_t>(count));
    if (count > 0) env->GetShortArrayRegion(value, 0, count, in.data());
    std::vector<float> out(in.size());
    for (size_t i = 0; i < in.size(); ++i) out[i] = static_cast<float>(in[i]) / 32768.0f;
    return out;
}
void tell(JNIEnv *env, const std::exception &e) {
    jclass type = env->FindClass("java/lang/IllegalStateException");
    if (type) env->ThrowNew(type, e.what());
}
}

extern "C" JNIEXPORT void JNICALL Java_org_genesis_preview_NativeEars_resetCancel(JNIEnv *, jclass) { genesis_ears_cancel(false); }
extern "C" JNIEXPORT void JNICALL Java_org_genesis_preview_NativeEars_cancel(JNIEnv *, jclass) { genesis_ears_cancel(true); }
extern "C" JNIEXPORT void JNICALL Java_org_genesis_preview_NativeEars_release(JNIEnv *, jclass) { genesis_ears_release(); }

extern "C" JNIEXPORT void JNICALL Java_org_genesis_preview_NativeEars_load(JNIEnv *env, jclass, jbyteArray text, jbyteArray sound, jint threads) {
    try { genesis_ears_load(bytes(env, text), bytes(env, sound), std::max(1, std::min(8, static_cast<int>(threads)))); }
    catch (const std::exception &e) { tell(env, e); }
}

extern "C" JNIEXPORT void JNICALL Java_org_genesis_preview_NativeEars_pauses(JNIEnv *env, jclass, jbyteArray file) {
    try { genesis_ears_pauses(bytes(env, file)); }
    catch (const std::exception &e) { tell(env, e); }
}

extern "C" JNIEXPORT jfloatArray JNICALL Java_org_genesis_preview_NativeEars_speech(JNIEnv *env, jclass, jshortArray sound, jint count, jboolean fresh) {
    try {
        const std::vector<float> in = samples(env, sound, count), found = genesis_ears_speech(in.data(), in.size(), fresh == JNI_TRUE);
        jfloatArray out = env->NewFloatArray(static_cast<jsize>(found.size()));
        if (out && !found.empty()) env->SetFloatArrayRegion(out, 0, static_cast<jsize>(found.size()), found.data());
        return out;
    } catch (const std::exception &e) { tell(env, e); return nullptr; }
}

extern "C" JNIEXPORT jbyteArray JNICALL Java_org_genesis_preview_NativeEars_hear(JNIEnv *env, jclass, jshortArray sound, jint count, jbyteArray task, jobject progress) {
    try {
        jmethodID method = nullptr;
        if (progress) {
            jclass type = env->GetObjectClass(progress);
            method = env->GetMethodID(type, "onProgress", "(I)V");
            env->DeleteLocalRef(type);
            if (env->ExceptionCheck()) return nullptr;
        }
        const EarsNotify notify = [&](int part) {
            if (!method) return;
            env->CallVoidMethod(progress, method, static_cast<jint>(part));
            if (env->ExceptionCheck()) { env->ExceptionClear(); genesis_ears_cancel(true); }
        };
        const std::vector<float> in = samples(env, sound, count);
        const std::string text = genesis_ears_hear(in.data(), in.size(), bytes(env, task), notify);
        jbyteArray out = env->NewByteArray(static_cast<jsize>(text.size()));
        if (out) env->SetByteArrayRegion(out, 0, static_cast<jsize>(text.size()), reinterpret_cast<const jbyte *>(text.data()));
        return out;
    } catch (const std::exception &e) { tell(env, e); return nullptr; }
}
