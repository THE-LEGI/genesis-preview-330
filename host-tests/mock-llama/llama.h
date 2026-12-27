// Host-only fake of the llama.cpp b13719 API subset used by native_chat.cpp.
// Never compiled into the APK. No real inference: the "model" emits a scripted token stream.
// The fake enforces the rules the real engine relies on: batch capacity, contiguous KV positions,
// at least one output per decode, n_ctx limits, and the abort callback.
#pragma once
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstddef>
#include <cstring>
#include <cstdlib>
#include <set>
#include <string>
#include <vector>
using llama_token = int32_t;
using llama_pos = int32_t;
using llama_seq_id = int32_t;
enum ggml_log_level { GGML_LOG_LEVEL_NONE = 0 };
enum ggml_type { GGML_TYPE_F32 = 0, GGML_TYPE_F16 = 1, GGML_TYPE_Q8_0 = 8 };
typedef void (*ggml_log_callback)(enum ggml_log_level, const char *, void *);
typedef bool (*ggml_abort_callback)(void *);
// Update 78: worker threads that stay alive. The fake only watches that a pool is never used or attached after it was freed. Like the real
// engine it remembers the pool of the last calculation and touches it once more when the next calculation comes with another one.
enum ggml_sched_priority { GGML_SCHED_PRIO_LOW = -1, GGML_SCHED_PRIO_NORMAL = 0 };
struct ggml_threadpool_params { int n_threads; enum ggml_sched_priority prio; uint32_t poll; bool strict_cpu, paused; };
struct ggml_threadpool { int n_threads; };
typedef struct ggml_threadpool *ggml_threadpool_t;
namespace mock { inline std::set<ggml_threadpool_t> &pools() { static std::set<ggml_threadpool_t> live; return live; } }
inline ggml_threadpool_params ggml_threadpool_params_default(int n) { return {n, GGML_SCHED_PRIO_NORMAL, 50, false, false}; }
inline ggml_threadpool_t ggml_threadpool_new(ggml_threadpool_params *p) { if (p->n_threads < 1) std::abort(); auto t = new ggml_threadpool{p->n_threads}; mock::pools().insert(t); return t; }
inline void ggml_threadpool_free(ggml_threadpool_t t) { if (!mock::pools().erase(t)) std::abort(); }   // its address is never given out again, so a late use is always seen
enum llama_flash_attn_type { LLAMA_FLASH_ATTN_TYPE_AUTO = -1, LLAMA_FLASH_ATTN_TYPE_DISABLED = 0, LLAMA_FLASH_ATTN_TYPE_ENABLED = 1 };
enum llama_pooling_type { LLAMA_POOLING_TYPE_UNSPECIFIED = -1, LLAMA_POOLING_TYPE_NONE = 0, LLAMA_POOLING_TYPE_MEAN = 1, LLAMA_POOLING_TYPE_CLS = 2, LLAMA_POOLING_TYPE_LAST = 3, LLAMA_POOLING_TYPE_RANK = 4 };
enum llama_process_type { LLAMA_PROCESS_TYPE_ENCODE, LLAMA_PROCESS_TYPE_DECODE };
enum llama_load_mode { LLAMA_LOAD_MODE_AUTO = -1, LLAMA_LOAD_MODE_NONE = 0, LLAMA_LOAD_MODE_MMAP = 1 };
#define LLAMA_DEFAULT_SEED 0xffffffffu

// Token ids: 2 = end of generation, 5000 "<think>", 5001 "</think>", 1000 + byte for every other byte.
namespace mock {
constexpr llama_token EOG = 2, THINK = 5000, END_THINK = 5001;
enum Mode { NORMAL, LENGTH, DECODE, OUTPUT, EMPTY, THINK_MODEL, THINK_OPEN, EMBED, LARGE, COPY, NEVER, STIFF, SUMS };
inline Mode mode_of(const std::string &path) {
    const std::string name = path.substr(path.find_last_of('/') + 1);
    if (name.rfind("length-", 0) == 0) return LENGTH;
    if (name.rfind("decode-", 0) == 0) return DECODE;
    if (name.rfind("output-", 0) == 0) return OUTPUT;
    if (name.rfind("empty-", 0) == 0) return EMPTY;
    if (name.rfind("thinkopen-", 0) == 0) return THINK_OPEN;
    if (name.rfind("think-", 0) == 0) return THINK_MODEL;
    if (name.rfind("embed-", 0) == 0) return EMBED;
    if (name.rfind("large-", 0) == 0) return LARGE;
    if (name.rfind("copy-", 0) == 0) return COPY;
    if (name.rfind("never-", 0) == 0) return NEVER;
    if (name.rfind("stiff-", 0) == 0) return STIFF;
    if (name.rfind("sums-", 0) == 0) return SUMS;
    return NORMAL;
}
inline uint32_t &last_seed() { static uint32_t s = LLAMA_DEFAULT_SEED; return s; }
inline long long &answers() { static long long n = 0; return n; }           // counts the chains that were made: one for each answer
inline long long &total_evaluated() { static long long n = 0; return n; }   // tokens processed by all contexts
}  // namespace mock

struct llama_model { mock::Mode mode; bool gentle; };
struct llama_vocab { mock::Mode mode; };
struct llama_model_params { bool use_extra_bufts; int n_gpu_layers; enum llama_load_mode load_mode; bool (*progress_callback)(float, void *); void *progress_callback_user_data; };
struct llama_context_params {
    uint32_t n_ctx, n_batch, n_ubatch, n_seq_max;
    enum llama_flash_attn_type flash_attn_type;
    enum ggml_type type_k, type_v;
    ggml_abort_callback abort_callback; void *abort_callback_data;
    bool embeddings, no_perf;
};
struct llama_context {
    mock::Mode mode; uint32_t n_ctx, n_batch; bool embeddings; ggml_abort_callback abort; void *abort_data;
    std::vector<llama_token> kv;      // sequence 0, position i holds kv[i]
    int single_decodes = 0;           // single-token decodes since the last prompt batch
    std::vector<size_t> rows;         // for every token of the last decode: the number of tokens up to it when it has scores, otherwise 0
    long long answer = 0; size_t reply = 0;      // the answer being written and the number of tokens before it
    std::vector<float> embd;
    bool gentle = false; std::vector<float> scores;      // raw scores of the last output, with the scripted word in front
    ggml_threadpool_t pool = nullptr, pool_batch = nullptr, pool_last = nullptr;
    int32_t kind = 0;                 // the types of keys and values
    llama_pos hole = 0, hole_at = 0;  // words were taken out of the middle and the rest was not moved up yet
};
struct llama_memory_i { llama_context *ctx; };
typedef struct llama_memory_i *llama_memory_t;
struct llama_batch_ext {
    llama_context *ctx; std::vector<llama_token> tok; std::vector<llama_pos> pos; std::vector<bool> out, posset;
};
struct llama_sampler { bool form = false; std::string allowed; int taken = 0; };
struct llama_token_data { llama_token id; float logit, p; };
struct llama_token_data_array { llama_token_data *data; size_t size; int64_t selected; bool sorted; };
struct llama_sampler_chain_params {};
struct llama_chat_message { const char *role; const char *content; };

inline void llama_log_set(ggml_log_callback, void *) {}
inline void llama_backend_init() {}
inline llama_model_params llama_model_default_params() { llama_model_params p{}; p.use_extra_bufts = true; return p; }
inline llama_model *llama_model_load_from_file(const char *path, llama_model_params p) {
    if (p.progress_callback && !p.progress_callback(0, p.progress_callback_user_data)) return nullptr;
    return new llama_model{mock::mode_of(path), !p.use_extra_bufts};
}
inline void llama_model_free(llama_model *m) { delete m; }
inline bool llama_model_has_encoder(const llama_model *) { return false; }
inline bool llama_model_has_decoder(const llama_model *) { return true; }
inline bool llama_model_is_recurrent(const llama_model *) { return false; }
inline bool llama_model_is_hybrid(const llama_model *) { return false; }
inline const llama_vocab *llama_model_get_vocab(const llama_model *m) {
    static llama_vocab v[13]; v[m->mode].mode = m->mode; return &v[m->mode];
}
// LARGE resembles a 1.7B Qwen3 (28 layers, 8 KV heads, head size 128), STIFF is the same without 8-bit memory; others a tiny model.
inline bool mock_large(const llama_model *m) { return m->mode == mock::LARGE || m->mode == mock::STIFF; }
inline int32_t llama_model_n_layer(const llama_model *m) { return mock_large(m) ? 28 : 2; }
inline int32_t llama_model_n_head(const llama_model *m) { return mock_large(m) ? 16 : 2; }
inline int32_t llama_model_n_head_kv(const llama_model *m) { return mock_large(m) ? 8 : 1; }
inline int32_t llama_model_n_embd(const llama_model *m) { return mock_large(m) ? 2048 : 64; }
inline int32_t llama_model_n_embd_out(const llama_model *m) { return m->mode == mock::EMBED ? 8 : llama_model_n_embd(m); }
inline int32_t llama_model_n_ctx_train(const llama_model *m) { return mock_large(m) ? 40960 : 2048; }
inline int32_t llama_model_meta_val_str(const llama_model *m, const char *key, char *buf, size_t size) {
    std::string value;
    if (mock_large(m) && std::strcmp(key, "general.architecture") == 0) value = "qwen3";
    else if (mock_large(m) && (std::strcmp(key, "qwen3.attention.key_length") == 0 || std::strcmp(key, "qwen3.attention.value_length") == 0)) value = "128";
    else return -1;
    if (size > 0) { size_t n = std::min(value.size(), size - 1); std::memcpy(buf, value.data(), n); buf[n] = 0; }
    return static_cast<int32_t>(value.size());
}
// The state of sequence 0: the kind of memory and the tokens. The real one refuses the other kind of memory in the same way.
inline size_t llama_state_seq_get_size(llama_context *c, llama_seq_id) { return 4 + c->kv.size() * 4; }
inline size_t llama_state_seq_get_data(llama_context *c, uint8_t *to, size_t size, llama_seq_id) {
    const size_t n = llama_state_seq_get_size(c, 0); if (size < n) return 0;
    const int32_t kind = c->kind; std::memcpy(to, &kind, 4); std::memcpy(to + 4, c->kv.data(), n - 4); return n;
}
inline size_t llama_state_seq_set_data(llama_context *c, const uint8_t *from, size_t size, llama_seq_id) {
    int32_t kind = 0; if (size < 4 || !c->kv.empty()) std::abort(); std::memcpy(&kind, from, 4);
    if (kind != c->kind || (size - 4) / 4 > c->n_ctx) return 0;
    c->kv.resize((size - 4) / 4); std::memcpy(c->kv.data(), from + 4, size - 4); c->rows.clear(); return size;
}
inline int32_t llama_vocab_n_tokens(const llama_vocab *) { return 6000; }
inline const char *llama_model_chat_template(const llama_model *m, const char *) {
    if (m->mode == mock::THINK_MODEL) return "mock {% if add_generation_prompt %}{% if enable_thinking is false %}<think></think>{% endif %}{% endif %}";
    if (m->mode == mock::NEVER) return "mock {% if '<think>' in message.content %}{% endif %}{% if add_generation_prompt %}{% endif %}";     // like Qwen3 2507: only for past messages
    if (m->mode == mock::THINK_OPEN) return "mock opens <think>";
    return "mock";
}
// Concatenates the contents; a THINK_OPEN template opens the reasoning block for the reply.
inline int32_t llama_chat_apply_template(const char *tmpl, const llama_chat_message *m, size_t n, bool add_ass, char *out, int32_t len) {
    std::string s;
    for (size_t i = 0; i < n; ++i) s += m[i].content;
    if (add_ass && std::strstr(tmpl, "opens <think>")) s += "<think>\n";
    if (s.size() <= static_cast<size_t>(len)) std::copy(s.begin(), s.end(), out);
    return static_cast<int32_t>(s.size());
}
inline int32_t llama_tokenize(const llama_vocab *, const char *text, int32_t n, llama_token *out, int32_t cap, bool, bool parse_special) {
    std::vector<llama_token> t;
    for (int32_t i = 0; i < n;) {
        if (parse_special && n - i >= 7 && std::memcmp(text + i, "<think>", 7) == 0) { t.push_back(mock::THINK); i += 7; continue; }
        if (parse_special && n - i >= 8 && std::memcmp(text + i, "</think>", 8) == 0) { t.push_back(mock::END_THINK); i += 8; continue; }
        t.push_back(1000 + static_cast<unsigned char>(text[i])); ++i;
    }
    if (static_cast<int32_t>(t.size()) > cap) return -static_cast<int32_t>(t.size());
    std::copy(t.begin(), t.end(), out);
    return static_cast<int32_t>(t.size());
}
inline int32_t llama_token_to_piece(const llama_vocab *v, llama_token t, char *piece, int32_t len, int32_t, bool special) {
    if (v->mode == mock::OUTPUT) { std::fill(piece, piece + std::min(len, 4096), 'x'); return 4096; }
    std::string s = t == mock::THINK ? (special ? "<think>" : "") : t == mock::END_THINK ? (special ? "</think>" : "") : std::string(1, static_cast<char>(t - 1000));
    if (static_cast<int32_t>(s.size()) > len) return -static_cast<int32_t>(s.size());
    std::memcpy(piece, s.data(), s.size());
    return static_cast<int32_t>(s.size());
}
inline bool llama_vocab_is_eog(const llama_vocab *, llama_token t) { return t == mock::EOG; }

inline llama_context_params llama_context_default_params() { llama_context_params p{}; p.n_ctx = 512; p.n_batch = 2048; p.n_ubatch = 512; p.n_seq_max = 1; p.type_k = p.type_v = GGML_TYPE_F16; return p; }
inline llama_context *llama_init_from_model(llama_model *m, llama_context_params p) {
    if (!p.n_batch || p.n_ubatch > p.n_batch || p.n_seq_max != 1 || p.n_ctx < 256 || p.n_ctx > 8192 || p.n_ctx % 256) return nullptr;
    if (!p.embeddings && p.n_batch > p.n_ctx) return nullptr;
    if ((p.type_k != GGML_TYPE_F16 || p.type_v != GGML_TYPE_F16) && (m->mode == mock::STIFF || p.flash_attn_type == LLAMA_FLASH_ATTN_TYPE_DISABLED)) return nullptr;
    auto c = new llama_context{m->mode, p.n_ctx, p.n_batch, p.embeddings, p.abort_callback, p.abort_callback_data, {}, 0, {}, 0, 0, {}, m->gentle, {}, nullptr, nullptr, nullptr, p.type_k * 100 + p.type_v};
    return c;
}
inline void llama_free(llama_context *c) { delete c; }
inline void llama_attach_threadpool(llama_context *c, ggml_threadpool_t a, ggml_threadpool_t b) { if (!mock::pools().count(a) || (b && !mock::pools().count(b))) std::abort(); c->pool = a; c->pool_batch = b ? b : a; }
inline void llama_detach_threadpool(llama_context *c) { c->pool = c->pool_batch = nullptr; }
inline void llama_set_n_threads(llama_context *, int32_t t, int32_t b) { if (t < 1 || b < 1) std::abort(); }
inline enum llama_pooling_type llama_pooling_type(const llama_context *c) { return c->mode == mock::EMBED ? LLAMA_POOLING_TYPE_MEAN : LLAMA_POOLING_TYPE_NONE; }
inline llama_memory_t llama_get_memory(const llama_context *c) { static llama_memory_i m; m.ctx = const_cast<llama_context *>(c); return &m; }
inline void llama_memory_clear(llama_memory_t m, bool) { m->ctx->kv.clear(); }
inline bool llama_memory_seq_rm(llama_memory_t m, llama_seq_id seq, llama_pos p0, llama_pos p1) {
    auto &kv = m->ctx->kv;
    if (p1 >= 0) {      // words in the middle: the rest must be moved up before the next step (llama_memory_seq_add)
        if (seq != 0 || p0 < 0 || p1 <= p0 || static_cast<size_t>(p1) > kv.size() || m->ctx->hole) std::abort();
        kv.erase(kv.begin() + p0, kv.begin() + p1); m->ctx->hole = p1 - p0; m->ctx->hole_at = p0; return true;
    }
    if (seq != 0 || p0 < 0) return false;
    if (static_cast<size_t>(p0) < m->ctx->kv.size()) m->ctx->kv.resize(static_cast<size_t>(p0));
    return true;
}

inline bool llama_memory_can_shift(llama_memory_t) { return true; }
inline void llama_memory_seq_add(llama_memory_t m, llama_seq_id seq, llama_pos p0, llama_pos p1, llama_pos delta) {
    if (seq != 0 || p1 != -1 || !m->ctx->hole || p0 != m->ctx->hole_at + m->ctx->hole || delta != -m->ctx->hole) std::abort();      // exactly the hole is closed
    m->ctx->hole = 0;
}

inline llama_batch_ext *llama_batch_ext_init(llama_context *c) { return new llama_batch_ext{c, {}, {}, {}, {}}; }
inline void llama_batch_ext_free(llama_batch_ext *b) { delete b; }
inline void llama_batch_ext_clear(llama_batch_ext *b) { b->tok.clear(); b->pos.clear(); b->out.clear(); b->posset.clear(); }
inline int32_t llama_batch_ext_add_token(llama_batch_ext *b, llama_seq_id seq, llama_token id) {
    if (seq != 0) return -3;
    if (b->tok.size() >= b->ctx->n_batch) return -1;
    b->tok.push_back(id); b->pos.push_back(-1); b->out.push_back(false); b->posset.push_back(false);
    return static_cast<int32_t>(b->tok.size() - 1);
}
inline bool llama_batch_ext_set_pos(llama_batch_ext *b, int32_t idx, const llama_pos *pos) {
    if (idx < 0 || static_cast<size_t>(idx) >= b->tok.size()) return false;
    b->pos[idx] = *pos; b->posset[idx] = true; return true;
}
inline bool llama_batch_ext_set_output_logits(llama_batch_ext *b, int32_t idx, bool v) {
    if (idx < 0 || static_cast<size_t>(idx) >= b->tok.size()) return false;
    b->out[idx] = v; return true;
}
inline bool llama_batch_ext_set_output_embd(llama_batch_ext *b, int32_t idx, bool v) { return llama_batch_ext_set_output_logits(b, idx, v); }
inline int32_t llama_process(llama_context *c, enum llama_process_type type, llama_batch_ext *b) {
    if (c->hole) std::abort();
    if (type != LLAMA_PROCESS_TYPE_DECODE || b->tok.empty()) return -1;
    const auto pool = b->tok.size() > 1 ? c->pool_batch : c->pool;
    if ((pool && !mock::pools().count(pool)) || (c->pool_last && c->pool_last != pool && !mock::pools().count(c->pool_last))) std::abort();
    c->pool_last = pool;
    if (c->abort && c->abort(c->abort_data)) return 2;
    for (size_t i = 0; i < b->tok.size(); ++i)                                         // contiguous positions only
        if (!b->posset[i] || b->pos[i] != static_cast<llama_pos>(c->kv.size() + i)) return -1;
    if (c->kv.size() + b->tok.size() > c->n_ctx) return 1;                            // no KV slot
    if (b->tok.size() == 1) { if (c->mode == mock::DECODE && ++c->single_decodes == 2) return -3; }
    else c->single_decodes = 0;
    c->kv.insert(c->kv.end(), b->tok.begin(), b->tok.end());
    c->rows.assign(b->tok.size(), 0);
    for (size_t i = 0; i < b->tok.size(); ++i) if (b->out[i]) c->rows[i] = c->kv.size() - b->tok.size() + i + 1;
    mock::total_evaluated() += static_cast<long long>(b->tok.size());
    if (c->embeddings) {
        c->embd.assign(8, 0.0f);
        for (size_t i = 0; i < c->kv.size(); ++i) c->embd[static_cast<size_t>(c->kv[i]) % 8] += 1.0f;
    }
    return 0;
}
inline float *llama_get_embeddings_seq(llama_context *c, llama_seq_id seq) { return seq == 0 && c->embeddings && !c->embd.empty() ? c->embd.data() : nullptr; }

inline llama_sampler_chain_params llama_sampler_chain_default_params() { return {}; }
inline llama_sampler *llama_sampler_chain_init(llama_sampler_chain_params) { ++mock::answers(); return new llama_sampler; }
inline void llama_sampler_free(llama_sampler *s) { delete s; }
inline void llama_sampler_chain_add(llama_sampler *, llama_sampler *s) { delete s; }
inline llama_sampler *llama_sampler_init_penalties(int32_t n_vocab, int32_t, float repeat, float, float) { if (n_vocab <= 0 || repeat <= 0) std::abort(); return new llama_sampler; }
inline llama_sampler *llama_sampler_init_top_k(int32_t) { return new llama_sampler; }
// Update 78: like the real engine, a grammar without a root rule is refused (nullptr). The fake form allows the characters that stand in quotes and
// the end after at least one of them.
inline llama_sampler *llama_sampler_init_grammar(const llama_vocab *, const char *text, const char *root) {
    if (!text || !root || std::string(text).find("root ::=") == std::string::npos) return nullptr;
    auto s = new llama_sampler; s->form = true;
    bool in = false; for (const char *c = text; *c; ++c) { if (*c == '"') in = !in; else if (in) s->allowed += *c; }
    return s;
}
inline llama_sampler *llama_sampler_init_top_p(float, size_t) { return new llama_sampler; }
inline llama_sampler *llama_sampler_init_min_p(float, size_t) { return new llama_sampler; }
inline llama_sampler *llama_sampler_init_temp(float t) { if (!(t >= 0)) std::abort(); return new llama_sampler; }
inline llama_sampler *llama_sampler_init_dist(uint32_t seed) { mock::last_seed() = seed; return new llama_sampler; }
// Scripted output, a function of the tokens before it (so the scores of several rows are the same as those of single ones, as in the real engine).
// NORMAL: "ABC"; LENGTH: endless "A"; DECODE: "AB…" (second fed token fails); OUTPUT: 4096-byte pieces; EMPTY: nothing; THINK models: reasoning
// "r…" until "</think>" is in memory (written by the model after 8 tokens, or forced by the engine), then "OK"; COPY: writes the text between { and }
// of the question again, with '*' for every '#'; SUMS: writes that text too and goes on behind a number that the engine replaced; '#' stands
// for '=' (a sum that already stands in the question is not hers) and '~' for "</think>".
inline llama_token mock_word(const llama_context *c, size_t upto) {
    using namespace mock;
    const size_t k = upto - c->reply;
    switch (c->mode) {
    case LENGTH: return 1000 + 'A';
    case NORMAL: case LARGE: case STIFF: case NEVER: return k == 2 && last_seed() != LLAMA_DEFAULT_SEED ? static_cast<llama_token>(1000 + 'A' + last_seed() % 26) : k < 3 ? static_cast<llama_token>(1000 + 'A' + k) : EOG;
    case DECODE: return static_cast<llama_token>(1000 + 'A' + k % 26);
    case OUTPUT: return 1000 + 'x';
    case THINK_MODEL: case THINK_OPEN: {
        // Reasoning ends once "</think>" sits in memory after the reply started (allow the prompt's own suffix).
        size_t closed = 0, said = 0;
        for (size_t i = c->reply > 24 ? c->reply - 24 : 0; i < upto; ++i) { if (c->kv[i] == END_THINK) { closed = i + 1; said = 0; } else if (closed && c->kv[i] != 1000 + '\n') ++said; }
        if (closed) return said < 2 ? 1000 + "OK"[said] : EOG;
        if (c->mode == THINK_MODEL && k == 0) return THINK;
        return k >= 8 && std::count(c->kv.begin(), c->kv.end(), 1000 + '!') == 0 ? END_THINK : 1000 + 'r';
    }
    case COPY: {
        const auto open = std::find(c->kv.begin(), c->kv.begin() + static_cast<long>(c->reply), 1000 + '{');
        const size_t at = static_cast<size_t>(open - c->kv.begin()) + 1 + k;
        return at >= c->reply || c->kv[at] == 1000 + '}' ? EOG : c->kv[at] == 1000 + '#' ? 1000 + '*' : c->kv[at];
    }
    case SUMS: {
        const auto open = std::find(c->kv.begin(), c->kv.begin() + static_cast<long>(c->reply), 1000 + '{');
        const auto figure = [](llama_token t) { return (t >= 1000 + '0' && t <= 1000 + '9') || t == 1000 + '.' || t == 1000 + ','; };
        size_t at = static_cast<size_t>(open - c->kv.begin()) + 1, i = c->reply;
        const auto over = [&] { return at >= c->reply || c->kv[at] == 1000 + '}'; };
        while (i < upto && !over()) {
            const bool mine_minus = c->kv[i] == 1000 + '-' && i + 1 < upto && figure(c->kv[i + 1]), own_minus = c->kv[at] == 1000 + '-' && figure(c->kv[at + 1]);
            if (mine_minus != own_minus) { mine_minus ? ++i : ++at; continue; }      // the engine changed the sign
            if (!figure(c->kv[i])) { ++i; ++at; continue; }
            size_t mine = i, own = at; while (mine < upto && figure(c->kv[mine])) ++mine;
            while (own < c->reply && figure(c->kv[own])) ++own;
            if (mine == upto) { at = std::min(own, at + (mine - i)); break; }      // the number is not finished, or it is as long as the scripted one
            i = mine; at = own;
        }
        return over() ? EOG : c->kv[at] == 1000 + '~' ? END_THINK : c->kv[at] == 1000 + '#' ? 1000 + '=' : c->kv[at];
    }
    default: return EOG;
    }
}
// The scripted word scores 10, one other word 8 (7 when the weights were loaded for background work), all others 0. Only a token of the last decode
// that asked for scores has some.
inline float *llama_get_logits_ith(llama_context *c, int32_t i) {
    if (c->rows.empty()) return nullptr;
    const size_t row = i < 0 ? c->rows.size() + static_cast<size_t>(static_cast<long>(i)) : static_cast<size_t>(i);
    if (row >= c->rows.size() || !c->rows[row]) std::abort();
    if (c->answer != mock::answers()) { c->answer = mock::answers(); c->reply = c->rows[row]; }
    const auto t = static_cast<size_t>(mock_word(c, c->rows[row]));
    c->scores.assign(6000, 0.0f); c->scores[t] = 10.0f; c->scores[t + 1] = c->gentle ? 7.0f : 8.0f;
    return c->scores.data();
}
inline bool mock_fits(const llama_sampler *s, llama_token t) { return t == mock::EOG ? s->taken > 0 : t >= 1000 && t < 1256 && s->allowed.find(static_cast<char>(t - 1000)) != std::string::npos; }
// The chain takes the word with the highest score; the form gives every word that does not fit the score -infinity.
inline void llama_sampler_apply(llama_sampler *s, llama_token_data_array *p) {
    if (s->form) { for (size_t i = 0; i < p->size; ++i) if (!mock_fits(s, p->data[i].id)) p->data[i].logit = -INFINITY; return; }
    p->selected = 0; for (size_t i = 1; i < p->size; ++i) if (p->data[i].logit > p->data[static_cast<size_t>(p->selected)].logit) p->selected = static_cast<int64_t>(i);
}
inline void llama_sampler_accept(llama_sampler *s, llama_token t) { if (s->form) { if (!mock_fits(s, t)) std::abort(); if (t != mock::EOG) ++s->taken; } }   // the real one ends with an error as well
