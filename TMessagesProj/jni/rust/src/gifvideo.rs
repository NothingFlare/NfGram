//! Rust JNI facade for `TMessagesProj/jni/gifvideo.cpp` (`AnimatedFileDrawable`).
//!
//! Exports `videoOnJNILoad` and all 8 `AnimatedFileDrawable_*` JNI entry points
//! with null-safe pointer/handle validation.

#![allow(non_snake_case, dead_code)]

#[cfg(not(test))]
use crate::jni_abi::{
    jboolean, jclass, jfloat, jint, jintArray, jlong, jobject, jstring, JNIEnv, JavaVM,
};

#[cfg(not(test))]
extern "C" {
    fn nfgram_gifvideo_on_jni_load(vm: *mut JavaVM, env: *mut JNIEnv) -> jint;
    fn nfgram_gifvideo_get_video_info(
        env: *mut JNIEnv,
        clazz: jclass,
        sdk_version: jint,
        src: jstring,
        data: jintArray,
    );
    fn nfgram_gifvideo_create_decoder(
        env: *mut JNIEnv,
        clazz: jclass,
        src: jstring,
        data: jintArray,
        account: jint,
        stream_file_size: jlong,
        stream: jobject,
        preview: jboolean,
    ) -> jlong;
    fn nfgram_gifvideo_destroy_decoder(env: *mut JNIEnv, clazz: jclass, ptr: jlong);
    fn nfgram_gifvideo_stop_decoder(env: *mut JNIEnv, clazz: jclass, ptr: jlong);
    fn nfgram_gifvideo_prepare_to_seek(env: *mut JNIEnv, clazz: jclass, ptr: jlong);
    fn nfgram_gifvideo_seek_to_ms(
        env: *mut JNIEnv,
        clazz: jclass,
        ptr: jlong,
        ms: jlong,
        data: jintArray,
        precise: jboolean,
    );
    fn nfgram_gifvideo_get_frame_at_time(
        env: *mut JNIEnv,
        clazz: jclass,
        ptr: jlong,
        ms: jlong,
        bitmap: jobject,
        data: jintArray,
        stride: jint,
    ) -> jint;
    fn nfgram_gifvideo_get_video_frame(
        env: *mut JNIEnv,
        clazz: jclass,
        ptr: jlong,
        bitmap: jobject,
        data: jintArray,
        stride: jint,
        preview: jboolean,
        start_time: jfloat,
        end_time: jfloat,
        loop_flag: jboolean,
    ) -> jint;
}

#[inline]
pub fn is_valid_decoder_ptr(ptr: i64) -> bool {
    ptr != 0
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn videoOnJNILoad(vm: *mut JavaVM, env: *mut JNIEnv) -> jint {
    nfgram_gifvideo_on_jni_load(vm, env)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_ui_Components_AnimatedFileDrawable_getVideoInfo(
    env: *mut JNIEnv,
    clazz: jclass,
    sdk_version: jint,
    src: jstring,
    data: jintArray,
) {
    if src.is_null() || data.is_null() {
        return;
    }
    nfgram_gifvideo_get_video_info(env, clazz, sdk_version, src, data);
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_ui_Components_AnimatedFileDrawable_createDecoder(
    env: *mut JNIEnv,
    clazz: jclass,
    src: jstring,
    data: jintArray,
    account: jint,
    stream_file_size: jlong,
    stream: jobject,
    preview: jboolean,
) -> jlong {
    if src.is_null() || data.is_null() {
        return 0;
    }
    nfgram_gifvideo_create_decoder(
        env,
        clazz,
        src,
        data,
        account,
        stream_file_size,
        stream,
        preview,
    )
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_ui_Components_AnimatedFileDrawable_destroyDecoder(
    env: *mut JNIEnv,
    clazz: jclass,
    ptr: jlong,
) {
    if !is_valid_decoder_ptr(ptr) {
        return;
    }
    nfgram_gifvideo_destroy_decoder(env, clazz, ptr);
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_ui_Components_AnimatedFileDrawable_stopDecoder(
    env: *mut JNIEnv,
    clazz: jclass,
    ptr: jlong,
) {
    if !is_valid_decoder_ptr(ptr) {
        return;
    }
    nfgram_gifvideo_stop_decoder(env, clazz, ptr);
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_ui_Components_AnimatedFileDrawable_prepareToSeek(
    env: *mut JNIEnv,
    clazz: jclass,
    ptr: jlong,
) {
    if !is_valid_decoder_ptr(ptr) {
        return;
    }
    nfgram_gifvideo_prepare_to_seek(env, clazz, ptr);
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_ui_Components_AnimatedFileDrawable_seekToMs(
    env: *mut JNIEnv,
    clazz: jclass,
    ptr: jlong,
    ms: jlong,
    data: jintArray,
    precise: jboolean,
) {
    if !is_valid_decoder_ptr(ptr) {
        return;
    }
    nfgram_gifvideo_seek_to_ms(env, clazz, ptr, ms, data, precise);
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_ui_Components_AnimatedFileDrawable_getFrameAtTime(
    env: *mut JNIEnv,
    clazz: jclass,
    ptr: jlong,
    ms: jlong,
    bitmap: jobject,
    data: jintArray,
    stride: jint,
) -> jint {
    if !is_valid_decoder_ptr(ptr) || bitmap.is_null() {
        return 0;
    }
    nfgram_gifvideo_get_frame_at_time(env, clazz, ptr, ms, bitmap, data, stride)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_ui_Components_AnimatedFileDrawable_getVideoFrame(
    env: *mut JNIEnv,
    clazz: jclass,
    ptr: jlong,
    bitmap: jobject,
    data: jintArray,
    stride: jint,
    preview: jboolean,
    start_time: jfloat,
    end_time: jfloat,
    loop_flag: jboolean,
) -> jint {
    if !is_valid_decoder_ptr(ptr) {
        return 0;
    }
    nfgram_gifvideo_get_video_frame(
        env, clazz, ptr, bitmap, data, stride, preview, start_time, end_time, loop_flag,
    )
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn decoder_ptr_guard_rejects_null() {
        assert!(!is_valid_decoder_ptr(0));
        assert!(is_valid_decoder_ptr(0x1234));
    }
}
