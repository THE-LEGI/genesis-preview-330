// GENESIS native inference engine (Update 30).
// - One cached chat model and one persistent context: tokens already evaluated for the previous
//   turn (system prompt, earlier exchanges) stay in the KV memory; only the changed suffix is
//   evaluated for a new message.
// - Context size follows the model's real KV cost and the memory budget supplied by Java.
// - Per-request sampling (temperature) and an optional reasoning ("<think>") budget.
// - A separate cached embedding model for on-device semantic memory.
// All inputs are bounded; every request is serialized by one engine mutex.
#include <jni.h>
#include <llama.h>
#include <ggml-cpu.h>
#include <atomic>
#include <cctype>
#include <chrono>
#include <cmath>
#include <cstdlib>
#include <cstring>
#include <mutex>
#include <memory>
#include <string>
#include <vector>
#include <algorithm>
#include <stdexcept>
#include <sys/stat.h>
#include <sys/statvfs.h>
#include <sys/mman.h>
#include <fcntl.h>
#include <unistd.h>
#include <cstdio>
#include <functional>
#include <map>
#include "reckon.h"
#if defined(__aarch64__) && defined(GENESIS_REQUIRE_DOTPROD)
#include <sys/auxv.h>
#include <asm/hwcap.h>
#endif

namespace {
using Clock = std::chrono::steady_clock;
std::atomic<bool> cancelled{false};
// Update 78: an optional answer form (GBNF grammar) for the next generation only. Set by the app right before generate.
std::mutex grammar_mutex; std::string pending_grammar; thread_local std::string active_grammar; std::atomic<int> grammar_runs{0};
// Update 78: more settings for the next generation only. seed 0 = a different answer every time (as before); a fixed seed makes two runs comparable.
// gentle = work of her own in the background: threads that sleep instead of waiting in a loop, and weights that stay in the file
// (no second, unpacked copy in memory), because Android gives an app without a window much less memory.
struct Once { uint32_t seed = 0; bool gentle = false; };
Once pending_once; thread_local Once active_once;
// Update 78: how sure the model was of the words of its last answer, from its own raw scores (before temperature and answer form change them).
// The fact usually stands in the first sentence; what follows is trimming and always less certain. So that sentence is also counted by itself (head).
struct Sureness { double sum = 0, first = 0, lowest = 0, lead = 0, head_sum = 0, head_lowest = 0; int n = 0, head = 0; bool head_over = false; };
Sureness last_sureness;                 // guarded by engine_mutex, like the chat slot
// What the engine did for its last answer, for the diagnosis and the tests: words copied and words tried for copying, whole-vocabulary checks of the
// answer form, the kind of conversation memory (see Memory) and the words of the fixed beginning that came from its file.
struct Work { int copied = 0, guessed = 0, filtered = 0, memory = 0, restored = 0, sums = 0; };
Work last_work;                         // guarded by engine_mutex
// Is the first sentence of s (from its byte `from` on) over when a piece beginning with `next` follows? "St. Petersburg", "U.S. state" and "3. Oktober" do not end one.
bool sentence_over(const std::string &s, size_t from, char next) {
    if (next != ' ' && next != '\n') return false;
    size_t e = s.size();
    while (e > from && (s[e - 1] == '*' || s[e - 1] == '"' || s[e - 1] == '_' || s[e - 1] == ')')) --e;
    if (e < from + 12) return false;
    if (s[e - 1] != '.' && s[e - 1] != '!' && s[e - 1] != '?') return next == '\n';
    size_t run = 0;
    while (e - 1 - run > from) { const unsigned char c = static_cast<unsigned char>(s[e - 2 - run]); if (c < 0x80 && !std::isalnum(c)) break; ++run; }
    return run == 0 || run >= 3;
}
std::mutex engine_mutex;
std::once_flag backend;
struct Deadline { Clock::time_point end; };
// Guarded by engine_mutex. The persistent context's abort callback reads it only while a request runs.
Deadline active_deadline{Clock::now()};
bool stopped(void *p) { return cancelled.load() || Clock::now() >= static_cast<Deadline*>(p)->end; }
bool progress(float, void *p) { return !stopped(p); }

// Errors that leave the loaded weights usable (cancel, deadline, prompt too long) keep the model;
// only the KV state is discarded. Other errors free everything.
struct SoftError : std::runtime_error { using std::runtime_error::runtime_error; };
void require(bool ok, const char *why) { if (!ok) throw std::runtime_error(why); }
void soft_require(bool ok, const char *why) { if (!ok) throw SoftError(why); }

// Update 78: how the conversation memory keeps its numbers: two for every word, layer and dimension of a head, a key and a value.
// WIDE: 16 bits each, for models that cannot do anything else. KEYS: the keys with 8 bits. They are read as quickly as before and a third more words
// fit into the same bytes, so this is the usual way. BOTH: the values with 8 bits as well, almost twice the words. They must be unpacked for every new
// word again, which makes writing slower; so only for a job that does not fit otherwise: a whole page, a long document.
enum Memory { WIDE = 0, KEYS = 1, BOTH = 2 };

using ModelPtr = std::unique_ptr<llama_model, decltype(&llama_model_free)>;
using ContextPtr = std::unique_ptr<llama_context, decltype(&llama_free)>;
using BatchPtr = std::unique_ptr<llama_batch_ext, decltype(&llama_batch_ext_free)>;
using SamplerPtr = std::unique_ptr<llama_sampler, decltype(&llama_sampler_free)>;

struct Slot {
    ModelPtr model{nullptr, llama_model_free};
    ContextPtr ctx{nullptr, llama_free};
    BatchPtr batch{nullptr, llama_batch_ext_free};
    std::vector<llama_token> tokens;   // tokens currently held in KV memory, sequence 0
    int n_ctx = 0;
    Memory memory = WIDE;
    bool only_wide = false;            // the engine refused 8 bits for this model
    std::string path;
    struct stat st{};
    // Update 78: the worker threads stay alive between two words instead of being made new for every word. The engine keeps the group it
    // used last in mind and still touches it when the next word is calculated by another one (a warm phone gets fewer threads). So a group
    // is never freed before its context; until then it sleeps and is used again when its number of threads is wanted.
    struct Crew { ggml_threadpool_t pool; int threads; bool gentle; };
    std::vector<Crew> crews;
    void drop_context() { batch.reset(); ctx.reset(); for (auto &c : crews) ggml_threadpool_free(c.pool); crews.clear(); tokens.clear(); n_ctx = 0; }
    void release() { drop_context(); model.reset(); path.clear(); only_wide = false; }
    bool matches(const std::string &p, const struct stat &s) const {
        return model && path == p && st.st_dev == s.st_dev && st.st_ino == s.st_ino && st.st_size == s.st_size && st.st_mtime == s.st_mtime;
    }
};
Slot chat;    // generative chat model
Slot embed;   // optional embedding model

void release_all_locked() { chat.release(); embed.release(); }

using Notify = std::function<void(const std::string &, int, int, long, bool, int)>;

void ensure_backend() {
#if defined(__aarch64__) && defined(GENESIS_REQUIRE_DOTPROD)
    // The arm64 engine is compiled for ARMv8.2 dot-product instructions (much faster int8 math).
    // Refuse cleanly on processors without them instead of crashing with SIGILL.
    require((getauxval(AT_HWCAP) & HWCAP_ASIMDDP) != 0, "This processor lacks the ARMv8.2 dot-product instructions the GENESIS engine needs.");
#endif
    std::call_once(backend, []{
        llama_log_set([](enum ggml_log_level, const char *, void *) {}, nullptr);
        llama_backend_init();
    });
}

void load_model(Slot &slot, const std::string &path, const struct stat &st, bool gentle = false) {
    slot.release();
    auto mp = llama_model_default_params();
    mp.n_gpu_layers = 0;
    mp.use_extra_bufts = !gentle;
    mp.load_mode = LLAMA_LOAD_MODE_MMAP;   // weights stay file-backed: lower resident memory, fast reload
    mp.progress_callback = progress;
    mp.progress_callback_user_data = &active_deadline;
    ModelPtr model(llama_model_load_from_file(path.c_str(), mp), llama_model_free);
    soft_require(!stopped(&active_deadline), cancelled.load() ? "Cancelled." : "Model preparation time limit reached. Try a smaller model.");
    require(bool(model), "Model load failed. Check compatibility and RAM.");
    require(!llama_model_has_encoder(model.get()) || !llama_model_has_decoder(model.get()), "Encoder-decoder models are not supported.");
    slot.model = std::move(model); slot.path = path; slot.st = st;
}

// Can this model think before it answers? Some templates know the word <think> only to sort it out of past messages (Qwen3 2507, which always
// answers directly). What counts is the part for a new answer: it stands after the last add_generation_prompt.
bool template_thinks(const char *tmpl) {
    const char *from = tmpl;
    for (const char *p = tmpl; (p = std::strstr(p, "add_generation_prompt")) != nullptr; ++p) from = p;
    return std::strstr(from, "<think>") != nullptr;
}

std::string meta(const llama_model *m, const std::string &key) {
    char buf[256];
    int n = llama_model_meta_val_str(m, key.c_str(), buf, sizeof(buf));
    return n > 0 ? std::string(buf, std::min<int>(n, sizeof(buf) - 1)) : std::string();
}

// Bytes of conversation memory for one token of this model, or 0 when it cannot be kept in this way: 8 bits need heads whose size is a
// multiple of 32, because 32 numbers share one scale (34 bytes together).
long long kv_bytes_per_token(const llama_model *m, Memory kind) {
    const long long layers = std::max(1, llama_model_n_layer(m));
    const long long heads = std::max(1, llama_model_n_head(m));
    const long long kv_heads = std::max(1, llama_model_n_head_kv(m));
    long long k_dim = std::max<long long>(1, llama_model_n_embd(m) / heads), v_dim = k_dim;
    const std::string arch = meta(m, "general.architecture");
    if (!arch.empty()) {
        auto k = meta(m, arch + ".attention.key_length"), v = meta(m, arch + ".attention.value_length");
        if (!k.empty()) k_dim = std::max(1LL, std::atoll(k.c_str()));
        if (!v.empty()) v_dim = std::max(1LL, std::atoll(v.c_str()));
    }
    if (kind != WIDE && (k_dim % 32 || v_dim % 32)) return 0;
    return layers * kv_heads * ((kind == WIDE ? k_dim * 2 : k_dim / 32 * 34) + (kind == BOTH ? v_dim / 32 * 34 : v_dim * 2));
}

// Largest context (multiple of 256) whose KV cache fits the budget, within [1024, min(8192, trained)].
int choose_context(const llama_model *m, int kv_budget_mb, Memory kind) {
    const int trained = llama_model_n_ctx_train(m) > 0 ? llama_model_n_ctx_train(m) : 4096;
    const int ceiling = std::max(512, std::min(8192, trained));
    const long long budget = static_cast<long long>(std::clamp(kv_budget_mb, 16, 4096)) * 1024 * 1024;
    long long fit = budget / std::max(1LL, kv_bytes_per_token(m, kind));
    int n = static_cast<int>(std::min<long long>(fit, ceiling)) / 256 * 256;
    return std::clamp(n, std::min(1024, ceiling), ceiling);
}

// false: the engine cannot keep this model's memory in this way; the caller then plans again with 16 bits.
bool ensure_chat_context(int n_ctx, Memory kind) {
    if (chat.ctx && chat.n_ctx == n_ctx && chat.memory == kind) return true;
    chat.drop_context();
    auto cp = llama_context_default_params();
    cp.n_ctx = n_ctx;
    cp.n_batch = 256;
    cp.n_ubatch = 128;
    cp.n_seq_max = 1;
    cp.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_AUTO;
    if (kind != WIDE) cp.type_k = GGML_TYPE_Q8_0;
    if (kind == BOTH) cp.type_v = GGML_TYPE_Q8_0;
    cp.no_perf = true;
    cp.abort_callback = stopped;
    cp.abort_callback_data = &active_deadline;
    ContextPtr ctx(llama_init_from_model(chat.model.get(), cp), llama_free);
    if (!ctx && kind != WIDE) { chat.only_wide = true; return false; }
    require(bool(ctx), "Context allocation failed. Not enough memory for this model.");
    BatchPtr batch(llama_batch_ext_init(ctx.get()), llama_batch_ext_free);
    require(bool(batch), "Batch allocation failed.");
    chat.ctx = std::move(ctx); chat.batch = std::move(batch); chat.n_ctx = n_ctx; chat.memory = kind; chat.tokens.clear();
    return true;
}

// The threads of the chat context. Without a pool the engine would start and end them for every single word.
void ensure_pools(int threads, int batch_threads, bool gentle) {
    auto crew = [gentle](int n) {
        for (const auto &c : chat.crews) if (c.threads == n && c.gentle == gentle) return c.pool;
        auto p = ggml_threadpool_params_default(n);
        p.poll = gentle ? 0 : 50; p.prio = GGML_SCHED_PRIO_NORMAL; p.paused = true;     // it sleeps until its first work
        auto *pool = ggml_threadpool_new(&p);
        if (pool) chat.crews.push_back({pool, n, gentle});
        return pool;
    };
    llama_set_n_threads(chat.ctx.get(), threads, batch_threads);
    auto *writing = crew(threads), *reading = crew(batch_threads);
    if (writing && reading) llama_attach_threadpool(chat.ctx.get(), writing, reading);
    else llama_detach_threadpool(chat.ctx.get());     // the engine then makes its own threads, as before
}

// Update 78: the chat begins with the same text at every start of the app (who she is and her rules). The model reads it once; what it keeps
// of it is written to a file beside the model, so the first answer after opening the app or after other work does not read it again.
// Only that fixed text is in the file: it is written before the first word of a message is calculated. The file is used only when everything
// agrees: engine version, model file, kind of memory, every single word and the checksum. Everything else is thrown away and written anew.
#ifndef GENESIS_ENGINE
#define GENESIS_ENGINE "test"
#endif
struct Mapped {            // a file as memory, so that its 50 to 100 MB are never copied into the app's own memory
    int fd = -1; unsigned char *at = nullptr; size_t size = 0;
    Mapped() = default; Mapped(const Mapped &) = delete; Mapped &operator=(const Mapped &) = delete;
    ~Mapped() { if (at) munmap(at, size); if (fd >= 0) close(fd); }
    bool map(size_t n, bool write) {
        void *p = n ? mmap(nullptr, n, write ? PROT_READ | PROT_WRITE : PROT_READ, MAP_SHARED, fd, 0) : MAP_FAILED;
        if (p == MAP_FAILED) return false;
        at = static_cast<unsigned char *>(p); size = n;
        return true;
    }
    bool open_old(const std::string &name) {
        struct stat s{};
        fd = open(name.c_str(), O_RDONLY | O_CLOEXEC | O_NOFOLLOW);
        return fd >= 0 && fstat(fd, &s) == 0 && S_ISREG(s.st_mode) && s.st_size > 0 && map(static_cast<size_t>(s.st_size), false);
    }
    bool make(const std::string &name, size_t n) {      // the room is taken first: writing into a full storage would end the app
        fd = open(name.c_str(), O_RDWR | O_CREAT | O_TRUNC | O_CLOEXEC | O_NOFOLLOW, 0600);
        return fd >= 0 && posix_fallocate(fd, 0, static_cast<off_t>(n)) == 0 && map(n, true);
    }
};
uint64_t checksum(const unsigned char *p, size_t n) {     // finds a damaged or half-written file
    uint64_t h = 0x9E3779B97F4A7C15ULL ^ n, w = 0;
    for (; n >= 8; p += 8, n -= 8) { std::memcpy(&w, p, 8); h = (h ^ w) * 0xD6E8FEB86659FD93ULL; h ^= h >> 32; }
    for (; n > 0; ++p, --n) { h = (h ^ *p) * 0xD6E8FEB86659FD93ULL; h ^= h >> 32; }
    return h;
}
struct StartFile {
    std::string name, owner, head;      // owner: engine and model; head: everything that must agree, padded to 8 bytes
    StartFile(const std::vector<llama_token> &words, size_t count, Memory kind) {
        const size_t cut = chat.path.find_last_of('/');
        name = (cut == std::string::npos ? std::string(".") : chat.path.substr(0, cut)) + (kind == BOTH ? "/start-both.state" : kind == KEYS ? "/start-keys.state" : "/start-wide.state");
        owner = "GENESIS start 1\n" GENESIS_ENGINE "\n" + std::to_string(chat.st.st_size) + ' ' + std::to_string(chat.st.st_mtime) + ' ' + std::to_string(chat.st.st_ino) + '\n';
        head = owner + std::to_string(kind) + ' ' + std::to_string(count) + '\n';
        head.append(reinterpret_cast<const char *>(words.data()), count * sizeof(llama_token));
        head.resize((head.size() + 7) / 8 * 8, '\0');
    }
    bool read() const {       // the memory must be empty; it is empty again when this fails
        Mapped file;
        if (!file.open_old(name)) return false;
        uint64_t sum = 0;
        bool ok = file.size > head.size() + 8 && std::memcmp(file.at, head.data(), head.size()) == 0;
        if (ok) { std::memcpy(&sum, file.at + file.size - 8, 8); ok = checksum(file.at, file.size - 8) == sum; }
        if (ok && llama_state_seq_set_data(chat.ctx.get(), file.at + head.size(), file.size - 8 - head.size(), 0) == 0) { llama_memory_clear(llama_get_memory(chat.ctx.get()), true); ok = false; }
        if (!ok) unlink(name.c_str());
        return ok;
    }
    void write() const {      // the memory holds exactly the fixed text
        const size_t state = llama_state_seq_get_size(chat.ctx.get(), 0), all = head.size() + state + 8;
        struct statvfs room{};
        if (state == 0 || statvfs(name.substr(0, name.find_last_of('/')).c_str(), &room) != 0) return;
        if (static_cast<uint64_t>(room.f_bavail) * room.f_frsize < all + (512ULL << 20)) return;      // the storage is almost full: read it every time, as before
        const std::string part = name + ".part";
        bool ok = false;
        {
            Mapped file;
            if (file.make(part, all)) {
                std::memcpy(file.at, head.data(), head.size());
                ok = llama_state_seq_get_data(chat.ctx.get(), file.at + head.size(), state, 0) == state;
                const uint64_t sum = checksum(file.at, all - 8);
                std::memcpy(file.at + all - 8, &sum, 8);
            }
        }
        if (!ok || std::rename(part.c_str(), name.c_str()) != 0) unlink(part.c_str());
    }
};

// Evaluate tokens [from, to) at positions from..to-1; only the last token of the final chunk outputs logits.
void evaluate(const std::vector<llama_token> &tokens, size_t from, size_t to) {
    const size_t chunk = 256;
    for (size_t off = from; off < to; off += chunk) {
        soft_require(!stopped(&active_deadline), cancelled.load() ? "Cancelled." : "Prompt evaluation time limit reached. Try a shorter message.");
        const size_t n = std::min(chunk, to - off);
        llama_batch_ext_clear(chat.batch.get());
        for (size_t i = 0; i < n; ++i) {
            const int idx = llama_batch_ext_add_token(chat.batch.get(), 0, tokens[off + i]);
            require(idx >= 0, "Batch preparation failed.");
            const llama_pos pos = static_cast<llama_pos>(off + i);
            require(llama_batch_ext_set_pos(chat.batch.get(), idx, &pos), "Batch position failed.");
        }
        llama_batch_ext_set_output_logits(chat.batch.get(), static_cast<int32_t>(n - 1), off + n == to);
        const int ret = llama_process(chat.ctx.get(), LLAMA_PROCESS_TYPE_DECODE, chat.batch.get());
        if (ret != 0) {
            soft_require(!cancelled.load(), "Cancelled.");
            soft_require(!stopped(&active_deadline), "Prompt evaluation time limit reached. Try a shorter message.");
            throw std::runtime_error("Prompt evaluation failed. Try a shorter message or smaller model.");
        }
        chat.tokens.insert(chat.tokens.end(), tokens.begin() + static_cast<long>(off), tokens.begin() + static_cast<long>(off + n));
    }
}

// The empty reasoning block stood only in front of this one answer. The history of the next message does not hold it, because the models learned it that
// way: with the block in front of past answers the 1.7B model answered 43 of 48 short conversations right instead of 48. So the block leaves the memory
// after the answer, and the words behind it move up. The next message then finds her last answer there and does not read it again.
void cut_block(const std::vector<llama_token> &block, size_t end) {
    auto *mem = llama_get_memory(chat.ctx.get());
    if (block.empty() || end <= block.size() || chat.tokens.size() < end || !llama_memory_can_shift(mem)) return;
    const auto to = chat.tokens.begin() + static_cast<long>(end), from = to - static_cast<long>(block.size());
    if (!std::equal(block.begin(), block.end(), from)) return;
    const llama_pos at = static_cast<llama_pos>(end), n = static_cast<llama_pos>(block.size());
    if (!llama_memory_seq_rm(mem, 0, at - n, at)) return;
    llama_memory_seq_add(mem, 0, at, -1, -n);
    chat.tokens.erase(from, to);
}

std::string format_prompt(const char *tmpl, const std::string &system, const std::vector<std::string> &history, size_t skip, const std::string &question) {
    std::vector<llama_chat_message> msgs = {{"system", system.c_str()}};
    for (size_t i = skip; i < history.size(); ++i) msgs.push_back({i % 2 ? "assistant" : "user", history[i].c_str()});
    msgs.push_back({"user", question.c_str()});
    std::vector<char> buf(16384);
    int n = llama_chat_apply_template(tmpl, msgs.data(), msgs.size(), true, buf.data(), static_cast<int>(buf.size()));
    if (n > static_cast<int>(buf.size())) {
        require(n <= 512 * 1024, "Conversation too long.");
        buf.resize(static_cast<size_t>(n));
        n = llama_chat_apply_template(tmpl, msgs.data(), msgs.size(), true, buf.data(), static_cast<int>(buf.size()));
    }
    require(n > 0, "Model chat template could not be applied. Use a compatible instruction model.");
    return std::string(buf.data(), static_cast<size_t>(n));
}

std::vector<llama_token> tokenize(const llama_vocab *vocab, const std::string &text, bool add_special) {
    int n = -llama_tokenize(vocab, text.c_str(), static_cast<int32_t>(text.size()), nullptr, 0, add_special, true);
    require(n > 0 && n <= 1000000, "Tokenization failed.");
    std::vector<llama_token> out(static_cast<size_t>(n));
    require(llama_tokenize(vocab, text.c_str(), static_cast<int32_t>(text.size()), out.data(), n, add_special, true) == n, "Tokenization failed.");
    return out;
}

// Chooses one word after the other. The answer form is checked after the choice: most words fit by themselves, and checking one word is quick.
// Only when the chosen one leaves the form, the whole vocabulary is filtered (150,000 words, slow) and the choice is made again. So no word
// outside the form can come out, exactly as if all had been filtered first.
//
// The words she wrote last count a little less, so that she does not repeat herself. Digits are left out of that: a right number needs its digits
// again and again, and a small push is enough for a wrong one. For the same reason a digit is never drawn by chance: when the most probable next
// word is one, it is taken.
struct Chooser {
    SamplerPtr chain{nullptr, llama_sampler_free}, form{nullptr, llama_sampler_free};
    std::vector<llama_token_data> words;
    int filtered = 0;      // how often the slow way was needed
    const llama_vocab *vocab = nullptr;
    float repeat = 1.0f;
    std::vector<llama_token> recent; size_t turn = 0;      // the last 64 words she wrote, the oldest one at `turn`
    std::map<llama_token, bool> numbers;
    bool number(llama_token t) {      // nothing but digits (some models put a blank in front)?
        const auto known = numbers.find(t);
        if (known != numbers.end()) return known->second;
        char piece[24];
        const int n = llama_token_to_piece(vocab, t, piece, sizeof(piece), 0, true);
        bool only = n > 0 && n <= static_cast<int>(sizeof(piece)), some = false;
        for (int i = 0; only && i < n; ++i) { if (reckon::digit(piece[i])) some = true; else only = i == 0 && piece[i] == ' '; }
        return numbers[t] = only && some;
    }
    void wrote(llama_token t) {
        if (recent.size() < 64) recent.push_back(t); else { recent[turn] = t; turn = (turn + 1) % recent.size(); }
    }
    llama_token from(llama_token_data_array &p) {
        llama_sampler_apply(chain.get(), &p);
        require(p.selected >= 0 && static_cast<size_t>(p.selected) < p.size, "Sampling failed.");
        return p.data[p.selected].id;
    }
    llama_token_data_array all(const float *score) {
        for (size_t i = 0; i < words.size(); ++i) words[i] = {static_cast<llama_token>(i), score[i], 0.0f};
        if (repeat != 1.0f) for (size_t i = 0; i < recent.size(); ++i) {
            const auto t = static_cast<size_t>(recent[i]);
            if (t >= words.size() || number(recent[i]) || std::find(recent.begin(), recent.begin() + static_cast<long>(i), recent[i]) != recent.begin() + static_cast<long>(i)) continue;
            words[t].logit = words[t].logit <= 0 ? words[t].logit * repeat : words[t].logit / repeat;
        }
        return {words.data(), words.size(), -1, false};
    }
    llama_token free_word(const float *score, bool no_number) {
        std::vector<llama_token> banned;
        for (;;) {
            auto p = all(score);
            for (const llama_token t : banned) words[static_cast<size_t>(t)].logit = -INFINITY;
            size_t top = 0;
            for (size_t i = 1; i < words.size(); ++i) if (words[i].logit > words[top].logit) top = i;
            const llama_token word = number(static_cast<llama_token>(top)) ? static_cast<llama_token>(top) : from(p);
            if (!no_number || !number(word) || banned.size() > 63) return word;
            banned.push_back(word);
        }
    }
    llama_token choose(const float *score, bool no_number) {
        if (!form) { const llama_token word = free_word(score, no_number); llama_sampler_accept(chain.get(), word); wrote(word); return word; }
        auto p = all(score);
        llama_token word = from(p);
        llama_token_data one{word, 0.0f, 0.0f};
        llama_token_data_array alone{&one, 1, -1, false};
        llama_sampler_apply(form.get(), &alone);
        if (one.logit < 0.0f) { ++filtered; p = all(score); llama_sampler_apply(form.get(), &p); word = from(p); }   // refused words have the score -infinity
        llama_sampler_accept(form.get(), word);
        llama_sampler_accept(chain.get(), word); wrote(word);
        return word;
    }
};

// 1 / 3 = 0.333333333: do the digits behind the decimal mark only repeat now? The most probable next digit would then follow for ever.
bool endless(const std::string &s) {
    size_t from = s.size();
    while (from > 0 && reckon::digit(s[from - 1])) --from;
    if (s.size() - from < 9 || from < 2 || (s[from - 1] != '.' && s[from - 1] != ',') || !reckon::digit(s[from - 2])) return false;
    for (size_t p = 1; p <= 6; ++p) {
        const size_t n = (8 + p) / p * p;                     // whole repetitions with nine digits or more
        if (s.size() - from < n || (p == 1 && s.back() == '0')) continue;
        if (std::equal(s.end() - static_cast<long>(n - p), s.end(), s.end() - static_cast<long>(n))) return true;
    }
    return false;
}

// When she writes a program or a page again, most of it already stands in her question. The words that followed the last ones there are then
// good guesses for the next ones. This looks for the longest earlier place that ends like the text now (`next` is the newest word, not yet in
// the memory; at least four words must agree) and returns up to `most` words that came after it.
std::vector<llama_token> copy_guess(const std::vector<llama_token> &seen, llama_token next, size_t most) {
    const size_t n = seen.size();
    size_t best = 3, from = n;
    for (size_t j = n; j-- > 3;) {
        if (seen[j] != next) continue;
        size_t same = 1;
        while (same < 32 && same <= j && seen[j - same] == seen[n - same]) ++same;
        if (same > best) { best = same; from = j + 1; }
    }
    return std::vector<llama_token>(seen.begin() + static_cast<long>(from), seen.begin() + static_cast<long>(std::min(n, from + most)));
}

// think_budget: < 0 this model never thinks (nothing about it is added to the prompt), 0 suppress reasoning (where the template supports it),
// > 0 allow up to N reasoning tokens.
std::string generate(const std::string &path, const std::string &question, const std::vector<std::string> &history,
                     const std::string &system, size_t fixed_bytes, int threads, int batch_threads, int requested_tokens, int generation_seconds,
                     float temperature, int think_budget, int kv_budget_mb, const Notify &notify) {
    std::lock_guard<std::mutex> serial(engine_mutex);
    active_deadline.end = Clock::now() + std::chrono::seconds(150);
    soft_require(!stopped(&active_deadline), "Cancelled.");
    ensure_backend();
    const auto started = Clock::now();
    auto elapsed = [&] { return static_cast<long>(std::chrono::duration_cast<std::chrono::milliseconds>(Clock::now() - started).count()); };
    struct stat st{};
    require(stat(path.c_str(), &st) == 0 && S_ISREG(st.st_mode), "Model file missing.");
    const bool warm = chat.matches(path, st);
    notify("", 0, 0, elapsed(), warm, 0);
    if (!warm) load_model(chat, path, st, active_once.gentle);
    last_sureness = {}; last_work = {};
    auto *model = chat.model.get();
    auto *vocab = llama_model_get_vocab(model);
    const char *tmpl = llama_model_chat_template(model, nullptr);
    require(vocab && tmpl, "Model has no supported chat template. Use a compatible instruction model.");
    const bool can_think = think_budget >= 0 && template_thinks(tmpl);
    const bool can_cut = !llama_model_is_recurrent(model) && !llama_model_is_hybrid(model);     // the others cannot take words back out of their memory
    constexpr const char *direct = "<think>\n\n</think>\n\n";
    const int answer_budget = std::clamp(requested_tokens, 32, 2048);
    const int reasoning_budget = think_budget > 0 ? std::min(think_budget, 4096) : 0;
    int max_new = answer_budget + (can_think ? std::max(reasoning_budget, 64) : 0);

    // Drop complete oldest exchanges until the real tokenizer result fits with the output allowance.
    std::vector<llama_token> tokens;
    bool opens_reasoning = false;   // the template itself already opened "<think>" for the reply
    const int wanted_new = max_new;
    auto fit = [&](int n_ctx) -> size_t {   // returns the number of dropped history entries
        max_new = wanted_new;
        for (size_t skip = 0;; skip += 2) {
            std::string prompt = format_prompt(tmpl, system, history, std::min(skip, history.size()), question);
            const size_t tail = prompt.find_last_not_of(" \t\r\n");
            opens_reasoning = can_think && tail != std::string::npos && tail >= 6 && prompt.compare(tail - 6, 7, "<think>") == 0;
            // Qwen3-style templates: an empty reasoning block switches reasoning off for this reply.
            if (think_budget == 0 && can_think) { prompt += opens_reasoning ? "\n</think>\n\n" : direct; opens_reasoning = false; }
            tokens = tokenize(vocab, prompt, true);
            const int nt = static_cast<int>(tokens.size());
            if (nt + max_new + 8 <= n_ctx) return skip;
            if (skip >= history.size()) {
                soft_require(nt + 72 <= n_ctx, "Message is too long for the local context. Shorten it.");
                max_new = n_ctx - nt - 8;
                return skip;
            }
        }
    };
    auto whole = [&](int n) { try { return fit(n) == 0 && max_new == wanted_new; } catch (const SoftError &) { return false; } };   // nothing left out, the answer not shortened
    Memory kind = WIDE; int n_ctx = 0;
    do {
        // The quick kind of memory first. When the job does not fit into it, the one with the most room, before anything has to be left out.
        const bool wide = chat.only_wide || kv_bytes_per_token(model, KEYS) == 0;
        const Memory quick = wide ? WIDE : KEYS, roomy = wide ? WIDE : BOTH;
        auto ceiling = [&](Memory k) { return choose_context(model, kv_budget_mb, k); };
        // So little memory that even the smallest one is too big in the quick way: take the way that needs less.
        const bool tight = 1024 * kv_bytes_per_token(model, quick) > kv_budget_mb * 1048576LL;
        // Keep the existing context (and its cached tokens) while the whole conversation still fits and the
        // memory budget still allows it; otherwise size a new one from the budget.
        const bool had = bool(chat.ctx);
        if (had && (chat.memory == WIDE) == wide && chat.n_ctx <= ceiling(chat.memory) && whole(chat.n_ctx)) { kind = chat.memory; n_ctx = chat.n_ctx; }
        else {
            kind = !tight && whole(ceiling(quick)) ? quick : roomy; n_ctx = ceiling(kind);
            if (!had && whole(n_ctx)) {
                // Update 75: a fresh context is sized to the job, not always to the largest that fits: a short planning question
                // gets a small one (less memory, faster to set up), a long report the full one. Half as much again stays free,
                // so a conversation can go on for a while before a larger context is needed.
                const long long need = static_cast<long long>(tokens.size()) + max_new + 8;
                const int sized = static_cast<int>(std::min<long long>((need * 3 / 2 / 256 + 1) * 256, n_ctx));
                n_ctx = std::clamp(sized, std::min(2048, n_ctx), n_ctx);
            }
        }
        fit(n_ctx);
    } while (!ensure_chat_context(n_ctx, kind));
    last_work.memory = chat.memory;
    soft_require(!stopped(&active_deadline), cancelled.load() ? "Cancelled." : "Model preparation time limit reached. Try a smaller model.");
    ensure_pools(std::clamp(threads, 1, 8), std::clamp(batch_threads, 1, 8), active_once.gentle);

    // Reuse the longest common prefix already in KV memory; at least one token must be evaluated for logits.
    size_t reuse = 0;
    while (reuse < chat.tokens.size() && reuse < tokens.size() && chat.tokens[reuse] == tokens[reuse]) ++reuse;
    if (reuse == tokens.size()) --reuse;
    if (reuse < chat.tokens.size()) {
        auto *mem = llama_get_memory(chat.ctx.get());
        if (!llama_memory_seq_rm(mem, 0, static_cast<llama_pos>(reuse), -1)) { llama_memory_clear(mem, true); reuse = 0; }
        chat.tokens.resize(reuse);
    }
    // The fixed beginning: the words that the whole prompt and the prompt up to the end of the fixed text have in common.
    size_t fixed = 0;
    if (fixed_bytes > 0 && fixed_bytes <= system.size() && can_cut) {
        const std::string prompt = format_prompt(tmpl, system, {}, 0, question);
        const size_t at = prompt.find(system);
        if (at != std::string::npos) {
            const auto begin = tokenize(vocab, prompt.substr(0, at + fixed_bytes), true);
            while (fixed < begin.size() && fixed < tokens.size() && begin[fixed] == tokens[fixed]) ++fixed;
        }
    }
    const bool from_file = fixed >= 256 && fixed < tokens.size() && reuse < fixed;     // a shorter text is read quickly enough
    if (from_file) {
        const StartFile start(tokens, fixed, chat.memory);
        llama_memory_clear(llama_get_memory(chat.ctx.get()), true); chat.tokens.clear(); reuse = 0;
        if (start.read()) { chat.tokens.assign(tokens.begin(), tokens.begin() + static_cast<long>(fixed)); reuse = fixed; last_work.restored = static_cast<int>(fixed); }
    }
    const int nt = static_cast<int>(tokens.size());
    notify("", 1, nt, elapsed(), warm, static_cast<int>(reuse));
    active_deadline.end = Clock::now() + std::chrono::seconds(600);
    if (from_file && reuse < fixed) { evaluate(tokens, reuse, fixed); StartFile(tokens, fixed, chat.memory).write(); reuse = fixed; }
    evaluate(tokens, reuse, tokens.size());

    Chooser chooser; chooser.vocab = vocab;
    chooser.words.resize(static_cast<size_t>(llama_vocab_n_tokens(vocab)));
    chooser.chain.reset(llama_sampler_chain_init(llama_sampler_chain_default_params()));
    require(bool(chooser.chain), "Sampler initialization failed.");
    const float temp = std::clamp(std::isfinite(temperature) ? temperature : 0.7f, 0.0f, 1.5f);
    if (!active_grammar.empty()) {
        // An unusable grammar is skipped; the answer is then free text as before.
        chooser.form.reset(llama_sampler_init_grammar(vocab, active_grammar.c_str(), "root"));
        if (chooser.form) grammar_runs.fetch_add(1);
    }
    auto add = [&](llama_sampler *part) { llama_sampler_chain_add(chooser.chain.get(), part); };
    chooser.repeat = active_grammar.empty() ? 1.05f : 1.0f;
    add(llama_sampler_init_top_k(40));
    add(llama_sampler_init_top_p(temp <= 0.35f ? 0.9f : 0.95f, 1));
    add(llama_sampler_init_min_p(0.05f, 1));
    add(llama_sampler_init_temp(temp));
    add(llama_sampler_init_dist(active_once.seed ? active_once.seed : LLAMA_DEFAULT_SEED));

    active_deadline.end = Clock::now() + std::chrono::seconds(std::clamp(generation_seconds, 30, 1800));
    // When the template opened the reasoning block, the output starts inside it; mark that in the
    // returned text so the app can separate reasoning from the answer the same way in every case.
    std::string out = opens_reasoning ? "<think>\n" : "";
    int generated = 0, answer_tokens = 0, reasoning_tokens = 0, finish = 4;
    bool in_reasoning = opens_reasoning, reasoning_seen = opens_reasoning;
    size_t scan = 0;   // tag search restarts a few bytes before the newest piece
    long last = -1000;
    llama_pos pos = static_cast<llama_pos>(chat.tokens.size());
    // Guesses: words that are calculated together with the newest one because they will probably follow (copy_guess). Every word is still chosen
    // from its own scores, so a wrong guess costs time and never changes the text. ahead[0..used) came true; the scores of the next choice
    // stand in the row `row` of the last calculation (-1 = the last row).
    std::vector<llama_token> ahead; size_t used = 0; int row = -1;
    // Two guesses at most: up to three words in one step are calculated exactly like a single one, with more the engine takes another way and the last
    // digits differ, so a text could change. With 16 bits a single word takes another way as well: there nothing is guessed.
    const bool guessing = can_cut && chat.memory != WIDE; int misses = 0, pause = 0;
    auto forget = [&] {      // guesses that did not come true leave the memory again
        if (used < ahead.size()) {
            if (!llama_memory_seq_rm(llama_get_memory(chat.ctx.get()), 0, pos, -1)) return false;
            if (used == 0 && ++misses >= 2) pause = std::min(16 << std::min(misses - 2, 4), 256);      // a text that is new: guess less and less often
        } else if (!ahead.empty()) misses = 0;
        last_work.copied += static_cast<int>(used); last_work.guessed += static_cast<int>(ahead.size());
        ahead.clear(); used = 0;
        return true;
    };
    auto advance = [&](llama_token t, bool copy) -> bool {      // puts the chosen word into the memory and calculates the scores for the next one
        if (used < ahead.size() && ahead[used] == t) { row = static_cast<int>(++used); chat.tokens.push_back(t); ++pos; return true; }
        if (!forget() || static_cast<int>(pos) + 1 >= n_ctx) return false;
        if (pause > 0) --pause; else if (copy && guessing) ahead = copy_guess(chat.tokens, t, std::min<size_t>(2, static_cast<size_t>(std::max(0, n_ctx - static_cast<int>(pos) - 3))));
        llama_batch_ext_clear(chat.batch.get());
        for (size_t i = 0; i <= ahead.size(); ++i) {
            const int idx = llama_batch_ext_add_token(chat.batch.get(), 0, i ? ahead[i - 1] : t);
            const llama_pos at = pos + static_cast<llama_pos>(i);
            if (idx < 0 || !llama_batch_ext_set_pos(chat.batch.get(), idx, &at)) { ahead.clear(); return false; }
            llama_batch_ext_set_output_logits(chat.batch.get(), idx, true);
        }
        if (llama_process(chat.ctx.get(), LLAMA_PROCESS_TYPE_DECODE, chat.batch.get()) != 0) { ahead.clear(); return false; }
        chat.tokens.push_back(t); ++pos; row = 0;
        return true;
    };
    Sureness sure; size_t answer_from = 0;
    // The calculator (reckon.h): when a number stands behind an equals sign and the sum in front of it gives another one, the words from there on are
    // taken back and the right number is written. `number` = the place of a result that is not checked yet; until then nobody sees it, so what is seen
    // never changes.
    struct Mark { size_t bytes, words; int generated, answer, reasoning; Sureness sure; };
    std::vector<Mark> marks;      // where each of her last words began
    constexpr size_t none = std::string::npos;
    size_t number = none; const bool reckons = can_cut && !chooser.form; reckon::Notes sums;
    if (reckons) reckon::prepare(sums, question);
    enum Checked { SAME, CHANGED, FAILED };
    auto check_sum = [&](bool over) {      // over: no more text comes
        const auto r = reckon::behind(out, number, over);
        if (r.state == reckon::Result::WAIT) return SAME;
        size_t begin = number;
        const std::string right = r.state == reckon::Result::READY ? reckon::right(out, number, r, question, sums, begin) : std::string();
        number = none;
        size_t k = marks.size();
        while (k > 0 && marks[k - 1].bytes > begin) --k;
        if (right.empty() || k == 0) return SAME;
        const Mark from = marks[k - 1];
        const std::string text = out.substr(from.bytes, begin - from.bytes) + right + out.substr(r.end);
        const auto extra = tokenize(vocab, text, false);
        if (from.words + extra.size() + 4 >= static_cast<size_t>(n_ctx)) return SAME;
        if (!forget() || !llama_memory_seq_rm(llama_get_memory(chat.ctx.get()), 0, static_cast<llama_pos>(from.words), -1)) return FAILED;
        chat.tokens.resize(from.words); pos = static_cast<llama_pos>(from.words); marks.resize(k - 1);
        out.replace(from.bytes, none, text); scan = from.bytes > 8 ? from.bytes - 8 : 0; sure = from.sure; ++last_work.sums;
        const int n = static_cast<int>(extra.size());
        generated = from.generated + n; answer_tokens = from.answer + (in_reasoning ? 0 : n); reasoning_tokens = from.reasoning + (in_reasoning ? n : 0);
        for (const llama_token t : extra) { chooser.wrote(t); if (!advance(t, false)) return FAILED; }
        return CHANGED;
    };
    while (generated < max_new) {
        soft_require(!cancelled.load(), "Cancelled.");
        if (stopped(&active_deadline)) { finish = 5; break; }
        if (static_cast<int>(pos) + 2 >= n_ctx) { finish = 4; break; }
        const float *score = llama_get_logits_ith(chat.ctx.get(), row);
        require(score != nullptr, "The engine gave no scores.");
        const llama_token token = chooser.choose(score, !chooser.form && endless(out));
        if (llama_vocab_is_eog(vocab, token)) { finish = number != none && check_sum(true) == FAILED ? stopped(&active_deadline) ? 5 : 6 : 3; break; }
        if (reckons) { if (marks.size() > 255) marks.erase(marks.begin(), marks.begin() + 128); marks.push_back({out.size(), chat.tokens.size(), generated, answer_tokens, reasoning_tokens, sure}); }
        char piece[4096];
        const int n = llama_token_to_piece(vocab, token, piece, sizeof(piece), 0, true);
        if (n < 0 || n > static_cast<int>(sizeof(piece))) { finish = 6; break; }
        if (!in_reasoning) {
            const int count = llama_vocab_n_tokens(vocab);
            float top = -INFINITY, second = -INFINITY;
            for (int i = 0; i < count; ++i) { const float v = score[i]; if (v > top) { second = top; top = v; } else if (v > second) second = v; }
            double all = 0, spread = 0;       // words more than 20 below the best change the result by less than 0.0001
            for (int i = 0; i < count; ++i) { const float d = score[i] - top; if (d > -20.f) { const double q = std::exp(static_cast<double>(d)); all += q; spread -= static_cast<double>(d) * q; } }
            const double norm = std::log(all), own = static_cast<double>(score[token] - top) - norm;
            if (sure.n == 0) sure.first = norm + spread / all;
            sure.sum += own; sure.lowest = std::min(sure.lowest, own); sure.lead += static_cast<double>(top - second); ++sure.n;
            if (!sure.head_over && n > 0 && sentence_over(out, answer_from, piece[0])) sure.head_over = true;
            if (!sure.head_over) { sure.head_sum += own; sure.head_lowest = std::min(sure.head_lowest, own); ++sure.head; }
        }
        if (out.size() + static_cast<size_t>(n) > 64000) { finish = 7; break; }
        scan = out.size() > 8 ? out.size() - 8 : 0;
        const size_t fresh = out.size();
        out.append(piece, static_cast<size_t>(n)); ++generated;
        if (reckons && !sums.off && number == none && (number = reckon::begins(out, fresh)) != none && reckon::in_code(out)) number = none;
        const Checked checked = number == none ? SAME : check_sum(false);
        if (checked == FAILED) { finish = stopped(&active_deadline) ? 5 : 6; break; }
        // Reasoning detection: "<think>" opens, "</think>" closes (only the first block counts).
        if (!reasoning_seen && out.find("<think>", scan) != std::string::npos) { reasoning_seen = true; in_reasoning = true; }
        if (in_reasoning && out.find("</think>", scan) != std::string::npos) { in_reasoning = false; sure = {}; answer_from = out.size(); }     // only the answer counts
        else if (!reasoning_seen && out.find("</think>", scan) != std::string::npos) { reasoning_seen = true; reasoning_tokens += answer_tokens; answer_tokens = 0; }
        if (checked == SAME) { if (in_reasoning) ++reasoning_tokens; else ++answer_tokens; }
        const long now = elapsed();
        if (now - last >= 200) { notify(number == none ? out : out.substr(0, number - (out[number - 1] == '-' ? 1 : reckon::ends(out, number, "−") ? 3 : 0)), 2, generated, now, warm, static_cast<int>(reuse)); last = now; }
        if (checked == SAME && !advance(token, !in_reasoning)) { finish = stopped(&active_deadline) ? 5 : 6; break; }
        // Reasoning budget exhausted: close the block so the model answers within its answer budget.
        if (in_reasoning && reasoning_tokens >= std::max(reasoning_budget, 64)) {
            if (number != none && check_sum(true) == FAILED) { finish = stopped(&active_deadline) ? 5 : 6; break; }
            const std::string close = "\n</think>\n\n";
            auto extra = tokenize(vocab, close, false);
            if (static_cast<int>(pos) + static_cast<int>(extra.size()) + 2 >= n_ctx) { finish = 4; break; }
            out += close; in_reasoning = false; sure = {}; answer_from = out.size();
            bool closed = true; for (llama_token t : extra) closed = closed && advance(t, false);
            if (!closed) { finish = stopped(&active_deadline) ? 5 : 6; break; }
        }
        if (!in_reasoning && answer_tokens >= answer_budget) { finish = 4; break; }
    }
    soft_require(!cancelled.load(), "Cancelled.");
    if (!forget()) finish = 6;
    last_sureness = sure; last_work.filtered = chooser.filtered;
    if (think_budget == 0 && can_think && finish != 6) cut_block(tokenize(vocab, direct, false), tokens.size());
    // The answer is the text after the reasoning block; an unfinished block means there is no answer yet.
    const size_t close_at = reasoning_seen ? out.find("</think>") : std::string::npos;
    const std::string answer = !reasoning_seen ? out : close_at == std::string::npos ? std::string() : out.substr(close_at + 8);
    if (answer.find_first_not_of(" \t\r\n") == std::string::npos) {
        soft_require(!(reasoning_seen && finish == 5), "Time limit reached while the model was still thinking. Ask again for a direct answer.");
        soft_require(finish != 5, "Generation time limit reached before text appeared. Try a shorter prompt or smaller model.");
        require(finish != 6, "Local generation failed before text appeared. Try again or use a smaller model.");
        soft_require(false, "The model returned no usable text. Try again.");
    }
    notify(out, finish, generated, elapsed(), warm, static_cast<int>(reuse));
    if (finish == 6) release_all_locked();  // free suspect state after an engine error
    return out;
}

std::vector<float> embed_text(const std::string &path, const std::string &text, int threads) {
    std::lock_guard<std::mutex> serial(engine_mutex);
    active_deadline.end = Clock::now() + std::chrono::seconds(60);
    soft_require(!stopped(&active_deadline), "Cancelled.");
    ensure_backend();
    struct stat st{};
    require(stat(path.c_str(), &st) == 0 && S_ISREG(st.st_mode), "Embedding model file missing.");
    if (!embed.matches(path, st)) load_model(embed, path, st);
    auto *model = embed.model.get();
    if (!embed.ctx) {
        auto cp = llama_context_default_params();
        cp.n_ctx = 512; cp.n_batch = 512; cp.n_ubatch = 512; cp.n_seq_max = 1;
        cp.embeddings = true; cp.no_perf = true;
        cp.abort_callback = stopped; cp.abort_callback_data = &active_deadline;
        ContextPtr ctx(llama_init_from_model(model, cp), llama_free);
        require(bool(ctx), "Embedding context allocation failed.");
        require(llama_pooling_type(ctx.get()) != LLAMA_POOLING_TYPE_NONE && llama_pooling_type(ctx.get()) != LLAMA_POOLING_TYPE_RANK, "Not a sentence-embedding model.");
        BatchPtr batch(llama_batch_ext_init(ctx.get()), llama_batch_ext_free);
        require(bool(batch), "Batch allocation failed.");
        embed.ctx = std::move(ctx); embed.batch = std::move(batch); embed.n_ctx = 512;
    }
    llama_set_n_threads(embed.ctx.get(), std::clamp(threads, 1, 8), std::clamp(threads, 1, 8));
    auto tokens = tokenize(llama_model_get_vocab(model), text, true);
    require(!tokens.empty(), "Nothing to embed.");
    // Keep the final token (EOS for last-token pooling models such as Qwen3-Embedding) when truncating.
    if (tokens.size() > 512) { const llama_token last = tokens.back(); tokens.resize(512); tokens[511] = last; }
    auto *mem = llama_get_memory(embed.ctx.get());
    if (mem) llama_memory_clear(mem, true);
    llama_batch_ext_clear(embed.batch.get());
    for (size_t i = 0; i < tokens.size(); ++i) {
        const int idx = llama_batch_ext_add_token(embed.batch.get(), 0, tokens[i]);
        require(idx >= 0, "Batch preparation failed.");
        const llama_pos p = static_cast<llama_pos>(i);
        require(llama_batch_ext_set_pos(embed.batch.get(), idx, &p), "Batch position failed.");
        llama_batch_ext_set_output_embd(embed.batch.get(), idx, true);
    }
    const int ret = llama_process(embed.ctx.get(), LLAMA_PROCESS_TYPE_DECODE, embed.batch.get());
    soft_require(!cancelled.load(), "Cancelled.");
    require(ret == 0, "Embedding computation failed.");
    const float *e = llama_get_embeddings_seq(embed.ctx.get(), 0);
    require(e != nullptr, "Embedding output unavailable.");
    const int dim = llama_model_n_embd_out(model);
    require(dim > 0 && dim <= 8192, "Unexpected embedding size.");
    std::vector<float> v(e, e + dim);
    double norm = 0; for (float x : v) norm += static_cast<double>(x) * x;
    norm = std::sqrt(norm);
    require(norm > 0 && std::isfinite(norm), "Invalid embedding.");
    for (float &x : v) x = static_cast<float>(x / norm);
    return v;
}

std::string bytes(JNIEnv *env, jbyteArray value, int limit) {
    require(value != nullptr, "Missing input.");
    int n = env->GetArrayLength(value);
    require(n > 0 && n <= limit, "Input length not supported.");
    std::string s(static_cast<size_t>(n), '\0');
    env->GetByteArrayRegion(value, 0, n, reinterpret_cast<jbyte*>(s.data()));
    require(!env->ExceptionCheck() && s.find('\0') == std::string::npos, "Invalid input.");
    return s;
}

void throw_java(JNIEnv *env, const char *what) {
    if (!env->ExceptionCheck()) env->ThrowNew(env->FindClass("java/lang/IllegalStateException"), what);
}
}  // namespace

extern "C" JNIEXPORT void JNICALL Java_org_genesis_preview_NativeChat_resetCancel(JNIEnv *, jclass) { cancelled.store(false); }
extern "C" JNIEXPORT void JNICALL Java_org_genesis_preview_NativeChat_cancel(JNIEnv *, jclass) { cancelled.store(true); }
extern "C" JNIEXPORT void JNICALL Java_org_genesis_preview_NativeChat_setGrammar(JNIEnv *env, jclass, jbyteArray value) {
    std::string text; jsize n = value ? env->GetArrayLength(value) : 0;
    if (n > 0 && n <= 4096) { text.resize(static_cast<size_t>(n)); env->GetByteArrayRegion(value, 0, n, reinterpret_cast<jbyte*>(&text[0])); }
    std::lock_guard<std::mutex> g(grammar_mutex); pending_grammar.swap(text);
}
extern "C" JNIEXPORT void JNICALL Java_org_genesis_preview_NativeChat_setNext(JNIEnv *, jclass, jint seed, jboolean gentle) {
    std::lock_guard<std::mutex> g(grammar_mutex); pending_once.seed = static_cast<uint32_t>(seed); pending_once.gentle = gentle == JNI_TRUE;
}
extern "C" JNIEXPORT jfloatArray JNICALL Java_org_genesis_preview_NativeChat_sureness(JNIEnv *env, jclass) {
    Sureness s; { std::lock_guard<std::mutex> serial(engine_mutex); s = last_sureness; }
    if (s.n < 1) return nullptr;
    const double head = s.head ? s.head_sum / s.head : s.sum / s.n;
    const jfloat v[8] = {static_cast<jfloat>(s.sum / s.n), static_cast<jfloat>(s.first), static_cast<jfloat>(s.lowest), static_cast<jfloat>(s.lead / s.n), static_cast<jfloat>(s.n),
                         static_cast<jfloat>(head), static_cast<jfloat>(s.head ? s.head_lowest : s.lowest), static_cast<jfloat>(s.head ? s.head : s.n)};
    auto a = env->NewFloatArray(8); if (a) env->SetFloatArrayRegion(a, 0, 8, v); return a;
}
extern "C" JNIEXPORT jintArray JNICALL Java_org_genesis_preview_NativeChat_lastWork(JNIEnv *env, jclass) {
    Work w; { std::lock_guard<std::mutex> serial(engine_mutex); w = last_work; }
    const jint v[6] = {w.copied, w.guessed, w.filtered, w.memory, w.restored, w.sums};
    auto a = env->NewIntArray(6); if (a) env->SetIntArrayRegion(a, 0, 6, v); return a;
}
extern "C" JNIEXPORT jint JNICALL Java_org_genesis_preview_NativeChat_grammarRuns(JNIEnv *, jclass) { return grammar_runs.load(); }
extern "C" JNIEXPORT void JNICALL Java_org_genesis_preview_NativeChat_release(JNIEnv *, jclass) {
    std::lock_guard<std::mutex> serial(engine_mutex); release_all_locked();
}
extern "C" JNIEXPORT void JNICALL Java_org_genesis_preview_NativeChat_releaseEmbedding(JNIEnv *, jclass) {
    std::lock_guard<std::mutex> serial(engine_mutex); embed.release();
}
extern "C" JNIEXPORT jboolean JNICALL Java_org_genesis_preview_NativeChat_isCached(JNIEnv *env, jclass, jbyteArray value) {
    try { auto path = bytes(env, value, 4096); struct stat st{}; std::lock_guard<std::mutex> serial(engine_mutex);
        return stat(path.c_str(), &st) == 0 && chat.matches(path, st); } catch (...) { return false; }
}
extern "C" JNIEXPORT jint JNICALL Java_org_genesis_preview_NativeChat_cachedTokens(JNIEnv *, jclass) {
    std::lock_guard<std::mutex> serial(engine_mutex); return static_cast<jint>(chat.tokens.size());
}
extern "C" JNIEXPORT jint JNICALL Java_org_genesis_preview_NativeChat_contextTokens(JNIEnv *, jclass) {
    std::lock_guard<std::mutex> serial(engine_mutex); return static_cast<jint>(chat.n_ctx);
}
extern "C" JNIEXPORT jbyteArray JNICALL Java_org_genesis_preview_NativeChat_generate(JNIEnv *env, jclass, jbyteArray path, jbyteArray prompt, jobjectArray previous,
        jbyteArray system, jint fixed_bytes, jint threads, jint batch_threads, jint max_tokens, jint seconds, jfloat temperature, jint think_budget, jint kv_budget_mb, jobject listener) {
    try {
        std::vector<std::string> history;
        if (previous) {
            int n = env->GetArrayLength(previous); require(n <= 32 && n % 2 == 0, "Invalid conversation context.");
            for (int i = 0; i < n; ++i) { auto item = static_cast<jbyteArray>(env->GetObjectArrayElement(previous, i)); history.push_back(bytes(env, item, 32768)); env->DeleteLocalRef(item); }
        }
        jmethodID method = nullptr;
        if (listener) { auto cls = env->GetObjectClass(listener); method = env->GetMethodID(cls, "onProgress", "([BIIJZI)V"); env->DeleteLocalRef(cls); require(method != nullptr, "Progress callback unavailable."); }
        auto notify = [&](const std::string &text, int stage, int tokens, long millis, bool reused, int cached) {
            if (!listener) return;
            auto array = env->NewByteArray(static_cast<jsize>(text.size()));
            require(array != nullptr, "Progress allocation failed.");
            if (!text.empty()) env->SetByteArrayRegion(array, 0, static_cast<jsize>(text.size()), reinterpret_cast<const jbyte*>(text.data()));
            env->CallVoidMethod(listener, method, array, static_cast<jint>(stage), static_cast<jint>(tokens), static_cast<jlong>(millis), static_cast<jboolean>(reused), static_cast<jint>(cached));
            env->DeleteLocalRef(array); require(!env->ExceptionCheck(), "Progress callback failed.");
        };
        { std::lock_guard<std::mutex> g(grammar_mutex); active_grammar.clear(); active_grammar.swap(pending_grammar); active_once = pending_once; pending_once = Once{}; }
        struct Clear { ~Clear() { active_grammar.clear(); active_once = Once{}; } } clear_grammar;
        auto out = generate(bytes(env, path, 4096), bytes(env, prompt, 65536), history, bytes(env, system, 32768), static_cast<size_t>(std::max(0, static_cast<int>(fixed_bytes))), threads, batch_threads,
                            max_tokens, seconds, temperature, think_budget, kv_budget_mb, notify);
        auto a = env->NewByteArray(static_cast<jsize>(out.size()));
        if (a) env->SetByteArrayRegion(a, 0, static_cast<jsize>(out.size()), reinterpret_cast<const jbyte*>(out.data()));
        return a;
    } catch (const SoftError &e) {
        // Weights stay usable; the KV state is unknown after an interrupted evaluation.
        { std::lock_guard<std::mutex> serial(engine_mutex); chat.drop_context(); }
        throw_java(env, e.what()); return nullptr;
    } catch (const std::exception &e) {
        { std::lock_guard<std::mutex> serial(engine_mutex); release_all_locked(); }
        throw_java(env, e.what()); return nullptr;
    } catch (...) {
        { std::lock_guard<std::mutex> serial(engine_mutex); release_all_locked(); }
        throw_java(env, "Native inference failed."); return nullptr;
    }
}
extern "C" JNIEXPORT jfloatArray JNICALL Java_org_genesis_preview_NativeChat_embed(JNIEnv *env, jclass, jbyteArray path, jbyteArray text, jint threads) {
    try {
        auto v = embed_text(bytes(env, path, 4096), bytes(env, text, 8192), threads);
        auto a = env->NewFloatArray(static_cast<jsize>(v.size()));
        if (a) env->SetFloatArrayRegion(a, 0, static_cast<jsize>(v.size()), v.data());
        return a;
    } catch (const SoftError &e) {
        throw_java(env, e.what()); return nullptr;
    } catch (const std::exception &e) {
        { std::lock_guard<std::mutex> serial(engine_mutex); embed.release(); }
        throw_java(env, e.what()); return nullptr;
    } catch (...) {
        { std::lock_guard<std::mutex> serial(engine_mutex); embed.release(); }
        throw_java(env, "Embedding failed."); return nullptr;
    }
}
