// JNI bridge for ONNX Runtime + the MediaTek NeuroPilot plugin execution provider.
//
// The runtime and the plugin EP are shipped as shared libraries in the APK but are deliberately
// NOT linked at build time. libonnxruntime.so is opened with dlopen()/dlsym("OrtGetApiBase") at
// runtime so that the Java/Kotlin AAR version and the headers used to compile this file cannot
// drift into a link-time mismatch. The plugin EP is registered through
// OrtApi::RegisterExecutionProviderLibrary, which lets ONNX Runtime dlopen
// libonnxruntime_providers_neuropilot.so itself.
//
// Token generation over an ONNX decoder graph (tokenizer, KV cache, sampling) is a later
// milestone. nativeGenerate() therefore returns kResultNotImplemented and never emits tokens.

#include <android/log.h>
#include <dlfcn.h>
#include <jni.h>

#include <atomic>
#include <cstdio>
#include <cstring>
#include <mutex>
#include <new>
#include <string>
#include <vector>

#include "onnxruntime_c_api.h"

#define LOG_TAG "NousOnnx"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

// Result codes shared with OnnxChatEngine.kt.
constexpr jint kResultNotReady = 2;
constexpr jint kResultCancelled = 4;
constexpr jint kResultNotImplemented = 5;

constexpr const char* kOrtLibraryName = "libonnxruntime.so";
constexpr const char* kNeuroPilotLibraryName = "libonnxruntime_providers_neuropilot.so";
constexpr const char* kNeuroPilotRegistrationName = "neuropilot";

constexpr const char* kGenerationPendingMessage =
    "ONNX token generation not implemented in this milestone "
    "(runtime loaded, generation pending)";

using OrtGetApiBaseFn = const OrtApiBase*(ORT_API_CALL*)(void);

struct Diagnostics {
    bool provider_loaded = false;
    bool env_created = false;
    bool session_created = false;
    bool ep_appended = false;
    size_t ep_device_count = 0;
    int session_ep_input_count = 0;
    std::vector<std::string> ep_device_names;
    std::vector<std::string> ep_device_vendors;
    std::vector<std::string> ep_device_types;
    std::vector<std::string> provider_names;
    std::string ort_version;
    std::string ep_registration_name = kNeuroPilotRegistrationName;
    std::string last_error;
};

// The most recent create attempt, including failed ones (handle == 0 in Kotlin).
std::mutex g_last_diagnostics_mutex;
Diagnostics g_last_diagnostics;

struct OnnxHandle {
    void* library = nullptr;
    const OrtApiBase* api_base = nullptr;
    const OrtApi* api = nullptr;
    OrtEnv* env = nullptr;
    OrtSessionOptions* options = nullptr;
    OrtSession* session = nullptr;
    bool ep_registered = false;
    Diagnostics diagnostics;
    std::mutex run_mutex;
    std::atomic<bool> cancelled{false};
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

std::string jsonStringArray(const std::vector<std::string>& values) {
    std::string result = "[";
    for (size_t index = 0; index < values.size(); ++index) {
        if (index != 0) {
            result += ',';
        }
        result += jsonString(values[index]);
    }
    result += ']';
    return result;
}

std::string diagnosticsJson(const Diagnostics& diagnostics) {
    std::string json = "{";
    json += "\"ortVersion\":" + jsonString(diagnostics.ort_version);
    json += ",\"providerLoaded\":";
    json += diagnostics.provider_loaded ? "true" : "false";
    json += ",\"envCreated\":";
    json += diagnostics.env_created ? "true" : "false";
    json += ",\"epDeviceCount\":" + std::to_string(diagnostics.ep_device_count);
    json += ",\"epDeviceNames\":" + jsonStringArray(diagnostics.ep_device_names);
    json += ",\"epDeviceVendors\":" + jsonStringArray(diagnostics.ep_device_vendors);
    json += ",\"epDeviceTypes\":" + jsonStringArray(diagnostics.ep_device_types);
    json += ",\"sessionCreated\":";
    json += diagnostics.session_created ? "true" : "false";
    json += ",\"providerNames\":" + jsonStringArray(diagnostics.provider_names);
    json += ",\"epAppended\":";
    json += diagnostics.ep_appended ? "true" : "false";
    json += ",\"sessionEpInputCount\":" + std::to_string(diagnostics.session_ep_input_count);
    json += ",\"epRegistrationName\":" + jsonString(diagnostics.ep_registration_name);
    json += ",\"generationSupported\":false";
    json += ",\"lastError\":" + jsonString(diagnostics.last_error);
    json += '}';
    return json;
}

Diagnostics snapshotLastDiagnostics() {
    std::lock_guard<std::mutex> lock(g_last_diagnostics_mutex);
    return g_last_diagnostics;
}

void publishDiagnostics(const Diagnostics& diagnostics) {
    std::lock_guard<std::mutex> lock(g_last_diagnostics_mutex);
    g_last_diagnostics = diagnostics;
}

std::string statusMessage(const OrtApi* api, OrtStatus* status) {
    if (status == nullptr) {
        return {};
    }
    const char* message = api != nullptr ? api->GetErrorMessage(status) : nullptr;
    std::string text = message != nullptr ? message : "unknown OrtStatus";
    if (api != nullptr) {
        api->ReleaseStatus(status);
    }
    return text;
}

// Returns true when the status is null. On failure the exact OrtStatus message is recorded.
bool checkStatus(OnnxHandle* handle, OrtStatus* status, const std::string& step) {
    if (status == nullptr) {
        return true;
    }
    handle->diagnostics.last_error = step + ": " + statusMessage(handle->api, status);
    LOGE("%s", handle->diagnostics.last_error.c_str());
    return false;
}

bool containsIgnoreCase(const std::string& haystack, const char* needle) {
    const size_t needle_length = std::strlen(needle);
    if (needle_length == 0 || haystack.size() < needle_length) {
        return false;
    }
    for (size_t index = 0; index + needle_length <= haystack.size(); ++index) {
        size_t offset = 0;
        while (offset < needle_length) {
            const unsigned char left = static_cast<unsigned char>(haystack[index + offset]);
            const unsigned char right = static_cast<unsigned char>(needle[offset]);
            const unsigned char left_lower =
                (left >= 'A' && left <= 'Z') ? static_cast<unsigned char>(left - 'A' + 'a') : left;
            const unsigned char right_lower =
                (right >= 'A' && right <= 'Z') ? static_cast<unsigned char>(right - 'A' + 'a') : right;
            if (left_lower != right_lower) {
                break;
            }
            ++offset;
        }
        if (offset == needle_length) {
            return true;
        }
    }
    return false;
}

const char* deviceTypeName(OrtHardwareDeviceType type) {
    switch (type) {
        case OrtHardwareDeviceType_CPU: return "CPU";
        case OrtHardwareDeviceType_GPU: return "GPU";
        case OrtHardwareDeviceType_NPU: return "NPU";
        default: return "UNKNOWN";
    }
}

// libonnxruntime.so ships inside the APK. With extractNativeLibs=false the loader resolves the
// bare soname through the app namespace; extracted builds are also found by name. An absolute
// path next to this library is tried as a fallback.
void* openOrtLibrary(std::string* attempted) {
    dlerror();
    void* library = dlopen(kOrtLibraryName, RTLD_NOW | RTLD_LOCAL);
    if (library != nullptr) {
        return library;
    }
    const char* first_error = dlerror();
    *attempted = std::string(kOrtLibraryName) + " (" +
                 (first_error != nullptr ? first_error : "dlopen failed") + ")";

    Dl_info info{};
    if (dladdr(reinterpret_cast<void*>(&openOrtLibrary), &info) != 0 && info.dli_fname != nullptr) {
        const std::string self_path(info.dli_fname);
        const size_t separator = self_path.find_last_of('/');
        if (separator != std::string::npos) {
            const std::string candidate = self_path.substr(0, separator + 1) + kOrtLibraryName;
            dlerror();
            library = dlopen(candidate.c_str(), RTLD_NOW | RTLD_LOCAL);
            *attempted += "; " + candidate;
            if (library != nullptr) {
                return library;
            }
            const char* second_error = dlerror();
            if (second_error != nullptr) {
                *attempted += " (" + std::string(second_error) + ")";
            }
        }
    }
    return nullptr;
}

// Registers the plugin EP. ONNX Runtime dlopens the given path itself, so a bare soname (resolved
// through the app namespace) is tried first, then the directory holding libonnxruntime.so.
bool registerNeuroPilot(OnnxHandle* handle) {
    const std::vector<std::string> candidates = [] {
        std::vector<std::string> paths{kNeuroPilotLibraryName};
        Dl_info info{};
        if (dladdr(reinterpret_cast<void*>(&registerNeuroPilot), &info) != 0 &&
            info.dli_fname != nullptr) {
            const std::string self_path(info.dli_fname);
            const size_t separator = self_path.find_last_of('/');
            if (separator != std::string::npos) {
                paths.push_back(self_path.substr(0, separator + 1) + kNeuroPilotLibraryName);
            }
        }
        return paths;
    }();

    std::string errors;
    for (const std::string& path : candidates) {
        OrtStatus* status = handle->api->RegisterExecutionProviderLibrary(
            handle->env, kNeuroPilotRegistrationName, path.c_str());
        if (status == nullptr) {
            handle->ep_registered = true;
            handle->diagnostics.provider_loaded = true;
            LOGI("Registered NeuroPilot plugin EP from %s", path.c_str());
            return true;
        }
        const std::string message = statusMessage(handle->api, status);
        if (!errors.empty()) {
            errors += " | ";
        }
        errors += path + ": " + message;
        LOGE("RegisterExecutionProviderLibrary(%s) failed: %s", path.c_str(), message.c_str());
    }
    handle->diagnostics.last_error =
        std::string("RegisterExecutionProviderLibrary(") + kNeuroPilotRegistrationName +
        ") failed for every candidate path: " + errors;
    return false;
}

void collectProviderNames(OnnxHandle* handle) {
    char** providers = nullptr;
    int provider_count = 0;
    OrtStatus* status = handle->api->GetAvailableProviders(&providers, &provider_count);
    if (status != nullptr) {
        // Non-fatal: the plugin EP enumeration below is the authoritative evidence.
        handle->diagnostics.last_error = "GetAvailableProviders: " + statusMessage(handle->api, status);
        return;
    }
    for (int index = 0; index < provider_count; ++index) {
        if (providers[index] != nullptr) {
            handle->diagnostics.provider_names.emplace_back(providers[index]);
        }
    }
    // The API is documented as never failing; the result is still consumed to keep
    // -Wunused-result quiet.
    OrtStatus* release_status =
        handle->api->ReleaseAvailableProviders(providers, provider_count);
    if (release_status != nullptr) {
        handle->api->ReleaseStatus(release_status);
    }
}

// Enumerates EP devices, records them and returns the NeuroPilot ones.
std::vector<const OrtEpDevice*> collectNeuroPilotDevices(OnnxHandle* handle, bool* enumeration_failed) {
    *enumeration_failed = false;
    std::vector<const OrtEpDevice*> selected;
    const OrtEpDevice* const* devices = nullptr;
    size_t device_count = 0;
    OrtStatus* status = handle->api->GetEpDevices(handle->env, &devices, &device_count);
    if (status != nullptr) {
        handle->diagnostics.last_error = "GetEpDevices: " + statusMessage(handle->api, status);
        *enumeration_failed = true;
        return selected;
    }
    handle->diagnostics.ep_device_count = device_count;
    for (size_t index = 0; index < device_count; ++index) {
        const OrtEpDevice* device = devices[index];
        if (device == nullptr) {
            continue;
        }
        const char* ep_name = handle->api->EpDevice_EpName(device);
        const char* ep_vendor = handle->api->EpDevice_EpVendor(device);
        const OrtHardwareDevice* hardware = handle->api->EpDevice_Device(device);
        const char* type_name =
            hardware != nullptr ? deviceTypeName(handle->api->HardwareDevice_Type(hardware)) : "UNKNOWN";
        const std::string name = ep_name != nullptr ? ep_name : "";
        const std::string vendor = ep_vendor != nullptr ? ep_vendor : "";
        handle->diagnostics.ep_device_names.push_back(name);
        handle->diagnostics.ep_device_vendors.push_back(vendor);
        handle->diagnostics.ep_device_types.emplace_back(type_name);
        const bool is_neuropilot =
            containsIgnoreCase(name, "neuropilot") || containsIgnoreCase(name, "neuro") ||
            containsIgnoreCase(vendor, "mediatek") || containsIgnoreCase(vendor, "neuron");
        if (is_neuropilot) {
            selected.push_back(device);
        }
    }
    return selected;
}

void probeSessionEpInputs(OnnxHandle* handle) {
    if (handle->session == nullptr) {
        return;
    }
    size_t input_count = 0;
    OrtStatus* count_status = handle->api->SessionGetInputCount(handle->session, &input_count);
    if (count_status != nullptr) {
        handle->api->ReleaseStatus(count_status);
        return;
    }
    if (input_count == 0) {
        return;
    }
    std::vector<const OrtEpDevice*> inputs(input_count, nullptr);
    OrtStatus* status = handle->api->SessionGetEpDeviceForInputs(handle->session, inputs.data(), input_count);
    if (status != nullptr) {
        // Best effort: an uninitialized session can legitimately reject this probe.
        const std::string message = statusMessage(handle->api, status);
        if (handle->diagnostics.last_error.empty()) {
            handle->diagnostics.last_error = "SessionGetEpDeviceForInputs: " + message;
        }
        return;
    }
    int assigned = 0;
    for (const OrtEpDevice* device : inputs) {
        if (device != nullptr) {
            ++assigned;
        }
    }
    handle->diagnostics.session_ep_input_count = assigned;
}

void releaseHandle(OnnxHandle* handle, bool unregister) {
    if (handle == nullptr) {
        return;
    }
    const OrtApi* api = handle->api;
    if (api != nullptr) {
        if (handle->session != nullptr) {
            api->ReleaseSession(handle->session);
            handle->session = nullptr;
        }
        if (handle->options != nullptr) {
            api->ReleaseSessionOptions(handle->options);
            handle->options = nullptr;
        }
        if (handle->env != nullptr) {
            if (unregister && handle->ep_registered) {
                OrtStatus* status = api->UnregisterExecutionProviderLibrary(
                    handle->env, kNeuroPilotRegistrationName);
                if (status != nullptr) {
                    api->ReleaseStatus(status);
                }
                handle->ep_registered = false;
            }
            api->ReleaseEnv(handle->env);
            handle->env = nullptr;
        }
    }
    // libonnxruntime.so is intentionally kept loaded for the process lifetime: unload races with
    // any other ORT consumer in the app are not worth the small memory win.
    handle->library = nullptr;
    delete handle;
}

}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_nous_hub_data_ai_NativeOnnxBridge_nativeCreate(
    JNIEnv* env,
    jobject /* this */,
    jstring model_path,
    jstring cache_path,
    jint max_new_tokens,
    jint max_all_tokens,
    jboolean enable_neuropilot) {
    const std::string model = fromJava(env, model_path);
    const std::string cache = fromJava(env, cache_path);
    if (model.empty()) {
        throwJava(env, "ONNX Runtime: the model path is empty.");
        return 0;
    }

    auto* handle = new (std::nothrow) OnnxHandle();
    if (handle == nullptr) {
        throwJava(env, "ONNX Runtime: out of memory while creating the session handle.");
        return 0;
    }
    handle->diagnostics.ep_registration_name = kNeuroPilotRegistrationName;
    LOGI("nativeCreate model=%s cache=%s maxNew=%d maxAll=%d neuropilot=%d", model.c_str(),
         cache.c_str(), static_cast<int>(max_new_tokens), static_cast<int>(max_all_tokens),
         enable_neuropilot == JNI_TRUE ? 1 : 0);

    std::string attempted;
    handle->library = openOrtLibrary(&attempted);
    if (handle->library == nullptr) {
        handle->diagnostics.last_error = "dlopen(" + attempted + ")";
        publishDiagnostics(handle->diagnostics);
        const std::string message =
            "ONNX Runtime could not be loaded: " + handle->diagnostics.last_error;
        releaseHandle(handle, false);
        throwJava(env, message.c_str());
        return 0;
    }

    auto get_api_base = reinterpret_cast<OrtGetApiBaseFn>(dlsym(handle->library, "OrtGetApiBase"));
    if (get_api_base == nullptr) {
        const char* loader_error = dlerror();
        handle->diagnostics.last_error =
            "dlsym(OrtGetApiBase) failed in libonnxruntime.so: " +
            std::string(loader_error != nullptr ? loader_error : "symbol not found");
        publishDiagnostics(handle->diagnostics);
        const std::string message = "ONNX Runtime is missing OrtGetApiBase: " + handle->diagnostics.last_error;
        releaseHandle(handle, false);
        throwJava(env, message.c_str());
        return 0;
    }
    handle->api_base = get_api_base();
    if (handle->api_base == nullptr) {
        handle->diagnostics.last_error = "OrtGetApiBase returned null.";
        publishDiagnostics(handle->diagnostics);
        releaseHandle(handle, false);
        throwJava(env, "ONNX Runtime returned a null OrtApiBase.");
        return 0;
    }
    const char* version = handle->api_base->GetVersionString();
    handle->diagnostics.ort_version = version != nullptr ? version : "";
    handle->api = handle->api_base->GetApi(ORT_API_VERSION);
    if (handle->api == nullptr) {
        handle->diagnostics.last_error =
            "libonnxruntime.so does not provide the ORT C API version this build was compiled "
            "against (" + std::to_string(ORT_API_VERSION) + ").";
        publishDiagnostics(handle->diagnostics);
        const std::string message = "ONNX Runtime version mismatch: " + handle->diagnostics.last_error;
        releaseHandle(handle, false);
        throwJava(env, message.c_str());
        return 0;
    }

    if (!checkStatus(handle,
                     handle->api->CreateEnv(ORT_LOGGING_LEVEL_WARNING, "nous-ort", &handle->env),
                     "CreateEnv")) {
        publishDiagnostics(handle->diagnostics);
        const std::string message = "ONNX Runtime environment creation failed: " + handle->diagnostics.last_error;
        releaseHandle(handle, false);
        throwJava(env, message.c_str());
        return 0;
    }
    handle->diagnostics.env_created = true;
    collectProviderNames(handle);

    if (enable_neuropilot == JNI_TRUE) {
        if (!registerNeuroPilot(handle)) {
            publishDiagnostics(handle->diagnostics);
            const std::string message = handle->diagnostics.last_error;
            releaseHandle(handle, false);
            throwJava(env, message.c_str());
            return 0;
        }
    }

    bool enumeration_failed = false;
    const std::vector<const OrtEpDevice*> neuropilot_devices =
        collectNeuroPilotDevices(handle, &enumeration_failed);
    if (enable_neuropilot == JNI_TRUE) {
        if (enumeration_failed) {
            publishDiagnostics(handle->diagnostics);
            const std::string message = handle->diagnostics.last_error;
            releaseHandle(handle, true);
            throwJava(env, message.c_str());
            return 0;
        }
        if (neuropilot_devices.empty()) {
            std::string names;
            for (const std::string& name : handle->diagnostics.ep_device_names) {
                if (!names.empty()) {
                    names += ", ";
                }
                names += name.empty() ? "<unnamed>" : name;
            }
            handle->diagnostics.last_error =
                "The NeuroPilot plugin EP loaded but reported no usable EP device"
                " (epDeviceCount=" + std::to_string(handle->diagnostics.ep_device_count) +
                ", devices=[" + names + "]). No CPU session was created instead.";
            publishDiagnostics(handle->diagnostics);
            const std::string message = handle->diagnostics.last_error;
            releaseHandle(handle, true);
            throwJava(env, message.c_str());
            return 0;
        }
    }

    if (!checkStatus(handle, handle->api->CreateSessionOptions(&handle->options),
                     "CreateSessionOptions")) {
        publishDiagnostics(handle->diagnostics);
        const std::string message = "ONNX Runtime session options failed: " + handle->diagnostics.last_error;
        releaseHandle(handle, true);
        throwJava(env, message.c_str());
        return 0;
    }

    if (!neuropilot_devices.empty()) {
        if (!checkStatus(
                handle,
                handle->api->SessionOptionsAppendExecutionProvider_V2(
                    handle->options, handle->env, neuropilot_devices.data(),
                    neuropilot_devices.size(), nullptr, nullptr, 0),
                "SessionOptionsAppendExecutionProvider_V2")) {
            publishDiagnostics(handle->diagnostics);
            const std::string message =
                "The NeuroPilot execution provider could not be attached to the session: " +
                handle->diagnostics.last_error;
            releaseHandle(handle, true);
            throwJava(env, message.c_str());
            return 0;
        }
        handle->diagnostics.ep_appended = true;
    }

    if (!checkStatus(handle, handle->api->CreateSession(handle->env, model.c_str(), handle->options,
                                                        &handle->session),
                     "CreateSession")) {
        publishDiagnostics(handle->diagnostics);
        const std::string message =
            "ONNX Runtime could not create a session for this graph: " + handle->diagnostics.last_error;
        releaseHandle(handle, true);
        throwJava(env, message.c_str());
        return 0;
    }
    handle->diagnostics.session_created = true;
    probeSessionEpInputs(handle);

    publishDiagnostics(handle->diagnostics);
    LOGI("Session created: %s", diagnosticsJson(handle->diagnostics).c_str());
    return static_cast<jlong>(reinterpret_cast<intptr_t>(handle));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_nous_hub_data_ai_NativeOnnxBridge_nativeDiagnostics(JNIEnv* env, jobject /* this */,
                                                             jlong handle_value) {
    std::string json;
    if (handle_value != 0) {
        auto* handle = reinterpret_cast<OnnxHandle*>(handle_value);
        std::lock_guard<std::mutex> lock(handle->run_mutex);
        json = diagnosticsJson(handle->diagnostics);
    } else {
        json = diagnosticsJson(snapshotLastDiagnostics());
    }
    return env->NewStringUTF(json.c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_nous_hub_data_ai_NativeOnnxBridge_nativeLastError(JNIEnv* env, jobject /* this */,
                                                           jlong handle_value) {
    std::string message;
    if (handle_value != 0) {
        auto* handle = reinterpret_cast<OnnxHandle*>(handle_value);
        std::lock_guard<std::mutex> lock(handle->run_mutex);
        message = handle->diagnostics.last_error;
    } else {
        message = snapshotLastDiagnostics().last_error;
    }
    return env->NewStringUTF(message.c_str());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_nous_hub_data_ai_NativeOnnxBridge_nativeGenerate(
    JNIEnv* /* env */,
    jobject /* this */,
    jlong handle_value,
    jstring /* prompt */,
    jboolean /* isolated */,
    jboolean /* collect_execution_profile */,
    jint /* max_new_tokens_override */,
    jobject /* callback */) {
    if (handle_value == 0) {
        return kResultNotReady;
    }
    auto* handle = reinterpret_cast<OnnxHandle*>(handle_value);
    std::lock_guard<std::mutex> lock(handle->run_mutex);
    if (handle->cancelled.load()) {
        return kResultCancelled;
    }
    // Honest failure: the runtime and the session are real, token generation is not implemented.
    handle->diagnostics.last_error = kGenerationPendingMessage;
    publishDiagnostics(handle->diagnostics);
    LOGE("%s", kGenerationPendingMessage);
    return kResultNotImplemented;
}

extern "C" JNIEXPORT void JNICALL
Java_com_nous_hub_data_ai_NativeOnnxBridge_nativeCancel(JNIEnv* /* env */, jobject /* this */,
                                                        jlong handle_value) {
    if (handle_value == 0) {
        return;
    }
    auto* handle = reinterpret_cast<OnnxHandle*>(handle_value);
    handle->cancelled.store(true);
}

extern "C" JNIEXPORT void JNICALL
Java_com_nous_hub_data_ai_NativeOnnxBridge_nativeRelease(JNIEnv* /* env */, jobject /* this */,
                                                         jlong handle_value) {
    if (handle_value == 0) {
        return;
    }
    auto* handle = reinterpret_cast<OnnxHandle*>(handle_value);
    publishDiagnostics(handle->diagnostics);
    releaseHandle(handle, true);
}
