/*
 * Standalone arm64 hook runtime wrapper for NfGram.
 * Links exteraHook (hook-core 1.0.0) + lsplant (6.4-extera.8) from exteraGram 13.2.2
 * and forwards legacy dev.exterahook.runtime.bridge.JniBridgeBindings calls
 * to com.exteragram.hook.runtime.NativeBindings without modifying libtmessages.49.so.
 */

#include <android/log.h>
#include <jni.h>
#include "exterahook.h"

#define TAG "NfGramHook"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

static jclass g_nb_cls = nullptr;
static jmethodID g_mid_init = nullptr;
static jmethodID g_mid_hook = nullptr;
static jmethodID g_mid_unhook = nullptr;
static jmethodID g_mid_is_hooked = nullptr;
static jmethodID g_mid_deopt = nullptr;
static jmethodID g_mid_inheritable = nullptr;
static jmethodID g_mid_alloc = nullptr;
static jmethodID g_mid_invoke_ctor = nullptr;
static jmethodID g_mid_disable_profile = nullptr;
static jmethodID g_mid_disable_hidden = nullptr;

static jboolean fwd_initialize0(JNIEnv *env, jclass) {
    return env->CallStaticBooleanMethod(g_nb_cls, g_mid_init);
}

static jobject fwd_hook0(JNIEnv *env, jclass, jobject ctx, jobject target, jobject callback) {
    return env->CallStaticObjectMethod(g_nb_cls, g_mid_hook, ctx, target, callback);
}

static jboolean fwd_unhook0(JNIEnv *env, jclass, jobject target) {
    return env->CallStaticBooleanMethod(g_nb_cls, g_mid_unhook, target);
}

static jboolean fwd_isHooked0(JNIEnv *env, jclass, jobject target) {
    return env->CallStaticBooleanMethod(g_nb_cls, g_mid_is_hooked, target);
}

static jboolean fwd_deoptimize0(JNIEnv *env, jclass, jobject target) {
    return env->CallStaticBooleanMethod(g_nb_cls, g_mid_deopt, target);
}

static jboolean fwd_makeClassInheritable0(JNIEnv *env, jclass, jclass target) {
    return env->CallStaticBooleanMethod(g_nb_cls, g_mid_inheritable, target);
}

static jobject fwd_allocateInstance0(JNIEnv *env, jclass, jclass type) {
    return env->CallStaticObjectMethod(g_nb_cls, g_mid_alloc, type);
}

static jboolean fwd_invokeConstructor0(JNIEnv *env, jclass, jobject instance, jobject ctor, jobjectArray args) {
    return env->CallStaticBooleanMethod(g_nb_cls, g_mid_invoke_ctor, instance, ctor, args);
}

static jboolean fwd_disableProfileSaver0(JNIEnv *env, jclass) {
    return env->CallStaticBooleanMethod(g_nb_cls, g_mid_disable_profile);
}

static jboolean fwd_disableHiddenApiRestrictions0(JNIEnv *env, jclass) {
    return env->CallStaticBooleanMethod(g_nb_cls, g_mid_disable_hidden);
}

static bool cache_nb_methods(JNIEnv *env, jclass local_nb) {
    g_nb_cls = (jclass) env->NewGlobalRef(local_nb);
    if (!g_nb_cls) return false;
    g_mid_init = env->GetStaticMethodID(g_nb_cls, "initialize0", "()Z");
    g_mid_hook = env->GetStaticMethodID(g_nb_cls, "hook0", "(Ljava/lang/Object;Ljava/lang/reflect/Member;Ljava/lang/reflect/Method;)Ljava/lang/reflect/Method;");
    g_mid_unhook = env->GetStaticMethodID(g_nb_cls, "unhook0", "(Ljava/lang/reflect/Member;)Z");
    g_mid_is_hooked = env->GetStaticMethodID(g_nb_cls, "isHooked0", "(Ljava/lang/reflect/Member;)Z");
    g_mid_deopt = env->GetStaticMethodID(g_nb_cls, "deoptimize0", "(Ljava/lang/reflect/Member;)Z");
    g_mid_inheritable = env->GetStaticMethodID(g_nb_cls, "makeClassInheritable0", "(Ljava/lang/Class;)Z");
    g_mid_alloc = env->GetStaticMethodID(g_nb_cls, "allocateInstance0", "(Ljava/lang/Class;)Ljava/lang/Object;");
    g_mid_invoke_ctor = env->GetStaticMethodID(g_nb_cls, "invokeConstructor0", "(Ljava/lang/Object;Ljava/lang/reflect/Constructor;[Ljava/lang/Object;)Z");
    g_mid_disable_profile = env->GetStaticMethodID(g_nb_cls, "disableProfileSaver0", "()Z");
    g_mid_disable_hidden = env->GetStaticMethodID(g_nb_cls, "disableHiddenApiRestrictions0", "()Z");
    if (env->ExceptionCheck()) {
        env->ExceptionDescribe();
        env->ExceptionClear();
        return false;
    }
    return g_mid_init && g_mid_hook && g_mid_unhook && g_mid_is_hooked &&
           g_mid_deopt && g_mid_inheritable && g_mid_alloc && g_mid_invoke_ctor &&
           g_mid_disable_profile && g_mid_disable_hidden;
}

static bool register_legacy_bridge(JNIEnv *env) {
    jclass old_cls = env->FindClass("dev/exterahook/runtime/bridge/JniBridgeBindings");
    if (!old_cls) {
        if (env->ExceptionCheck()) {
            env->ExceptionDescribe();
            env->ExceptionClear();
        }
        LOGE("JniBridgeBindings not found");
        return false;
    }
    static const JNINativeMethod kMethods[] = {
        {"initialize0", "()Z", (void *) fwd_initialize0},
        {"hook0", "(Ljava/lang/Object;Ljava/lang/reflect/Member;Ljava/lang/reflect/Method;)Ljava/lang/reflect/Method;", (void *) fwd_hook0},
        {"unhook0", "(Ljava/lang/reflect/Member;)Z", (void *) fwd_unhook0},
        {"isHooked0", "(Ljava/lang/reflect/Member;)Z", (void *) fwd_isHooked0},
        {"deoptimize0", "(Ljava/lang/reflect/Member;)Z", (void *) fwd_deoptimize0},
        {"makeClassInheritable0", "(Ljava/lang/Class;)Z", (void *) fwd_makeClassInheritable0},
        {"allocateInstance0", "(Ljava/lang/Class;)Ljava/lang/Object;", (void *) fwd_allocateInstance0},
        {"invokeConstructor0", "(Ljava/lang/Object;Ljava/lang/reflect/Constructor;[Ljava/lang/Object;)Z", (void *) fwd_invokeConstructor0},
        {"disableProfileSaver0", "()Z", (void *) fwd_disableProfileSaver0},
        {"disableHiddenApiRestrictions0", "()Z", (void *) fwd_disableHiddenApiRestrictions0},
    };
    jint rc = env->RegisterNatives(old_cls, kMethods, sizeof(kMethods) / sizeof(kMethods[0]));
    env->DeleteLocalRef(old_cls);
    if (rc != JNI_OK) {
        if (env->ExceptionCheck()) {
            env->ExceptionDescribe();
            env->ExceptionClear();
        }
        LOGE("RegisterNatives(JniBridgeBindings) failed: %d", rc);
        return false;
    }
    LOGI("Registered 10 forwarding natives on JniBridgeBindings");
    return true;
}

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *) {
    LOGI("libnfgram_hook JNI_OnLoad start");
    jint ver = ExteraHookJniOnLoad(vm);
    if (ver < 0) {
        LOGE("ExteraHookJniOnLoad failed: %d", ver);
        return ver;
    }
    JNIEnv *env = nullptr;
    if (vm->GetEnv((void **) &env, JNI_VERSION_1_6) != JNI_OK || !env) {
        LOGE("GetEnv failed after ExteraHookJniOnLoad");
        return JNI_ERR;
    }
    jclass nb = env->FindClass("com/exteragram/hook/runtime/NativeBindings");
    if (!nb) {
        if (env->ExceptionCheck()) {
            env->ExceptionDescribe();
            env->ExceptionClear();
        }
        LOGE("NativeBindings not found");
        return JNI_ERR;
    }
    bool ok = cache_nb_methods(env, nb);
    env->DeleteLocalRef(nb);
    if (!ok) {
        LOGE("Failed caching NativeBindings method IDs");
        return JNI_ERR;
    }
    if (!register_legacy_bridge(env)) {
        return JNI_ERR;
    }
    LOGI("libnfgram_hook JNI_OnLoad complete (ver=0x%x)", ver);
    return ver;
}

JNIEXPORT void JNICALL JNI_OnUnload(JavaVM *vm, void *) {
    JNIEnv *env = nullptr;
    if (g_nb_cls && vm->GetEnv((void **) &env, JNI_VERSION_1_6) == JNI_OK && env) {
        env->DeleteGlobalRef(g_nb_cls);
        g_nb_cls = nullptr;
    }
    ExteraHookJniOnUnload(vm);
}
