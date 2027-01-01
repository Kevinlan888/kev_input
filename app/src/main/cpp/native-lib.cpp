#include <jni.h>
#include <android/log.h>
#include <atomic>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>

#include "rime_api.h"

#define LOG_TAG "KevRimeJNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

std::mutex g_mutex;
RimeApi* g_api = nullptr;
RimeSessionId g_session_id = 0;
bool g_initialized = false;
std::atomic<bool> g_deploy_failed{false};
std::string g_shared_dir;
std::string g_user_dir;
std::string g_log_dir;

void onRimeNotification(
        void* /* context_object */,
        RimeSessionId /* session_id */,
        const char* message_type,
        const char* message_value) {
    if (!message_type || !message_value) return;
    if (std::strcmp(message_type, "deploy") == 0) {
        if (std::strcmp(message_value, "failure") == 0) {
            g_deploy_failed.store(true);
            LOGE("Rime reported deploy failure");
        } else if (std::strcmp(message_value, "start") == 0) {
            g_deploy_failed.store(false);
        }
    }
}

void fillTraits(RimeTraits& traits) {
    traits.shared_data_dir = g_shared_dir.c_str();
    traits.user_data_dir = g_user_dir.c_str();
    traits.log_dir = g_log_dir.c_str();
    traits.distribution_name = "KevInput";
    traits.distribution_code_name = "KevInput";
    traits.distribution_version = "1.0.0";
    traits.app_name = "rime.kevinput";
}

void ensureChineseModeLocked() {
    if (g_api && g_session_id) {
        g_api->set_option(g_session_id, "ascii_mode", False);
    }
}

std::string jstringToStdString(JNIEnv* env, jstring jstr) {
    if (!jstr) return {};
    const char* chars = env->GetStringUTFChars(jstr, nullptr);
    if (!chars) return {};
    std::string result(chars);
    env->ReleaseStringUTFChars(jstr, chars);
    return result;
}

jbyteArray stdStringToUtf8Bytes(JNIEnv* env, const std::string& str) {
    const jsize len = static_cast<jsize>(str.size());
    jbyteArray arr = env->NewByteArray(len);
    if (arr && len > 0) {
        env->SetByteArrayRegion(arr, 0, len, reinterpret_cast<const jbyte*>(str.data()));
    }
    return arr;
}

}  // namespace

extern "C" {

// Define our own JNI_OnLoad so ART resolves it here instead of falling through
// to the prebuilt librime_jni.so's JNI_OnLoad (which expects Trime's Java classes).
JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* /* vm */, void* /* reserved */) {
    return JNI_VERSION_1_6;
}

JNIEXPORT jboolean JNICALL
Java_com_kevinput_ime_rime_NativeRimeWrapper_nativeStartup(
        JNIEnv* env,
        jobject /* thiz */,
        jstring sharedDir,
        jstring userDir) {
    std::lock_guard<std::mutex> lock(g_mutex);

    if (g_initialized && g_api && g_session_id) {
        return JNI_TRUE;
    }

    g_api = rime_get_api();
    if (!g_api) {
        LOGE("rime_get_api() returned null");
        return JNI_FALSE;
    }

    g_shared_dir = jstringToStdString(env, sharedDir);
    g_user_dir = jstringToStdString(env, userDir);
    g_log_dir = g_user_dir;
    g_deploy_failed.store(false);

    RIME_STRUCT(RimeTraits, traits);
    fillTraits(traits);

    g_api->setup(&traits);
    g_api->set_notification_handler(onRimeNotification, nullptr);
    g_api->initialize(&traits);
    if (g_api->start_maintenance(False)) {
        g_api->join_maintenance_thread();
    }

    g_session_id = g_api->create_session();
    if (!g_session_id) {
        LOGE("Rime create_session() failed");
        g_api->finalize();
        g_initialized = false;
        return JNI_FALSE;
    }

    ensureChineseModeLocked();
    g_initialized = true;
    LOGI("Rime started successfully (session=%lu)", static_cast<unsigned long>(g_session_id));
    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_com_kevinput_ime_rime_NativeRimeWrapper_nativeDeploy(
        JNIEnv* /* env */,
        jobject /* thiz */) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_api || g_shared_dir.empty() || g_user_dir.empty()) {
        return JNI_FALSE;
    }

    if (g_session_id) {
        g_api->destroy_session(g_session_id);
        g_session_id = 0;
    }
    if (g_initialized) {
        g_api->finalize();
        g_initialized = false;
    }

    g_deploy_failed.store(false);
    RIME_STRUCT(RimeTraits, traits);
    fillTraits(traits);
    g_api->initialize(&traits);
    if (g_api->start_maintenance(True)) {
        g_api->join_maintenance_thread();
    }

    g_session_id = g_api->create_session();
    if (!g_session_id) {
        LOGE("Rime deploy failed: create_session() returned 0");
        g_api->finalize();
        g_initialized = false;
        return JNI_FALSE;
    }

    ensureChineseModeLocked();
    g_initialized = true;
    if (g_deploy_failed.load()) {
        LOGW("Rime deploy completed with reported failure");
        return JNI_FALSE;
    }
    LOGI("Rime deploy succeeded");
    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_com_kevinput_ime_rime_NativeRimeWrapper_nativeSelectSchema(
        JNIEnv* env,
        jobject /* thiz */,
        jstring schemaId) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_api || !g_session_id) return JNI_FALSE;
    const std::string schema = jstringToStdString(env, schemaId);
    if (schema.empty()) return JNI_FALSE;
    const Bool ok = g_api->select_schema(g_session_id, schema.c_str());
    ensureChineseModeLocked();
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_kevinput_ime_rime_NativeRimeWrapper_nativeProcessKey(
        JNIEnv* /* env */,
        jobject /* thiz */,
        jint keyCode,
        jint mask) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_api || !g_session_id) return JNI_FALSE;
    const Bool handled = g_api->process_key(g_session_id, keyCode, mask);
    return handled ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jbyteArray JNICALL
Java_com_kevinput_ime_rime_NativeRimeWrapper_nativeGetPreeditUtf8(
        JNIEnv* env,
        jobject /* thiz */) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_api || !g_session_id) return stdStringToUtf8Bytes(env, "");

    RIME_STRUCT(RimeContext, context);
    std::string preedit;
    if (g_api->get_context(g_session_id, &context)) {
        if (context.composition.preedit) {
            preedit = context.composition.preedit;
        }
        g_api->free_context(&context);
    }
    return stdStringToUtf8Bytes(env, preedit);
}

JNIEXPORT jbyteArray JNICALL
Java_com_kevinput_ime_rime_NativeRimeWrapper_nativeGetRawInputUtf8(
        JNIEnv* env,
        jobject /* thiz */) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_api || !g_session_id) return stdStringToUtf8Bytes(env, "");

    const char* raw = g_api->get_input(g_session_id);
    return stdStringToUtf8Bytes(env, raw ? std::string(raw) : std::string());
}

JNIEXPORT jobjectArray JNICALL
Java_com_kevinput_ime_rime_NativeRimeWrapper_nativeGetCandidatesUtf8(
        JNIEnv* env,
        jobject /* thiz */,
        jint limit) {
    std::lock_guard<std::mutex> lock(g_mutex);
    jclass byteArrayClass = env->FindClass("[B");
    if (!byteArrayClass) return nullptr;
    if (!g_api || !g_session_id || limit <= 0) {
        return env->NewObjectArray(0, byteArrayClass, nullptr);
    }

    std::vector<std::string> items;
    items.reserve(static_cast<size_t>(limit));

    RimeCandidateListIterator iterator{};
    if (g_api->candidate_list_begin(g_session_id, &iterator)) {
        while (static_cast<int>(items.size()) < limit && g_api->candidate_list_next(&iterator)) {
            if (iterator.candidate.text) {
                items.emplace_back(iterator.candidate.text);
            }
        }
        g_api->candidate_list_end(&iterator);
    }

    jobjectArray result = env->NewObjectArray(static_cast<jsize>(items.size()), byteArrayClass, nullptr);
    if (!result) return nullptr;
    for (size_t i = 0; i < items.size(); ++i) {
        jbyteArray bytes = stdStringToUtf8Bytes(env, items[i]);
        if (bytes) {
            env->SetObjectArrayElement(result, static_cast<jsize>(i), bytes);
            env->DeleteLocalRef(bytes);
        }
    }
    return result;
}

JNIEXPORT jboolean JNICALL
Java_com_kevinput_ime_rime_NativeRimeWrapper_nativeSelectCandidate(
        JNIEnv* /* env */,
        jobject /* thiz */,
        jint index) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_api || !g_session_id || index < 0) return JNI_FALSE;
    const Bool ok = g_api->select_candidate(g_session_id, static_cast<size_t>(index));
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_kevinput_ime_rime_NativeRimeWrapper_nativeClearComposition(
        JNIEnv* /* env */,
        jobject /* thiz */) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_api || !g_session_id) return;
    g_api->clear_composition(g_session_id);
}

JNIEXPORT jbyteArray JNICALL
Java_com_kevinput_ime_rime_NativeRimeWrapper_nativeGetCommitTextUtf8(
        JNIEnv* env,
        jobject /* thiz */) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_api || !g_session_id) return stdStringToUtf8Bytes(env, "");

    RIME_STRUCT(RimeCommit, commit);
    std::string text;
    if (g_api->get_commit(g_session_id, &commit)) {
        if (commit.text) {
            text = commit.text;
        }
        g_api->free_commit(&commit);
    }
    return stdStringToUtf8Bytes(env, text);
}

JNIEXPORT void JNICALL
Java_com_kevinput_ime_rime_NativeRimeWrapper_nativeShutdown(
        JNIEnv* /* env */,
        jobject /* thiz */) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_api) return;
    if (g_session_id) {
        g_api->destroy_session(g_session_id);
        g_session_id = 0;
    }
    if (g_initialized) {
        g_api->finalize();
        g_initialized = false;
    }
    LOGI("Rime shut down");
}

}  // extern "C"
