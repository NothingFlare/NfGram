//! Rust replacement for `TMessagesProj/jni/webm_encoder.c`.
//!
//! Provides JNI entry points for `WebmEncoder` (VP9/Matroska video sticker
//! encoding) with RAII string management and null-safe pointer handling.

#![allow(non_snake_case, dead_code)]

#[cfg(not(test))]
use crate::jni_abi::{
    get_direct_buffer_address, jboolean, jint, jlong, jobject, jstring, JNIEnv, JniUtfString,
};
#[cfg(not(test))]
use std::os::raw::{c_char, c_int, c_void};

#[cfg(not(test))]
extern "C" {
    fn nfgram_webm_create(
        output_path: *const c_char,
        width: c_int,
        height: c_int,
        fps: c_int,
        bitrate: i64,
    ) -> *mut c_void;
    fn nfgram_webm_write_frame(
        ctx: *mut c_void,
        pixels: *const u8,
        width: c_int,
        height: c_int,
    ) -> bool;
    fn nfgram_webm_stop(ctx: *mut c_void);
}

#[inline]
pub fn validate_encoder_params(width: i32, height: i32, fps: i32, bitrate: i64) -> bool {
    width > 0 && height > 0 && fps > 0 && bitrate > 0
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_video_WebmEncoder_createEncoder(
    env: *mut JNIEnv,
    _obj: jobject,
    output_path: jstring,
    width: jint,
    height: jint,
    fps: jint,
    bitrate: jlong,
) -> jlong {
    let Some(path_str) = JniUtfString::from_raw(env, output_path) else {
        return 0;
    };
    if !validate_encoder_params(width, height, fps, bitrate) {
        return 0;
    }
    let ctx = nfgram_webm_create(path_str.as_ptr(), width, height, fps, bitrate);
    ctx as isize as jlong
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_video_WebmEncoder_writeFrame(
    env: *mut JNIEnv,
    _obj: jobject,
    ptr: jlong,
    argb_pixels: jobject,
    width: jint,
    height: jint,
) -> jboolean {
    if ptr == 0 || argb_pixels.is_null() {
        return 0;
    }
    let pixels = get_direct_buffer_address(env, argb_pixels) as *const u8;
    if pixels.is_null() {
        return 0;
    }
    if nfgram_webm_write_frame(ptr as isize as *mut c_void, pixels, width, height) {
        1
    } else {
        0
    }
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_video_WebmEncoder_stop(
    _env: *mut JNIEnv,
    _obj: jobject,
    ptr: jlong,
) {
    if ptr == 0 {
        return;
    }
    nfgram_webm_stop(ptr as isize as *mut c_void);
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn encoder_param_validation_rejects_invalid_values() {
        assert!(validate_encoder_params(512, 512, 30, 500_000));
        assert!(!validate_encoder_params(0, 512, 30, 500_000));
        assert!(!validate_encoder_params(512, 512, 0, 500_000));
        assert!(!validate_encoder_params(512, 512, 30, 0));
    }
}
