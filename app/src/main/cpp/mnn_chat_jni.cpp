#include <jni.h>

#include <algorithm>
#include <atomic>
#include <cstdint>
#include <memory>
#include <limits>
#include <mutex>
#include <ostream>
#include <streambuf>
#include <string>
#include <utility>
#include <vector>

#include <android/log.h>

#include "llm/llm.hpp"
#include "core/NousOpProfile.hpp"

namespace {

using MNN::Transformer::ChatMessages;
using MNN::Transformer::Llm;
using MNN::Transformer::LlmStatus;

constexpr char kLogTag[] = "NousMnnRuntime";
constexpr char kEndMarker[] = "<eop>";
constexpr int kGenerationCompleted = 0;
constexpr int kGenerationCancelled = 1;
constexpr int kMaximumNewTokens = 1024;

struct LlmDeleter {
    void operator()(Llm* llm) const noexcept {
        if (llm != nullptr) {
            Llm::destroy(llm);
        }
    }
};

struct Session {
    std::unique_ptr<Llm, LlmDeleter> llm;
    ChatMessages history;
    bool is_lfm3 = false;
    std::mutex generation_mutex;
    std::atomic<bool> cancel_requested{false};
    std::atomic<bool> closed{false};
    int max_new_tokens = 256;
    int requested_backend = 0;
    int thread_count = -1;
    int last_prompt_tokens = -1;
    int last_generated_tokens = -1;
    int64_t last_prefill_us = -1;
    int64_t last_decode_us = -1;
    int64_t last_ttfa_us = -1;
    int last_stop_code = 0;
    int last_precision_code = 0;
    float last_gpu_time_ms = -1.0f;
    std::string last_execution_profile;
};

void throwJava(JNIEnv* env, const char* message) {
    jclass exception = env->FindClass("java/lang/IllegalStateException");
    if (exception != nullptr) {
        env->ThrowNew(exception, message);
        env->DeleteLocalRef(exception);
    }
}

std::string fromJava(JNIEnv* env, jstring value) {
    if (value == nullptr) {
        return {};
    }
    const char* bytes = env->GetStringUTFChars(value, nullptr);
    if (bytes == nullptr) {
        return {};
    }
    std::string result(bytes);
    env->ReleaseStringUTFChars(value, bytes);
    return result;
}

std::string jsonString(const std::string& value) {
    std::string result = "\"";
    for (const unsigned char character : value) {
        switch (character) {
            case '"': result += "\\\""; break;
            case '\\': result += "\\\\"; break;
            case '\b': result += "\\b"; break;
            case '\f': result += "\\f"; break;
            case '\n': result += "\\n"; break;
            case '\r': result += "\\r"; break;
            case '\t': result += "\\t"; break;
            default:
                if (character < 0x20) {
                    constexpr char kHex[] = "0123456789abcdef";
                    result += "\\u00";
                    result += kHex[character >> 4];
                    result += kHex[character & 0x0f];
                } else {
                    result += static_cast<char>(character);
                }
        }
    }
    result += '"';
    return result;
}

size_t completeUtf8Prefix(const std::string& bytes) {
    size_t position = 0;
    while (position < bytes.size()) {
        const auto lead = static_cast<unsigned char>(bytes[position]);
        size_t width = 0;
        if ((lead & 0x80U) == 0U) {
            width = 1;
        } else if ((lead & 0xE0U) == 0xC0U) {
            width = 2;
        } else if ((lead & 0xF0U) == 0xE0U) {
            width = 3;
        } else if ((lead & 0xF8U) == 0xF0U) {
            width = 4;
        } else {
            ++position;
            continue;
        }
        if (position + width > bytes.size()) {
            break;
        }
        bool valid = true;
        for (size_t index = 1; index < width; ++index) {
            const auto continuation = static_cast<unsigned char>(bytes[position + index]);
            if ((continuation & 0xC0U) != 0x80U) {
                valid = false;
                break;
            }
        }
        position += valid ? width : 1;
    }
    return position;
}

size_t endMarkerPrefixSuffix(const std::string& bytes) {
    const size_t markerLength = sizeof(kEndMarker) - 1;
    const size_t maximum = std::min(markerLength - 1, bytes.size());
    for (size_t length = maximum; length > 0; --length) {
        if (bytes.compare(bytes.size() - length, length, kEndMarker, length) == 0) {
            return length;
        }
    }
    return 0;
}

class StreamingOutput final : public std::streambuf {
public:
    using Callback = bool (*)(const std::string&, void*);

    StreamingOutput(Callback callback, void* context, std::atomic<bool>& cancelled)
        : callback_(callback), context_(context), cancelled_(cancelled) {}

    const std::string& text() const noexcept { return text_; }
    bool finished() const noexcept { return finished_; }
    size_t callbackCount() const noexcept { return callback_count_; }
    size_t callbackBytes() const noexcept { return callback_bytes_; }

    void flushPending() {
        if (!finished_ && !cancelled_.load()) {
            emit(pending_.substr(0, completeUtf8Prefix(pending_)));
        }
    }

protected:
    std::streamsize xsputn(const char* data, std::streamsize size) override {
        if (size <= 0 || cancelled_.load()) {
            return size;
        }
        pending_.append(data, static_cast<size_t>(size));
        const size_t markerPosition = pending_.find(kEndMarker);
        if (markerPosition != std::string::npos) {
            finished_ = true;
            emit(pending_.substr(0, markerPosition));
            pending_.clear();
            return size;
        }
        const size_t safeUtf8 = completeUtf8Prefix(pending_);
        const size_t markerPrefix = endMarkerPrefixSuffix(pending_);
        const size_t emitLength = std::min(safeUtf8, pending_.size() - markerPrefix);
        if (emitLength > 0) {
            emit(pending_.substr(0, emitLength));
            pending_.erase(0, emitLength);
        }
        return size;
    }

private:
    void emit(const std::string& value) {
        if (value.empty()) {
            return;
        }
        text_ += value;
        if (callback_ != nullptr) {
            ++callback_count_;
            callback_bytes_ += value.size();
            if (!callback_(value, context_)) cancelled_.store(true);
        }
    }

    Callback callback_;
    void* context_;
    std::atomic<bool>& cancelled_;
    std::string pending_;
    std::string text_;
    bool finished_ = false;
    size_t callback_count_ = 0;
    size_t callback_bytes_ = 0;
};

struct JniCallback {
    JNIEnv* env;
    jobject callback;
    jmethodID onToken;
    jclass stringClass;
    jmethodID stringConstructor;
    jstring utf8Name;
};

bool deliverUtf8(const std::string& value, void* opaque) {
    auto* callback = static_cast<JniCallback*>(opaque);
    if (callback == nullptr || value.empty()) {
        return true;
    }
    if (value.size() > static_cast<size_t>(std::numeric_limits<jsize>::max())) {
        return false;
    }
    auto bytes = callback->env->NewByteArray(static_cast<jsize>(value.size()));
    if (bytes == nullptr) {
        return false;
    }
    callback->env->SetByteArrayRegion(bytes, 0, static_cast<jsize>(value.size()),
                                      reinterpret_cast<const jbyte*>(value.data()));
    auto token = static_cast<jstring>(callback->env->NewObject(
        callback->stringClass, callback->stringConstructor, bytes, callback->utf8Name));
    callback->env->DeleteLocalRef(bytes);
    if (token == nullptr) {
        return false;
    }
    const jboolean continueGeneration = callback->env->CallBooleanMethod(
        callback->callback, callback->onToken, token);
    callback->env->DeleteLocalRef(token);
    if (callback->env->ExceptionCheck()) {
        callback->env->ExceptionClear();
        return false;
    }
    return continueGeneration == JNI_TRUE;
}

bool isTerminalStatus(LlmStatus status) {
    return status == LlmStatus::NORMAL_FINISHED || status == LlmStatus::MAX_TOKENS_FINISHED;
}

void restoreSteppingStatus(Llm* llm) {
    const auto* context = llm->getContext();
    if (context == nullptr) {
        return;
    }
    if (context->status == LlmStatus::MAX_TOKENS_FINISHED ||
        context->status == LlmStatus::NORMAL_FINISHED) {
        const_cast<MNN::Transformer::LlmContext*>(context)->status = LlmStatus::RUNNING;
    }
}

}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_nous_hub_data_ai_NativeMnnBridge_nativeCreate(
    JNIEnv* env, jobject /* instance */, jstring configPath, jstring cachePath,
    jint maxNewTokens, jint maxAllTokens, jboolean enableThinking, jboolean isLfm3,
    jstring backendName, jint threadCount) {
    if (maxNewTokens <= 0 || maxNewTokens > kMaximumNewTokens || maxAllTokens <= 0) {
        throwJava(env, "Invalid MNN token limits.");
        return 0;
    }
    const std::string config = fromJava(env, configPath);
    const std::string cache = fromJava(env, cachePath);
    const std::string backend = fromJava(env, backendName);
    if (config.empty()) {
        throwJava(env, "The MNN config path is empty.");
        return 0;
    }

    auto session = std::make_unique<Session>();
    session->max_new_tokens = maxNewTokens;
    session->is_lfm3 = isLfm3 == JNI_TRUE;
    session->requested_backend = backend == "cpu" ? 0 : (backend == "opencl" ? 1 : 2);
    session->thread_count = threadCount > 0 ? threadCount : -1;
    session->llm.reset(Llm::createLLM(config));
    if (session->llm == nullptr) {
        throwJava(env, "MNN could not create a model from config.json.");
        return 0;
    }

    const std::string runtimeConfig =
        "{\"max_new_tokens\":" + std::to_string(maxNewTokens) +
        ",\"max_all_tokens\":" + std::to_string(maxAllTokens) +
        ",\"prompt_cache\":" + (session->is_lfm3 ? "false" : "true") +
        (session->is_lfm3 ? ",\"precision\":\"normal\"" : "") +
        (session->is_lfm3 ? ",\"use_template\":false,\"reuse_kv\":false" : "") +
        ",\"backend_type\":" + jsonString(backend) +
        ",\"use_mmap\":true,\"tmp_path\":" +
        jsonString(cache) + ",\"jinja\":{\"context\":{\"enable_thinking\":" +
        (enableThinking == JNI_TRUE ? "true" : "false") + "}}}";
    if (!session->llm->set_config(runtimeConfig)) {
        throwJava(env, "MNN rejected the runtime token and cache settings.");
        return 0;
    }
    if (!session->llm->load()) {
        throwJava(env, "MNN failed to load the model package. Check model files and available memory.");
        return 0;
    }
    session->last_precision_code = session->is_lfm3 ? 2 : 0;
#ifndef NDEBUG
    __android_log_print(ANDROID_LOG_DEBUG, kLogTag,
                        "LFM3_DIAG loaded lfm3=%d max_new=%d max_all=%d precision=%s arm64=%d",
                        session->is_lfm3 ? 1 : 0, maxNewTokens, maxAllTokens,
                        session->is_lfm3 ? "normal" : "model_default",
#if defined(__aarch64__)
                        1
#else
                        0
#endif
    );
#endif
    __android_log_print(ANDROID_LOG_INFO, kLogTag, "Loaded MNN model package: %s", config.c_str());
    return reinterpret_cast<jlong>(session.release());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_nous_hub_data_ai_NativeMnnBridge_nativeGenerate(
    JNIEnv* env, jobject /* instance */, jlong handle, jstring prompt, jboolean isolated,
    jboolean collectExecutionProfile, jint maxNewTokensOverride, jobject callbackObject) {
    auto* session = reinterpret_cast<Session*>(handle);
    if (session == nullptr || session->closed.load() || session->llm == nullptr) {
        throwJava(env, "The MNN model session is closed.");
        return kGenerationCancelled;
    }
    const std::string promptText = fromJava(env, prompt);
    if (promptText.empty()) {
        throwJava(env, "The prompt is empty.");
        return kGenerationCancelled;
    }
    const int requestMaxNewTokens = maxNewTokensOverride > 0
        ? std::min(session->max_new_tokens, static_cast<int>(maxNewTokensOverride))
        : session->max_new_tokens;

    std::lock_guard<std::mutex> sessionLock(session->generation_mutex);
    session->cancel_requested.store(false);
    // Independent consumers (for example Gmail summaries) must not inherit or
    // modify Chat's native transcript. An isolated turn starts from an empty
    // chat history; the cache sentinel forces the next Chat turn to re-prefill
    // its own history instead of reusing this independent turn's KV state.
    static const ChatMessages kIsolatedCacheSentinel = {
        {"system", "NOUS_INTERNAL_ISOLATED_CONTEXT_BOUNDARY"}
    };
    const bool isIsolated = isolated == JNI_TRUE;
    if (isIsolated && !session->is_lfm3) {
        const size_t cachedHistory = session->llm->getCurrentHistory();
        if (cachedHistory > 0) session->llm->eraseHistory(0, cachedHistory);
        session->llm->syncPromptCache(kIsolatedCacheSentinel);
    }
    ChatMessages turnHistory;
    if (!session->is_lfm3) {
        turnHistory = isIsolated ? ChatMessages{} : session->history;
        turnHistory.emplace_back("user", promptText);
    }

    jclass callbackClass = env->GetObjectClass(callbackObject);
    jmethodID onToken = callbackClass == nullptr
        ? nullptr
        : env->GetMethodID(callbackClass, "onToken", "(Ljava/lang/String;)Z");
    jclass stringClass = env->FindClass("java/lang/String");
    jmethodID stringConstructor = stringClass == nullptr
        ? nullptr
        : env->GetMethodID(stringClass, "<init>", "([BLjava/lang/String;)V");
    jstring utf8Name = env->NewStringUTF("UTF-8");
    if (onToken == nullptr || stringConstructor == nullptr || utf8Name == nullptr) {
        if (isIsolated && !session->is_lfm3) {
            const size_t isolatedHistory = session->llm->getCurrentHistory();
            if (isolatedHistory > 0) session->llm->eraseHistory(0, isolatedHistory);
            session->llm->syncPromptCache(kIsolatedCacheSentinel);
        }
        if (callbackClass != nullptr) env->DeleteLocalRef(callbackClass);
        if (stringClass != nullptr) env->DeleteLocalRef(stringClass);
        if (utf8Name != nullptr) env->DeleteLocalRef(utf8Name);
        throwJava(env, "MNN streaming callback initialization failed.");
        return kGenerationCancelled;
    }

    JniCallback jniCallback{env, callbackObject, onToken, stringClass, stringConstructor, utf8Name};
    StreamingOutput output(deliverUtf8, &jniCallback, session->cancel_requested);
    std::ostream stream(&output);
    const bool profileExecution = collectExecutionProfile == JNI_TRUE;
    if (profileExecution) {
        MNN::nousOpProfileStart(session->requested_backend, 0);
    }
#ifndef NDEBUG
    __android_log_print(ANDROID_LOG_DEBUG, kLogTag,
                        "LFM3_DIAG begin lfm3=%d isolated=%d prompt_utf8_bytes=%zu cap=%d",
                        session->is_lfm3 ? 1 : 0, isIsolated ? 1 : 0,
                        promptText.size(), requestMaxNewTokens);
#endif
    restoreSteppingStatus(session->llm.get());
    if (session->is_lfm3) {
        // LFM3's upstream template uses Jinja constructs not implemented in
        // MNN 3.6.2; Kotlin supplies the exact role markup with use_template off.
        session->llm->response(promptText, &stream, kEndMarker, 0);
    } else {
        session->llm->response(turnHistory, &stream, kEndMarker, 0);
    }
    const size_t kvBeforeDecode = session->llm->getCurrentHistory();
    if (profileExecution) MNN::nousOpProfileSetPhase("decode");
    restoreSteppingStatus(session->llm.get());
#ifndef NDEBUG
    const auto* prefillContext = session->llm->getContext();
    __android_log_print(ANDROID_LOG_DEBUG, kLogTag,
                        "LFM3_DIAG prefill prompt_tokens=%d status=%d current_token=%d kv=%zu",
                        prefillContext == nullptr ? -1 : prefillContext->prompt_len,
                        prefillContext == nullptr ? -1 : static_cast<int>(prefillContext->status),
                        prefillContext == nullptr ? -1 : prefillContext->current_token,
                        kvBeforeDecode);
#endif

    int generatedTokens = 0;
    const char* stopReason = "cap";
    while (!session->cancel_requested.load() && !output.finished() &&
           generatedTokens < requestMaxNewTokens) {
        const auto* context = session->llm->getContext();
        if (context == nullptr || context->status == LlmStatus::INTERNAL_ERROR ||
            context->status == LlmStatus::TIMEOUT) {
            stopReason = context == nullptr ? "no_context" : "runtime_error";
            break;
        }
        if (session->llm->stoped()) {
            stopReason = "mnn_stop_token";
            break;
        }
        if (output.finished()) {
            stopReason = "stream_end_marker";
            break;
        }
        restoreSteppingStatus(session->llm.get());
        session->llm->generate(1);
        ++generatedTokens;

        context = session->llm->getContext();
        if (context == nullptr || context->status == LlmStatus::INTERNAL_ERROR ||
            context->status == LlmStatus::TIMEOUT) {
            stopReason = context == nullptr ? "no_context" : "runtime_error";
            break;
        }
        if (session->llm->stoped()) {
            stopReason = "mnn_stop_token";
            break;
        }
        if (output.finished()) {
            stopReason = "stream_end_marker";
            break;
        }
        if (context->status == LlmStatus::MAX_TOKENS_FINISHED &&
            generatedTokens < requestMaxNewTokens) {
            restoreSteppingStatus(session->llm.get());
        } else if (context->status == LlmStatus::NORMAL_FINISHED &&
                   generatedTokens < requestMaxNewTokens) {
            restoreSteppingStatus(session->llm.get());
        }
    }
    if (session->cancel_requested.load()) stopReason = "cancelled";
    else if (generatedTokens >= requestMaxNewTokens) stopReason = "token_cap";
    output.flushPending();

    const bool cancelled = session->cancel_requested.load();
    const auto* finalContext = session->llm->getContext();
    session->last_prompt_tokens = finalContext == nullptr ? -1 : finalContext->prompt_len;
    session->last_generated_tokens = generatedTokens;
    session->last_prefill_us = finalContext == nullptr ? -1 : finalContext->prefill_us;
    session->last_decode_us = finalContext == nullptr ? -1 : finalContext->decode_us;
    session->last_ttfa_us = finalContext == nullptr ? -1 : finalContext->ttfa_us;
    session->last_gpu_time_ms = session->llm->getRuntimeLastGpuTimeMs();
    session->last_execution_profile = profileExecution
        ? MNN::nousOpProfileStopAndTakeJson() : std::string();
    session->last_stop_code = cancelled ? 4 :
        (stopReason == std::string("mnn_stop_token") ? 1 :
         (stopReason == std::string("stream_end_marker") ? 2 :
          (stopReason == std::string("token_cap") ? 3 : 5)));
#ifndef NDEBUG
    __android_log_print(ANDROID_LOG_DEBUG, kLogTag,
                        "LFM3_DIAG end reason=%s generated=%d callbacks=%zu callback_bytes=%zu marker=%d cancelled=%d status=%d",
                        stopReason, generatedTokens, output.callbackCount(), output.callbackBytes(),
                        output.finished() ? 1 : 0, cancelled ? 1 : 0,
                        finalContext == nullptr ? -1 : static_cast<int>(finalContext->status));
#endif
    if (!cancelled && finalContext != nullptr &&
        (finalContext->status == LlmStatus::INTERNAL_ERROR ||
         finalContext->status == LlmStatus::TIMEOUT)) {
        if (session->is_lfm3) {
            session->llm->reset();
        } else if (isIsolated) {
            const size_t isolatedHistory = session->llm->getCurrentHistory();
            if (isolatedHistory > 0) session->llm->eraseHistory(0, isolatedHistory);
            session->llm->syncPromptCache(kIsolatedCacheSentinel);
        }
        if (callbackClass != nullptr) env->DeleteLocalRef(callbackClass);
        env->DeleteLocalRef(stringClass);
        env->DeleteLocalRef(utf8Name);
        throwJava(env, "MNN stopped generation because of an internal error or timeout.");
        return kGenerationCancelled;
    }

    if (cancelled) {
        if (session->is_lfm3) {
            session->llm->reset();
        } else if (isIsolated) {
            const size_t isolatedHistory = session->llm->getCurrentHistory();
            if (isolatedHistory > 0) session->llm->eraseHistory(0, isolatedHistory);
            session->llm->syncPromptCache(kIsolatedCacheSentinel);
        } else {
            session->llm->eraseHistory(kvBeforeDecode, 0);
        }
    } else if (session->is_lfm3) {
        session->llm->reset();
    } else if (isIsolated) {
        const size_t isolatedHistory = session->llm->getCurrentHistory();
        if (isolatedHistory > 0) session->llm->eraseHistory(0, isolatedHistory);
        session->llm->syncPromptCache(kIsolatedCacheSentinel);
    } else {
        turnHistory.emplace_back("assistant", output.text());
        session->history = std::move(turnHistory);
        session->llm->syncPromptCache(session->history);
    }

    if (callbackClass != nullptr) env->DeleteLocalRef(callbackClass);
    env->DeleteLocalRef(stringClass);
    env->DeleteLocalRef(utf8Name);
    return cancelled ? kGenerationCancelled : kGenerationCompleted;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_nous_hub_data_ai_NativeMnnBridge_nativeGetLastExecutionProfile(
    JNIEnv* env, jobject /* instance */, jlong handle) {
    auto* session = reinterpret_cast<Session*>(handle);
    if (session == nullptr || session->closed.load() || session->last_execution_profile.empty()) return nullptr;
    return env->NewStringUTF(session->last_execution_profile.c_str());
}

extern "C" JNIEXPORT jlongArray JNICALL
Java_com_nous_hub_data_ai_NativeMnnBridge_nativeGetLastStats(
    JNIEnv* env, jobject /* instance */, jlong handle) {
    auto* session = reinterpret_cast<Session*>(handle);
    if (session == nullptr || session->closed.load()) return nullptr;
    const jlong values[] = {
        session->last_prompt_tokens,
        session->last_generated_tokens,
        session->last_prefill_us,
        session->last_decode_us,
        session->last_ttfa_us,
        session->last_stop_code,
        session->thread_count,
        session->last_precision_code,
        // Slot 8 is "measured backend". This runtime never measures placement, so it must not
        // echo the requested backend — Kotlin derives placement only from the opt-in operation
        // profile (`actual_backend` per op). -1 means "not measured".
        -1,
        session->last_gpu_time_ms > 0.0f
            ? static_cast<jlong>(session->last_gpu_time_ms * 1000.0f)
            : -1,
    };
    jlongArray result = env->NewLongArray(static_cast<jsize>(sizeof(values) / sizeof(values[0])));
    if (result != nullptr) {
        env->SetLongArrayRegion(result, 0, static_cast<jsize>(sizeof(values) / sizeof(values[0])), values);
    }
    return result;
}

extern "C" JNIEXPORT void JNICALL
Java_com_nous_hub_data_ai_NativeMnnBridge_nativeRestoreHistory(
    JNIEnv* env, jobject /* instance */, jlong handle, jobjectArray roles, jobjectArray contents) {
    auto* session = reinterpret_cast<Session*>(handle);
    if (session == nullptr || session->closed.load() || roles == nullptr || contents == nullptr) {
        throwJava(env, "The MNN model session is unavailable for history restore.");
        return;
    }
    const jsize roleCount = env->GetArrayLength(roles);
    const jsize contentCount = env->GetArrayLength(contents);
    if (roleCount != contentCount) {
        throwJava(env, "Chat history roles and contents do not match.");
        return;
    }
    std::lock_guard<std::mutex> sessionLock(session->generation_mutex);
    ChatMessages restored;
    restored.reserve(static_cast<size_t>(roleCount));
    for (jsize index = 0; index < roleCount; ++index) {
        auto roleValue = static_cast<jstring>(env->GetObjectArrayElement(roles, index));
        auto contentValue = static_cast<jstring>(env->GetObjectArrayElement(contents, index));
        const std::string role = fromJava(env, roleValue);
        const std::string content = fromJava(env, contentValue);
        if (role == "user" || role == "assistant") {
            restored.emplace_back(role, content);
        }
        if (roleValue != nullptr) env->DeleteLocalRef(roleValue);
        if (contentValue != nullptr) env->DeleteLocalRef(contentValue);
        if (env->ExceptionCheck()) {
            env->ExceptionClear();
            throwJava(env, "Chat history could not be decoded.");
            return;
        }
    }
    session->history = std::move(restored);
    if (!session->is_lfm3) {
        session->llm->syncPromptCache(session->history);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_nous_hub_data_ai_NativeMnnBridge_nativeCancel(
    JNIEnv* /* env */, jobject /* instance */, jlong handle) {
    auto* session = reinterpret_cast<Session*>(handle);
    if (session != nullptr && !session->closed.load()) {
        session->cancel_requested.store(true);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_nous_hub_data_ai_NativeMnnBridge_nativeRelease(
    JNIEnv* /* env */, jobject /* instance */, jlong handle) {
    auto* session = reinterpret_cast<Session*>(handle);
    if (session == nullptr) {
        return;
    }
    session->closed.store(true);
    std::lock_guard<std::mutex> sessionLock(session->generation_mutex);
    delete session;
}
