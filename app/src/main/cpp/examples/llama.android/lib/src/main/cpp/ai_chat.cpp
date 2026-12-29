#include <android/log.h>
#include <jni.h>
#include <algorithm>
#include <atomic>
#include <iomanip>
#include <cmath>
#include <string>
#include <unistd.h>
#include <cstdlib>
#include <cstring>
#include <sampling.h>

#include "logging.h"
#include "chat.h"
#include "common.h"
#include "llama.h"
#include "mtmd.h"
#include "mtmd-helper.h"

template<class T>
static std::string join(const std::vector<T> &values, const std::string &delim) {
    std::ostringstream str;
    for (size_t i = 0; i < values.size(); i++) {
        str << values[i];
        if (i < values.size() - 1) { str << delim; }
    }
    return str.str();
}

/**
 * LLama resources: context, model, batch and sampler
 */
constexpr int   N_THREADS_MIN           = 2;
constexpr int   N_THREADS_MAX           = 4;
constexpr int   N_THREADS_HEADROOM      = 2;

constexpr int   DEFAULT_CONTEXT_SIZE    = 8192;
constexpr int   OVERFLOW_HEADROOM       = 4;
constexpr int   BATCH_SIZE              = 512;
constexpr float DEFAULT_SAMPLER_TEMP    = 0.3f;

static llama_model                      * g_model;
static llama_context                    * g_context;
static llama_batch                        g_batch;
static common_chat_templates_ptr          g_chat_templates;
static common_sampler                   * g_sampler;

/** Image and audio encoder of a multimodal model; empty for a text-only one. */
static mtmd::context_ptr                  g_media;

/** Raised from another thread to abandon the prompt or image being processed. */
static std::atomic<bool>                  g_interrupted{false};

/** Result codes shared with InferenceEngineImpl. */
constexpr int   RESULT_OK               = 0;
constexpr int   RESULT_DECODE_FAILED    = 2;
constexpr int   RESULT_CONTEXT_FULL     = 3;
constexpr int   RESULT_MEDIA_UNREADABLE = 4;
constexpr int   RESULT_MEDIA_UNSUPPORTED = 5;

/** Bits returned by mediaSupport(). */
constexpr int   MEDIA_VISION            = 1;
constexpr int   MEDIA_AUDIO             = 2;

extern "C"
JNIEXPORT void JNICALL
Java_com_arm_aichat_internal_InferenceEngineImpl_init(JNIEnv *env, jobject /*unused*/, jstring nativeLibDir) {
    // Set llama log handler to Android
    llama_log_set(aichat_android_log_callback, nullptr);
    mtmd_helper_log_set(aichat_android_log_callback, nullptr);

    // Loading all CPU backend variants
    const auto *path_to_backend = env->GetStringUTFChars(nativeLibDir, 0);
    LOGi("Loading backends from %s", path_to_backend);
    ggml_backend_load_all_from_path(path_to_backend);
    env->ReleaseStringUTFChars(nativeLibDir, path_to_backend);

    // Initialize backends
    llama_backend_init();
    LOGi("Backend initiated; Log handler set.");
}

extern "C"
JNIEXPORT jint JNICALL
Java_com_arm_aichat_internal_InferenceEngineImpl_load(JNIEnv *env, jobject, jstring jmodel_path) {
    llama_model_params model_params = llama_model_default_params();

    const auto *model_path = env->GetStringUTFChars(jmodel_path, 0);
    LOGd("%s: Loading model from: \n%s\n", __func__, model_path);

    auto *model = llama_model_load_from_file(model_path, model_params);
    env->ReleaseStringUTFChars(jmodel_path, model_path);
    if (!model) {
        return 1;
    }
    g_model = model;
    return 0;
}

static int worker_threads() {
    return std::max(N_THREADS_MIN, std::min(N_THREADS_MAX,
                                            (int) sysconf(_SC_NPROCESSORS_ONLN) -
                                            N_THREADS_HEADROOM));
}

static llama_context *init_context(llama_model *model, const int n_ctx = DEFAULT_CONTEXT_SIZE) {
    if (!model) {
        LOGe("%s: model cannot be null", __func__);
        return nullptr;
    }

    // Multi-threading setup
    const int n_threads = worker_threads();
    LOGi("%s: Using %d threads", __func__, n_threads);

    // Context parameters setup
    llama_context_params ctx_params = llama_context_default_params();
    const int trained_context_size = llama_model_n_ctx_train(model);
    if (n_ctx > trained_context_size) {
        LOGw("%s: Model was trained with only %d context size! Enforcing %d context size...",
             __func__, trained_context_size, n_ctx);
    }
    ctx_params.n_ctx = n_ctx;
    ctx_params.n_batch = BATCH_SIZE;
    ctx_params.n_ubatch = BATCH_SIZE;
    ctx_params.n_threads = n_threads;
    ctx_params.n_threads_batch = n_threads;
    ctx_params.abort_callback = [](void *) { return g_interrupted.load(); };
    auto *context = llama_init_from_model(g_model, ctx_params);
    if (context == nullptr) {
        LOGe("%s: llama_new_context_with_model() returned null)", __func__);
    }
    return context;
}

static common_sampler *new_sampler(float temp) {
    common_params_sampling sparams;
    sparams.temp = temp;
    return common_sampler_init(g_model, sparams);
}

/** Sampling temperature, kept across model loads because it is a user setting. */
static float g_sampler_temp = DEFAULT_SAMPLER_TEMP;

/**
 * Replaces the sampler so the next token already follows the new temperature; unlike the
 * reasoning controls this leaves the prompt untouched, so nothing has to be re-primed.
 */
extern "C"
JNIEXPORT void JNICALL
Java_com_arm_aichat_internal_InferenceEngineImpl_setTemperature(JNIEnv * /*env*/,
                                                                jobject /*unused*/,
                                                                jfloat temperature) {
    g_sampler_temp = temperature;
    LOGi("%s: temperature = %.2f", __func__, (double) g_sampler_temp);
    if (!g_model || !g_sampler) {
        return;
    }
    common_sampler_free(g_sampler);
    g_sampler = new_sampler(g_sampler_temp);
}

static int model_meta_int(const char *suffix, const int fallback) {
    char arch[64];
    if (llama_model_meta_val_str(g_model, "general.architecture", arch, sizeof(arch)) < 0) {
        return fallback;
    }
    char value[32];
    const std::string key = std::string(arch) + suffix;
    if (llama_model_meta_val_str(g_model, key.c_str(), value, sizeof(value)) < 0) {
        return fallback;
    }
    const int parsed = atoi(value);
    return parsed > 0 ? parsed : fallback;
}

/**
 * Context for a multimodal model. One photo takes several hundred tokens, so the size chosen
 * for text chats is too tight. That size assumes ASSUMED_KV_BYTES per token, while the small
 * models used for photos and speech usually need far less, so the same memory is spent on a
 * longer context instead.
 */
static int media_context_size(const int text_n_ctx) {
    constexpr int64_t ASSUMED_KV_BYTES = 120 * 1024; // DeviceFitPolicy.KV_BYTES_PER_TOKEN
    constexpr int     MIN_MEDIA_CTX    = 2048;
    constexpr int     CTX_STEP         = 256;

    const int n_head   = std::max(1, llama_model_n_head(g_model));
    const int head_dim = model_meta_int(".attention.key_length", llama_model_n_embd(g_model) / n_head);
    // Keys and values, two bytes each, for every layer.
    const int64_t kv_bytes = std::max<int64_t>(1, (int64_t) llama_model_n_layer(g_model)
                                                  * llama_model_n_head_kv(g_model) * head_dim * 4);

    int64_t n_ctx = ASSUMED_KV_BYTES * text_n_ctx / kv_bytes / CTX_STEP * CTX_STEP;
    n_ctx = std::min<int64_t>(n_ctx, std::min(DEFAULT_CONTEXT_SIZE, llama_model_n_ctx_train(g_model)));
    n_ctx = std::max<int64_t>(n_ctx, std::max(MIN_MEDIA_CTX, text_n_ctx));
    LOGi("%s: %d tokens (%d KB of KV cache each)", __func__, (int) n_ctx, (int) (kv_bytes / 1024));
    return (int) n_ctx;
}

/**
 * Lets the user stop the encoder, which has no abort callback of its own. The scheduler asks
 * where to pause ({@code ask}) and then whether to go on; pausing after the heavy operations
 * costs nothing noticeable. The unfinished result is thrown away by the decoder's own check.
 */
static bool continue_encoding(ggml_tensor *node, const bool ask, void * /*user_data*/) {
    if (ask) {
        return node->op == GGML_OP_MUL_MAT || node->op == GGML_OP_FLASH_ATTN_EXT;
    }
    return !g_interrupted.load();
}

/** Failing here is not fatal: the model still answers text, it just cannot see or hear. */
static void init_media(const char *projector_path) {
    mtmd_context_params params = mtmd_context_params_default();
    params.use_gpu       = false;
    params.print_timings = false;
    params.n_threads     = worker_threads();
    params.warmup        = false;
    params.cb_eval       = continue_encoding;

    // Encoding time grows with the square of the image's token count. At this limit a printed
    // page is still read without mistakes, while twice as many tokens take a mid-range tablet
    // minutes. Gemma sets its own lower limit, which must not be raised: it decodes an image
    // in one piece.
    constexpr int IMAGE_MAX_TOKENS = 512;
    char arch[64] = "";
    llama_model_meta_val_str(g_model, "general.architecture", arch, sizeof(arch));
    if (strncmp(arch, "gemma", 5) != 0) {
        params.image_max_tokens = IMAGE_MAX_TOKENS;
    }

    g_media.reset(mtmd_init_from_file(projector_path, g_model, params));
    if (!g_media) {
        LOGw("%s: Cannot load the projector %s", __func__, projector_path);
    }
}

/** @param jprojector_path the model's mmproj file, or an empty string for a text-only model. */
extern "C"
JNIEXPORT jint JNICALL
Java_com_arm_aichat_internal_InferenceEngineImpl_prepare(JNIEnv *env, jobject /*unused*/,
                                                         jint n_ctx, jstring jprojector_path) {
    // The KV cache scales linearly with the context, and on a 4 GB phone the default 8192
    // costs close to a gigabyte on its own — more than the weights of a small quantised
    // model. The caller sizes it from the device; 0 keeps the built-in default.
    int context_size = n_ctx > 0 ? n_ctx : DEFAULT_CONTEXT_SIZE;

    const auto *projector_path = env->GetStringUTFChars(jprojector_path, nullptr);
    if (projector_path != nullptr && projector_path[0] != '\0') {
        init_media(projector_path);
        if (g_media) { context_size = media_context_size(context_size); }
    }
    env->ReleaseStringUTFChars(jprojector_path, projector_path);

    auto *context = init_context(g_model, context_size);
    if (!context) {
        g_media.reset();
        return 1;
    }
    g_context = context;
    g_batch = llama_batch_init(BATCH_SIZE, 0, 1);
    g_chat_templates = common_chat_templates_init(g_model, "");
    g_sampler = new_sampler(g_sampler_temp);
    return 0;
}

/** Tokens of context actually allocated, which may differ from what prepare() was asked for. */
extern "C"
JNIEXPORT jint JNICALL
Java_com_arm_aichat_internal_InferenceEngineImpl_contextSize(JNIEnv * /*env*/, jobject /*unused*/) {
    return g_context ? (jint) llama_n_ctx(g_context) : 0;
}

extern "C"
JNIEXPORT jint JNICALL
Java_com_arm_aichat_internal_InferenceEngineImpl_mediaSupport(JNIEnv * /*env*/, jobject /*unused*/) {
    if (!g_media) { return 0; }
    return (mtmd_support_vision(g_media.get()) ? MEDIA_VISION : 0)
           | (mtmd_support_audio(g_media.get()) ? MEDIA_AUDIO : 0);
}

/** Safe to call from any thread while another one is busy in here. */
extern "C"
JNIEXPORT void JNICALL
Java_com_arm_aichat_internal_InferenceEngineImpl_setInterrupted(JNIEnv * /*env*/, jobject /*unused*/,
                                                                jboolean interrupted) {
    g_interrupted.store(interrupted == JNI_TRUE);
}

static std::string get_backend() {
    std::vector<std::string> backends;
    for (size_t i = 0; i < ggml_backend_reg_count(); i++) {
        auto *reg = ggml_backend_reg_get(i);
        std::string name = ggml_backend_reg_name(reg);
        if (name != "CPU") {
            backends.push_back(ggml_backend_reg_name(reg));
        }
    }
    return backends.empty() ? "CPU" : join(backends, ",");
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_arm_aichat_internal_InferenceEngineImpl_systemInfo(JNIEnv *env, jobject /*unused*/) {
    return env->NewStringUTF(llama_print_system_info());
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_arm_aichat_internal_InferenceEngineImpl_benchModel(JNIEnv *env, jobject /*unused*/, jint pp, jint tg,
                                                      jint pl, jint nr) {
    auto *context = init_context(g_model, pp);
    if (!context) {
        const auto *const err_msg = "Fail to init_context! Bench aborted.";
        LOGe(err_msg);
        return env->NewStringUTF(err_msg);
    }

    auto pp_avg = 0.0;
    auto tg_avg = 0.0;
    auto pp_std = 0.0;
    auto tg_std = 0.0;

    const uint32_t n_ctx = llama_n_ctx(context);
    LOGi("n_ctx = %d", n_ctx);

    int i, j;
    int nri;
    for (nri = 0; nri < nr; nri++) {
        LOGi("Benchmark prompt processing (pp = %d)", pp);

        common_batch_clear(g_batch);

        const int n_tokens = pp;
        for (i = 0; i < n_tokens; i++) {
            common_batch_add(g_batch, 0, i, {0}, false);
        }

        g_batch.logits[g_batch.n_tokens - 1] = true;
        llama_memory_clear(llama_get_memory(context), false);

        const auto t_pp_start = ggml_time_us();
        if (llama_decode(context, g_batch) != 0) {
            LOGe("llama_decode() failed during prompt processing");
        }
        const auto t_pp_end = ggml_time_us();

        // bench text generation

        LOGi("Benchmark text generation (tg = %d)", tg);

        llama_memory_clear(llama_get_memory(context), false);
        const auto t_tg_start = ggml_time_us();
        for (i = 0; i < tg; i++) {
            common_batch_clear(g_batch);
            for (j = 0; j < pl; j++) {
                common_batch_add(g_batch, 0, i, {j}, true);
            }

            if (llama_decode(context, g_batch) != 0) {
                LOGe("llama_decode() failed during text generation");
            }
        }
        const auto t_tg_end = ggml_time_us();

        llama_memory_clear(llama_get_memory(context), false);

        const auto t_pp = double(t_pp_end - t_pp_start) / 1000000.0;
        const auto t_tg = double(t_tg_end - t_tg_start) / 1000000.0;

        const auto speed_pp = double(pp) / t_pp;
        const auto speed_tg = double(pl * tg) / t_tg;

        pp_avg += speed_pp;
        tg_avg += speed_tg;

        pp_std += speed_pp * speed_pp;
        tg_std += speed_tg * speed_tg;

        LOGi("pp %f t/s, tg %f t/s", speed_pp, speed_tg);
    }

    llama_free(context);

    pp_avg /= double(nr);
    tg_avg /= double(nr);

    if (nr > 1) {
        pp_std = sqrt(pp_std / double(nr - 1) - pp_avg * pp_avg * double(nr) / double(nr - 1));
        tg_std = sqrt(tg_std / double(nr - 1) - tg_avg * tg_avg * double(nr) / double(nr - 1));
    } else {
        pp_std = 0;
        tg_std = 0;
    }

    char model_desc[128];
    llama_model_desc(g_model, model_desc, sizeof(model_desc));

    const auto model_size = double(llama_model_size(g_model)) / 1024.0 / 1024.0 / 1024.0;
    const auto model_n_params = double(llama_model_n_params(g_model)) / 1e9;

    const auto backend = get_backend();
    std::stringstream result;
    result << std::setprecision(3);
    result << "| model | size | params | backend | test | t/s |\n";
    result << "| --- | --- | --- | --- | --- | --- |\n";
    result << "| " << model_desc << " | " << model_size << "GiB | " << model_n_params << "B | "
           << backend << " | pp " << pp << " | " << pp_avg << " ± " << pp_std << " |\n";
    result << "| " << model_desc << " | " << model_size << "GiB | " << model_n_params << "B | "
           << backend << " | tg " << tg << " | " << tg_avg << " ± " << tg_std << " |\n";
    return env->NewStringUTF(result.str().c_str());
}


/**
 * Completion loop's long-term states:
 * - chat management
 * - position tracking
 */
constexpr const char *ROLE_SYSTEM       = "system";
constexpr const char *ROLE_USER         = "user";
constexpr const char *ROLE_ASSISTANT    = "assistant";

static std::vector<common_chat_msg> chat_msgs;
static llama_pos system_prompt_position;
static llama_pos current_position;
/** Context cells taken. Equals [current_position] except for models with M-RoPE, where an image
 *  occupies more cells than positions. */
static int       used_cells;

static void reset_long_term_states(const bool clear_kv_cache = true) {
    chat_msgs.clear();
    system_prompt_position = 0;
    current_position = 0;
    used_cells = 0;

    if (clear_kv_cache)
        llama_memory_clear(llama_get_memory(g_context), false);
}

/**
 * TODO-hyin: implement sliding-window version as a better alternative
 *
 * Context shifting by discarding the older half of the tokens appended after system prompt:
 * - take the [system_prompt_position] first tokens from the original prompt
 * - take half of the last (system_prompt_position - system_prompt_position) tokens
 * - recompute the logits in batches
 */
static void shift_context() {
    const int n_discard = (current_position - system_prompt_position) / 2;
    LOGi("%s: Discarding %d tokens", __func__, n_discard);
    llama_memory_seq_rm(llama_get_memory(g_context), 0, system_prompt_position, system_prompt_position + n_discard);
    llama_memory_seq_add(llama_get_memory(g_context), 0, system_prompt_position + n_discard, current_position, -n_discard);
    current_position -= n_discard;
    used_cells -= n_discard;
    LOGi("%s: Context shifting done! Current position: %d", __func__, current_position);
}

/**
 * Makes sure [n_tokens] more fit, discarding old turns when the model allows it.
 *
 * A multimodal conversation is never shifted: the discarded half would usually be the photo or
 * the recording itself, and the model would go on inventing the rest of the text.
 */
static bool make_room(const int n_tokens) {
    const int limit = (int) llama_n_ctx(g_context) - OVERFLOW_HEADROOM;
    while (used_cells + n_tokens > limit) {
        const bool can_shift = !g_media && llama_memory_can_shift(llama_get_memory(g_context));
        if (!can_shift || (current_position - system_prompt_position) / 2 <= 0) {
            LOGw("%s: No room for %d tokens: %d of %d taken", __func__, n_tokens, used_cells, limit);
            return false;
        }
        shift_context();
    }
    return true;
}

/**
 * Reasoning controls, passed to the chat template on every turn:
 * - [g_enable_thinking] is the `enable_thinking` variable the Qwen and DeepSeek templates read;
 *   when false they close an empty scratchpad for the model, which suppresses it.
 * - [g_reasoning_effort] is the `reasoning_effort` keyword argument of templates that grade
 *   how long to think (gpt-oss and friends); empty leaves the template's own default in place.
 *
 * Both change the rendered system prompt, so the caller has to re-prime the conversation.
 */
static bool        g_enable_thinking = true;
static std::string g_reasoning_effort;

static std::string strip_reasoning(const std::string &content) {
    static const std::vector<std::pair<std::string, std::string>> tags = {
            {"<think>",     "</think>"},
            {"<thinking>",  "</thinking>"},
            {"<reasoning>", "</reasoning>"},
    };

    std::string result = content;
    for (const auto &tag: tags) {
        for (size_t open = result.find(tag.first); open != std::string::npos;
             open = result.find(tag.first)) {
            const size_t close = result.find(tag.second, open + tag.first.size());
            if (close == std::string::npos) {
                // Unterminated scratchpad: everything after it was thinking, too.
                result.erase(open);
                break;
            }
            result.erase(open, close + tag.second.size() - open);
        }
    }
    return string_strip(result);
}

static std::string apply_chat_template(const std::vector<common_chat_msg> &msgs,
                                       const bool add_generation_prompt) {
    common_chat_templates_inputs inputs;
    inputs.messages = msgs;
    inputs.add_generation_prompt = add_generation_prompt;
    inputs.use_jinja = true;
    inputs.enable_thinking = g_enable_thinking;

    const auto *vocab = llama_model_get_vocab(g_model);
    inputs.add_bos = llama_vocab_get_add_bos(vocab);
    inputs.add_eos = llama_vocab_get_add_eos(vocab);

    if (!g_reasoning_effort.empty()) {
        // Template keyword arguments are parsed as JSON, hence the quotes around the value.
        inputs.chat_template_kwargs["reasoning_effort"] = "\"" + g_reasoning_effort + "\"";
    }
    return common_chat_templates_apply(g_chat_templates.get(), inputs).prompt;
}

/**
 * The text [new_msg] appends to the prompt of the conversation so far.
 *
 * This mirrors common_chat_format_single(), which cannot be used directly because it takes no
 * template keyword arguments and the reasoning effort is one. Only the suffix is returned
 * because the earlier turns are already in the KV cache; a template that rewrites its history
 * instead of appending to it breaks that assumption, so such a template falls back to the
 * built-in formatter rather than feeding the model a misaligned prompt.
 */
static std::string format_new_message(const common_chat_msg &new_msg,
                                      const bool add_generation_prompt) {
    try {
        const std::string past = chat_msgs.empty() ? "" : apply_chat_template(chat_msgs, false);

        std::vector<common_chat_msg> whole_msgs = chat_msgs;
        whole_msgs.push_back(new_msg);
        const std::string whole = apply_chat_template(whole_msgs, add_generation_prompt);

        if (whole.size() >= past.size() && whole.compare(0, past.size(), past) == 0) {
            return whole.substr(past.size());
        }
        LOGw("%s: Template rewrites earlier turns! Falling back to the built-in formatter.",
             __func__);
    } catch (const std::exception &error) {
        LOGw("%s: Jinja template failed (%s)! Falling back to the built-in formatter.",
             __func__, error.what());
    }
    return common_chat_format_single(g_chat_templates.get(), chat_msgs, new_msg,
                                    add_generation_prompt, /* use_jinja */ false);
}

static std::string chat_add_and_format(const std::string &role, const std::string &content) {
    common_chat_msg new_msg;
    new_msg.role = role;
    // The scratchpad is dropped from the history: templates render it inconsistently once the
    // turn is over, and it costs several times more context than the answer it led to.
    new_msg.content = role == ROLE_ASSISTANT ? strip_reasoning(content) : content;

    auto formatted = format_new_message(new_msg, role == ROLE_USER);
    chat_msgs.push_back(new_msg);
    LOGi("%s: Formatted and added %s message: \n%s\n", __func__, role.c_str(), formatted.c_str());
    return formatted;
}

/**
 * Completion loop's short-term states:
 * - stop generation position
 * - token chars caching
 * - current assistant message being generated
 */
static llama_pos stop_generation_position;
static std::string cached_token_chars;
static std::ostringstream assistant_ss;

static void reset_short_term_states() {
    stop_generation_position = 0;
    cached_token_chars.clear();
    assistant_ss.str("");
}

/** Appends [tokens] to the conversation, advancing the position. */
static int decode_tokens_in_batches(
        llama_context *context,
        llama_batch &batch,
        const llama_tokens &tokens,
        const bool compute_last_logit = false) {
    if (!make_room((int) tokens.size())) {
        return RESULT_CONTEXT_FULL;
    }
    // Process tokens in batches using the global batch
    LOGd("%s: Decode %d tokens starting at position %d", __func__, (int) tokens.size(), current_position);
    for (int i = 0; i < (int) tokens.size(); i += BATCH_SIZE) {
        const int cur_batch_size = std::min((int) tokens.size() - i, BATCH_SIZE);
        common_batch_clear(batch);
        LOGv("%s: Preparing a batch size of %d starting at: %d", __func__, cur_batch_size, i);

        // Add tokens to the batch with proper positions
        for (int j = 0; j < cur_batch_size; j++) {
            const bool want_logit = compute_last_logit && (i + j == (int) tokens.size() - 1);
            common_batch_add(batch, tokens[i + j], current_position + j, {0}, want_logit);
        }

        // Decode this batch
        const int decode_result = llama_decode(context, batch);
        if (decode_result) {
            LOGe("%s: llama_decode failed w/ %d", __func__, decode_result);
            return RESULT_DECODE_FAILED;
        }
        current_position += cur_batch_size;
        used_cells += cur_batch_size;
    }
    return RESULT_OK;
}

extern "C"
JNIEXPORT void JNICALL
Java_com_arm_aichat_internal_InferenceEngineImpl_setReasoning(
        JNIEnv *env,
        jobject /*unused*/,
        jboolean enable_thinking,
        jstring jeffort
) {
    g_enable_thinking = enable_thinking == JNI_TRUE;

    const auto *effort = env->GetStringUTFChars(jeffort, nullptr);
    g_reasoning_effort = effort == nullptr ? "" : effort;
    env->ReleaseStringUTFChars(jeffort, effort);

    LOGi("%s: thinking = %d, effort = `%s`", __func__, (int) g_enable_thinking,
         g_reasoning_effort.c_str());
}

/**
 * The model's own chat template, so the caller can tell which reasoning controls it honours.
 * Empty when no model is prepared.
 */
extern "C"
JNIEXPORT jstring JNICALL
Java_com_arm_aichat_internal_InferenceEngineImpl_chatTemplate(JNIEnv *env, jobject /*unused*/) {
    if (!g_chat_templates) {
        return env->NewStringUTF("");
    }
    return env->NewStringUTF(common_chat_templates_source(g_chat_templates.get()).c_str());
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_arm_aichat_internal_InferenceEngineImpl_supportsThinkingToggle(JNIEnv * /*env*/,
                                                                       jobject /*unused*/) {
    if (!g_chat_templates) {
        return JNI_FALSE;
    }
    try {
        return common_chat_templates_support_enable_thinking(g_chat_templates.get())
               ? JNI_TRUE : JNI_FALSE;
    } catch (const std::exception &error) {
        LOGw("%s: Cannot render the template (%s)", __func__, error.what());
        return JNI_FALSE;
    }
}

extern "C"
JNIEXPORT jint JNICALL
Java_com_arm_aichat_internal_InferenceEngineImpl_processSystemPrompt(
        JNIEnv *env,
        jobject /*unused*/,
        jstring jsystem_prompt
) {
    // Reset long-term & short-term states
    reset_long_term_states();
    reset_short_term_states();

    // Obtain system prompt from JEnv
    const auto *system_prompt = env->GetStringUTFChars(jsystem_prompt, nullptr);
    LOGd("%s: System prompt received: \n%s", __func__, system_prompt);
    if (system_prompt == nullptr || system_prompt[0] == '\0') {
        // Text recognition and transcription models are trained without one.
        env->ReleaseStringUTFChars(jsystem_prompt, system_prompt);
        return RESULT_OK;
    }
    std::string formatted_system_prompt(system_prompt);

    // Format system prompt if applicable
    const bool has_chat_template = common_chat_templates_was_explicit(g_chat_templates.get());
    if (has_chat_template) {
        formatted_system_prompt = chat_add_and_format(ROLE_SYSTEM, system_prompt);
    }
    env->ReleaseStringUTFChars(jsystem_prompt, system_prompt);

    // Tokenize system prompt
    const auto system_tokens = common_tokenize(g_context, formatted_system_prompt,
                                               has_chat_template, has_chat_template);
    for (auto id: system_tokens) {
        LOGv("token: `%s`\t -> `%d`", common_token_to_piece(g_context, id).c_str(), id);
    }

    // Decode system tokens in batches
    const int result = decode_tokens_in_batches(g_context, g_batch, system_tokens);
    if (result != RESULT_OK) {
        LOGe("%s: Cannot apply the system prompt of %d tokens", __func__, (int) system_tokens.size());
        return result;
    }

    system_prompt_position = current_position;
    return RESULT_OK;
}

extern "C"
JNIEXPORT jint JNICALL
Java_com_arm_aichat_internal_InferenceEngineImpl_processUserPrompt(
        JNIEnv *env,
        jobject /*unused*/,
        jstring juser_prompt,
        jint n_predict
) {
    // Reset short-term states
    reset_short_term_states();

    // Obtain and tokenize user prompt
    const auto *const user_prompt = env->GetStringUTFChars(juser_prompt, nullptr);
    LOGd("%s: User prompt received: \n%s", __func__, user_prompt);
    std::string formatted_user_prompt(user_prompt);

    // Format user prompt if applicable
    const bool has_chat_template = common_chat_templates_was_explicit(g_chat_templates.get());
    if (has_chat_template) {
        formatted_user_prompt = chat_add_and_format(ROLE_USER, user_prompt);
    }
    env->ReleaseStringUTFChars(juser_prompt, user_prompt);

    // Decode formatted user prompts. A BOS belongs only at the very start of the sequence, which
    // this is when there was no system prompt; one in the middle confuses the model.
    auto user_tokens = common_tokenize(g_context, formatted_user_prompt, current_position == 0,
                                       has_chat_template);
    for (auto id: user_tokens) {
        LOGv("token: `%s`\t -> `%d`", common_token_to_piece(g_context, id).c_str(), id);
    }

    const int result = decode_tokens_in_batches(g_context, g_batch, user_tokens, true);
    if (result != RESULT_OK) {
        LOGe("%s: Cannot apply the prompt of %d tokens", __func__, (int) user_tokens.size());
        return result;
    }

    stop_generation_position = current_position + n_predict;
    return RESULT_OK;
}

/** Drops the placeholder mtmd looks for, so typed text cannot pose as an attachment. */
static std::string without_marker(std::string text, const std::string &marker) {
    for (size_t at = text.find(marker); at != std::string::npos; at = text.find(marker)) {
        text.erase(at, marker.size());
    }
    return text;
}

/**
 * Feeds a user turn made of one image (JPEG, PNG) or recording (WAV) and optional text.
 *
 * The file goes before the text, the order the models are trained on. It is encoded in slices,
 * and an interrupt is honoured between them because a slice takes seconds on a phone.
 */
extern "C"
JNIEXPORT jint JNICALL
Java_com_arm_aichat_internal_InferenceEngineImpl_processMediaPrompt(
        JNIEnv *env,
        jobject /*unused*/,
        jstring juser_prompt,
        jstring jmedia_path,
        jint n_predict
) {
    reset_short_term_states();
    if (!g_media) {
        return RESULT_MEDIA_UNSUPPORTED;
    }

    const auto *media_path = env->GetStringUTFChars(jmedia_path, nullptr);
    mtmd::bitmap media(mtmd_helper_bitmap_init_from_file(g_media.get(), media_path, false).bitmap);
    env->ReleaseStringUTFChars(jmedia_path, media_path);
    if (!media.ptr) {
        return RESULT_MEDIA_UNREADABLE;
    }
    if (mtmd_bitmap_is_audio(media.ptr.get()) ? !mtmd_support_audio(g_media.get())
                                              : !mtmd_support_vision(g_media.get())) {
        return RESULT_MEDIA_UNSUPPORTED;
    }

    const std::string marker = mtmd_get_marker(g_media.get());
    const auto *user_prompt = env->GetStringUTFChars(juser_prompt, nullptr);
    std::string content = marker + without_marker(user_prompt, marker);
    env->ReleaseStringUTFChars(juser_prompt, user_prompt);
    if (common_chat_templates_was_explicit(g_chat_templates.get())) {
        content = chat_add_and_format(ROLE_USER, content);
    }

    mtmd_input_text text;
    text.text          = content.data();
    text.text_len      = content.size();
    text.add_special   = current_position == 0;
    text.parse_special = true;

    mtmd::input_chunks chunks(mtmd_input_chunks_init());
    const mtmd_bitmap *bitmaps[] = {media.ptr.get()};
    const int32_t tokenized = mtmd_tokenize(g_media.get(), chunks.ptr.get(), &text, bitmaps, 1);
    if (tokenized != 0) {
        LOGe("%s: mtmd_tokenize failed w/ %d", __func__, tokenized);
        return RESULT_MEDIA_UNREADABLE;
    }

    const int n_tokens = (int) mtmd_helper_get_n_tokens(chunks.ptr.get());
    LOGi("%s: %d chunks, %d tokens", __func__, (int) chunks.size(), n_tokens);
    if (!make_room(n_tokens)) {
        return RESULT_CONTEXT_FULL;
    }

    for (size_t i = 0; i < chunks.size(); i++) {
        if (g_interrupted.load()) {
            return RESULT_DECODE_FAILED;
        }
        const auto *chunk = chunks[i];
        llama_pos new_position = current_position;
        const int32_t evaluated = mtmd_helper_eval_chunk_single(
                g_media.get(), g_context, chunk, current_position, 0, BATCH_SIZE,
                i == chunks.size() - 1, &new_position);
        if (evaluated != 0) {
            LOGe("%s: Chunk %d failed w/ %d", __func__, (int) i, evaluated);
            return RESULT_DECODE_FAILED;
        }
        current_position = new_position;
        used_cells += (int) mtmd_input_chunk_get_n_tokens(chunk);
    }

    stop_generation_position = current_position + n_predict;
    return RESULT_OK;
}

static bool is_valid_utf8(const char *string) {
    if (!string) { return true; }

    const auto *bytes = (const unsigned char *) string;
    int num;

    while (*bytes != 0x00) {
        if ((*bytes & 0x80) == 0x00) {
            // U+0000 to U+007F
            num = 1;
        } else if ((*bytes & 0xE0) == 0xC0) {
            // U+0080 to U+07FF
            num = 2;
        } else if ((*bytes & 0xF0) == 0xE0) {
            // U+0800 to U+FFFF
            num = 3;
        } else if ((*bytes & 0xF8) == 0xF0) {
            // U+10000 to U+10FFFF
            num = 4;
        } else {
            return false;
        }

        bytes += 1;
        for (int i = 1; i < num; ++i) {
            if ((*bytes & 0xC0) != 0x80) {
                return false;
            }
            bytes += 1;
        }
    }
    return true;
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_arm_aichat_internal_InferenceEngineImpl_generateNextToken(
        JNIEnv *env,
        jobject /*unused*/
) {
    // Stop if reaching the marked position
    if (current_position >= stop_generation_position) {
        LOGw("%s: STOP: hitting stop position: %d", __func__, stop_generation_position);
        return nullptr;
    }

    // Shifting moves the stop position along with the conversation
    const llama_pos position_before = current_position;
    if (!make_room(1)) {
        return nullptr;
    }
    stop_generation_position -= position_before - current_position;

    // Sample next token
    const auto new_token_id = common_sampler_sample(g_sampler, g_context, -1);
    common_sampler_accept(g_sampler, new_token_id, true);

    // Populate the batch with new token, then decode
    common_batch_clear(g_batch);
    common_batch_add(g_batch, new_token_id, current_position, {0}, true);
    if (llama_decode(g_context, g_batch) != 0) {
        LOGe("%s: llama_decode() failed for generated token", __func__);
        return nullptr;
    }

    // Update position
    current_position++;
    used_cells++;

    // Stop if next token is EOG
    if (llama_vocab_is_eog(llama_model_get_vocab(g_model), new_token_id)) {
        LOGd("id: %d,\tIS EOG!\nSTOP.", new_token_id);
        chat_add_and_format(ROLE_ASSISTANT, assistant_ss.str());
        return nullptr;
    }

    // If not EOG, convert to text
    auto new_token_chars = common_token_to_piece(g_context, new_token_id);
    cached_token_chars += new_token_chars;

    // Create and return a valid UTF-8 Java string
    jstring result = nullptr;
    if (is_valid_utf8(cached_token_chars.c_str())) {
        result = env->NewStringUTF(cached_token_chars.c_str());
        LOGv("id: %d,\tcached: `%s`,\tnew: `%s`", new_token_id, cached_token_chars.c_str(), new_token_chars.c_str());

        assistant_ss << cached_token_chars;
        cached_token_chars.clear();
    } else {
        LOGv("id: %d,\tappend to cache", new_token_id);
        result = env->NewStringUTF("");
    }
    return result;
}


extern "C"
JNIEXPORT void JNICALL
Java_com_arm_aichat_internal_InferenceEngineImpl_unload(JNIEnv * /*unused*/, jobject /*unused*/) {
    // Reset long-term & short-term states
    reset_long_term_states();
    reset_short_term_states();

    // Free up resources. The pointers are cleared as well: a setting applied while nothing is
    // loaded would otherwise reach freed memory.
    common_sampler_free(g_sampler);
    g_sampler = nullptr;
    g_chat_templates.reset();
    g_media.reset();
    llama_batch_free(g_batch);
    llama_free(g_context);
    g_context = nullptr;
    llama_model_free(g_model);
    g_model = nullptr;
}

extern "C"
JNIEXPORT void JNICALL
Java_com_arm_aichat_internal_InferenceEngineImpl_shutdown(JNIEnv *, jobject /*unused*/) {
    llama_backend_free();
}
