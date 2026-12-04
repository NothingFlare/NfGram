//! Rust replacement for `TMessagesProj/jni/lottie.cpp`.
//!
//! Implements all 8 JNI entry points for `RLottieDrawable`, including
//! `LottieInfo` lifecycle, precache path & header management, color replacement,
//! Fitzpatrick skin-tone modifiers, and synchronous frame rendering.

#![allow(non_snake_case, dead_code)]

#[cfg(not(test))]
use crate::jni_abi::{
    get_array_length, get_int_array_elements, jboolean, jclass, jdouble, jint, jintArray, jlong,
    jobject, jstring, release_int_array_elements, JNIEnv, JniUtfString,
};
#[cfg(all(not(test), unix))]
use std::ffi::CString;
#[cfg(not(test))]
use std::io::Read;
#[cfg(not(test))]
use std::os::raw::{c_char, c_int, c_void};

#[cfg(not(test))]
extern "C" {
    fn AndroidBitmap_lockPixels(
        env: *mut JNIEnv,
        jbitmap: jobject,
        addr_ptr: *mut *mut c_void,
    ) -> c_int;
    fn AndroidBitmap_unlockPixels(env: *mut JNIEnv, jbitmap: jobject) -> c_int;

    #[cfg(unix)]
    fn utimensat(
        dirfd: c_int,
        pathname: *const c_char,
        times: *const c_void,
        flags: c_int,
    ) -> c_int;

    fn nfgram_rlottie_load_from_data(
        json: *const c_char,
        key: *const c_char,
        color_pairs: *const i32,
        pair_count: usize,
        fitz_modifier: i32,
    ) -> *mut c_void;
    fn nfgram_rlottie_load_from_file(
        path: *const c_char,
        color_pairs: *const i32,
        pair_count: usize,
        fitz_modifier: i32,
    ) -> *mut c_void;
    fn nfgram_rlottie_destroy(anim: *mut c_void);
    fn nfgram_rlottie_total_frame(anim: *mut c_void) -> usize;
    fn nfgram_rlottie_frame_rate(anim: *mut c_void) -> f64;
    fn nfgram_rlottie_duration(anim: *mut c_void) -> f64;
    fn nfgram_rlottie_set_layer_color(
        anim: *mut c_void,
        layer: *const c_char,
        r: f32,
        g: f32,
        b: f32,
    );
    fn nfgram_rlottie_replace_colors(
        anim: *mut c_void,
        color_pairs: *const i32,
        pair_count: usize,
    );
    fn nfgram_rlottie_render_sync(
        anim: *mut c_void,
        frame: usize,
        pixels: *mut u32,
        w: usize,
        h: usize,
        stride: usize,
        clear: bool,
    ) -> bool;
}

pub struct LottieInfo {
    #[cfg(not(test))]
    pub animation: *mut c_void,
    pub frame_count: usize,
    pub fps: i32,
    pub precache: bool,
    pub create_cache: bool,
    pub limit_fps: bool,
    pub path: String,
    pub cache_file: String,
    pub max_frame_size: u32,
    pub image_size: u32,
    pub file_offset: u32,
    pub file_frame: u32,
}

#[cfg(not(test))]
impl Drop for LottieInfo {
    fn drop(&mut self) {
        if !self.animation.is_null() {
            unsafe {
                nfgram_rlottie_destroy(self.animation);
            }
            self.animation = std::ptr::null_mut();
        }
    }
}

pub fn build_cache_paths(
    src_path: &str,
    w: i32,
    h: i32,
    first_color: i32,
    limit_fps: bool,
) -> (Option<String>, String) {
    let mut cache_dir = None;
    let mut cache_file = src_path.to_string();
    if let Some(index) = cache_file.rfind('/') {
        let dir = format!("{}/acache", &cache_file[..index]);
        cache_dir = Some(dir);
        cache_file.insert_str(index, "/acache");
    }
    cache_file.push_str(&format!("{w}_{h}"));
    if first_color != 0 {
        cache_file.push_str(&format!("_{first_color}"));
    }
    if limit_fps {
        cache_file.push_str(".s.cache");
    } else {
        cache_file.push_str(".cache");
    }
    (cache_dir, cache_file)
}

pub fn parse_precache_header(buf: &[u8]) -> Option<(u32, u32)> {
    if buf.len() < 9 || buf[0] == 0 {
        return None;
    }
    let max_frame_size = u32::from_le_bytes([buf[1], buf[2], buf[3], buf[4]]);
    let image_size = u32::from_le_bytes([buf[5], buf[6], buf[7], buf[8]]);
    Some((max_frame_size, image_size))
}

#[cfg(not(test))]
unsafe fn extract_colors(env: *mut JNIEnv, color_replacement: jintArray) -> (Vec<i32>, i32) {
    if color_replacement.is_null() {
        return (Vec::new(), 0);
    }
    let arr = get_int_array_elements(env, color_replacement);
    if arr.is_null() {
        return (Vec::new(), 0);
    }
    let len = get_array_length(env, color_replacement) as usize;
    let pair_count = len / 2;
    let mut pairs = Vec::with_capacity(pair_count * 2);
    let mut first_color = 0i32;
    for a in 0..pair_count {
        let k = *arr.add(a * 2);
        let v = *arr.add(a * 2 + 1);
        pairs.push(k);
        pairs.push(v);
        if first_color == 0 {
            first_color = v;
        }
    }
    release_int_array_elements(env, color_replacement, arr, 0);
    (pairs, first_color)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_ui_Components_RLottieDrawable_create(
    env: *mut JNIEnv,
    _clazz: jclass,
    src: jstring,
    json: jstring,
    w: jint,
    h: jint,
    data: jintArray,
    precache: jboolean,
    color_replacement: jintArray,
    limit_fps: jboolean,
    fitz_modifier: jint,
) -> jlong {
    let (colors, first_color) = extract_colors(env, color_replacement);
    let src_jstr = JniUtfString::from_raw(env, src);
    let src_ptr = src_jstr.as_ref().map_or(std::ptr::null(), |s| s.as_ptr());
    let path_str = src_jstr
        .as_ref()
        .map(|s| s.as_c_str().to_string_lossy().into_owned())
        .unwrap_or_default();

    let color_ptr = if colors.is_empty() {
        std::ptr::null()
    } else {
        colors.as_ptr()
    };
    let pair_count = colors.len() / 2;

    let animation = if !json.is_null() {
        if let Some(json_jstr) = JniUtfString::from_raw(env, json) {
            nfgram_rlottie_load_from_data(
                json_jstr.as_ptr(),
                src_ptr,
                color_ptr,
                pair_count,
                fitz_modifier,
            )
        } else {
            std::ptr::null_mut()
        }
    } else {
        nfgram_rlottie_load_from_file(src_ptr, color_ptr, pair_count, fitz_modifier)
    };

    if animation.is_null() {
        return 0;
    }

    let frame_count = nfgram_rlottie_total_frame(animation);
    let frame_rate = nfgram_rlottie_frame_rate(animation);
    let fps = frame_rate as i32;
    if fps > 60 || frame_count > 600 {
        nfgram_rlottie_destroy(animation);
        return 0;
    }

    let precache_bool = precache != 0;
    let limit_fps_bool = limit_fps != 0;
    let mut create_cache = false;
    let mut cache_file = String::new();
    let mut max_frame_size = 0u32;
    let mut image_size = 0u32;
    let mut file_offset = 0u32;

    if precache_bool {
        let (cache_dir, built_cache_file) =
            build_cache_paths(&path_str, w, h, first_color, limit_fps_bool);
        if let Some(dir) = cache_dir {
            let _ = std::fs::create_dir_all(dir);
        }
        cache_file = built_cache_file;
        match std::fs::OpenOptions::new()
            .read(true)
            .write(true)
            .open(&cache_file)
        {
            Err(_) => {
                create_cache = true;
            }
            Ok(mut f) => {
                let mut hdr = [0u8; 9];
                let n = f.read(&mut hdr).unwrap_or(0);
                if n >= 1 && hdr[0] != 0 {
                    if n == 9 {
                        if let Some((mf, isz)) = parse_precache_header(&hdr) {
                            max_frame_size = mf;
                            image_size = isz;
                        }
                    }
                    file_offset = 9;
                    #[cfg(unix)]
                    if let Ok(c_path) = CString::new(cache_file.as_str()) {
                        utimensat(0, c_path.as_ptr(), std::ptr::null(), 0);
                    }
                } else {
                    create_cache = true;
                }
            }
        }
    }

    if !data.is_null() {
        let data_arr = get_int_array_elements(env, data);
        if !data_arr.is_null() {
            *data_arr.add(0) = frame_count as jint;
            *data_arr.add(1) = frame_rate as jint;
            *data_arr.add(2) = if create_cache { 1 } else { 0 };
            release_int_array_elements(env, data, data_arr, 0);
        }
    }

    let info = Box::new(LottieInfo {
        animation,
        frame_count,
        fps,
        precache: precache_bool,
        create_cache,
        limit_fps: limit_fps_bool,
        path: path_str,
        cache_file,
        max_frame_size,
        image_size,
        file_offset,
        file_frame: 0,
    });
    Box::into_raw(info) as isize as jlong
}

#[cfg(not(test))]
unsafe fn load_temp_animation(
    env: *mut JNIEnv,
    src: jstring,
    json: jstring,
) -> *mut c_void {
    let src_jstr = JniUtfString::from_raw(env, src);
    let src_ptr = src_jstr.as_ref().map_or(std::ptr::null(), |s| s.as_ptr());
    if !json.is_null() {
        if let Some(json_jstr) = JniUtfString::from_raw(env, json) {
            nfgram_rlottie_load_from_data(json_jstr.as_ptr(), src_ptr, std::ptr::null(), 0, 0)
        } else {
            std::ptr::null_mut()
        }
    } else {
        nfgram_rlottie_load_from_file(src_ptr, std::ptr::null(), 0, 0)
    }
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_ui_Components_RLottieDrawable_getFramesCount(
    env: *mut JNIEnv,
    _clazz: jclass,
    src: jstring,
    json: jstring,
) -> jlong {
    let anim = load_temp_animation(env, src, json);
    if anim.is_null() {
        return 0;
    }
    let frames = nfgram_rlottie_total_frame(anim) as jlong;
    nfgram_rlottie_destroy(anim);
    frames
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_ui_Components_RLottieDrawable_getDuration(
    env: *mut JNIEnv,
    _clazz: jclass,
    src: jstring,
    json: jstring,
) -> jdouble {
    let anim = load_temp_animation(env, src, json);
    if anim.is_null() {
        return 0.0;
    }
    let duration = nfgram_rlottie_duration(anim);
    nfgram_rlottie_destroy(anim);
    duration
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_ui_Components_RLottieDrawable_createWithJson(
    env: *mut JNIEnv,
    _clazz: jclass,
    json: jstring,
    name: jstring,
    data: jintArray,
    color_replacement: jintArray,
) -> jlong {
    let (colors, _) = extract_colors(env, color_replacement);
    let json_jstr = JniUtfString::from_raw(env, json);
    let name_jstr = JniUtfString::from_raw(env, name);

    let json_ptr = json_jstr.as_ref().map_or(std::ptr::null(), |s| s.as_ptr());
    let name_ptr = name_jstr.as_ref().map_or(std::ptr::null(), |s| s.as_ptr());
    let color_ptr = if colors.is_empty() {
        std::ptr::null()
    } else {
        colors.as_ptr()
    };

    let animation = nfgram_rlottie_load_from_data(json_ptr, name_ptr, color_ptr, colors.len() / 2, 0);
    if animation.is_null() {
        return 0;
    }

    let frame_count = nfgram_rlottie_total_frame(animation);
    let frame_rate = nfgram_rlottie_frame_rate(animation);

    if !data.is_null() {
        let data_arr = get_int_array_elements(env, data);
        if !data_arr.is_null() {
            *data_arr.add(0) = frame_count as jint;
            *data_arr.add(1) = frame_rate as jint;
            *data_arr.add(2) = 0;
            release_int_array_elements(env, data, data_arr, 0);
        }
    }

    let info = Box::new(LottieInfo {
        animation,
        frame_count,
        fps: frame_rate as i32,
        precache: false,
        create_cache: false,
        limit_fps: false,
        path: String::new(),
        cache_file: String::new(),
        max_frame_size: 0,
        image_size: 0,
        file_offset: 0,
        file_frame: 0,
    });
    Box::into_raw(info) as isize as jlong
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_ui_Components_RLottieDrawable_destroy(
    _env: *mut JNIEnv,
    _clazz: jclass,
    ptr: jlong,
) {
    if ptr == 0 {
        return;
    }
    drop(Box::from_raw(ptr as isize as *mut LottieInfo));
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_ui_Components_RLottieDrawable_setLayerColor(
    env: *mut JNIEnv,
    _clazz: jclass,
    ptr: jlong,
    layer: jstring,
    color: jint,
) {
    if ptr == 0 || layer.is_null() {
        return;
    }
    let info = &*(ptr as isize as *const LottieInfo);
    if let Some(layer_jstr) = JniUtfString::from_raw(env, layer) {
        let r = ((color & 0xff) as f32) / 255.0;
        let g = (((color >> 8) & 0xff) as f32) / 255.0;
        let b = (((color >> 16) & 0xff) as f32) / 255.0;
        nfgram_rlottie_set_layer_color(info.animation, layer_jstr.as_ptr(), r, g, b);
    }
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_ui_Components_RLottieDrawable_replaceColors(
    env: *mut JNIEnv,
    _clazz: jclass,
    ptr: jlong,
    color_replacement: jintArray,
) {
    if ptr == 0 || color_replacement.is_null() {
        return;
    }
    let info = &*(ptr as isize as *const LottieInfo);
    let (colors, _) = extract_colors(env, color_replacement);
    if !colors.is_empty() {
        nfgram_rlottie_replace_colors(info.animation, colors.as_ptr(), colors.len() / 2);
    }
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_ui_Components_RLottieDrawable_getFrame(
    env: *mut JNIEnv,
    _clazz: jclass,
    ptr: jlong,
    frame: jint,
    bitmap: jobject,
    w: jint,
    h: jint,
    stride: jint,
    clear: jboolean,
) -> jint {
    if ptr == 0 || bitmap.is_null() {
        return 0;
    }
    let info = &*(ptr as isize as *const LottieInfo);
    let mut pixels: *mut c_void = std::ptr::null_mut();
    let mut result = false;
    if AndroidBitmap_lockPixels(env, bitmap, &mut pixels) >= 0 && !pixels.is_null() {
        result = nfgram_rlottie_render_sync(
            info.animation,
            frame as usize,
            pixels as *mut u32,
            w as usize,
            h as usize,
            stride as usize,
            clear != 0,
        );
        AndroidBitmap_unlockPixels(env, bitmap);
    }
    if !result {
        return -5;
    }
    frame
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn cache_path_matches_lottie_convention() {
        let (dir, file) = build_cache_paths("/data/user/0/app/files/sticker.tgs", 512, 512, -16777216, true);
        assert_eq!(dir.as_deref(), Some("/data/user/0/app/files/acache"));
        assert_eq!(
            file,
            "/data/user/0/app/files/acache/sticker.tgs512_512_-16777216.s.cache"
        );
    }

    #[test]
    fn precache_header_rejects_uninitialized_and_parses_valid() {
        assert_eq!(parse_precache_header(&[0, 1, 0, 0, 0, 2, 0, 0, 0]), None);
        assert_eq!(
            parse_precache_header(&[1, 0x10, 0x00, 0x00, 0x00, 0x20, 0x00, 0x00, 0x00]),
            Some((16, 32))
        );
    }
}
