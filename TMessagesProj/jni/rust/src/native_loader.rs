//! Rust replacement for `TMessagesProj/jni/NativeLoader.cpp`.

use crate::jni_abi::{jboolean, jobject, jstring, JNIEnv};

#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_NativeLoader_init(
    _env: *mut JNIEnv,
    _obj: jobject,
    _filepath: jstring,
    _enable: jboolean,
) {
    // Matches NativeLoader.cpp: no-op (breakpad initialization moved to Utilities.setupNativeCrashesListener)
}
