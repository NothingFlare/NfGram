//! Standalone `libnfgram_rust.so` (`cdylib`) for NfGram 13.1.1.
//!
//! Exports and overrides high-impact native kernels (`stackBlurBitmap`,
//! `generateGradient`, `needInvert`, `pinBitmap`, `unpinBitmap`, `readlink`,
//! `readlinkFd`, `getDirSize`, `getLastUsageFileTime`, `clearDir`,
//! `getWaveform2`, `MrzRecognizer_*`) via `JNI_OnLoad` -> `RegisterNatives`.

#![allow(non_snake_case, dead_code)]

#[path = "../../rust/src/jni_abi.rs"]
pub mod jni_abi;

#[path = "../../rust/src/tgnet/mod.rs"]
pub mod tgnet;

#[path = "../../rust/src/fast_edge.rs"]
pub mod fast_edge;

#[path = "../../rust/src/genann.rs"]
pub mod genann;

#[path = "../../rust/src/secureid_ocr.rs"]
pub mod secureid_ocr;

pub mod crypto;
pub mod dh_prime;
pub mod emoji;
pub mod gzip;
pub mod hash_hex;
pub mod image_kernels;
pub mod opus_check;
pub mod sha256;
pub mod svg;
pub mod updater;
pub mod yuv;

use jni_abi::{
    delete_local_ref, exception_clear, exception_check, find_class, get_array_length,
    get_byte_array_elements, get_direct_buffer_address, get_direct_buffer_capacity,
    get_int_array_elements,
    get_short_array_elements, jboolean, jbyte, jbyteArray, jclass, jfloat, jint, jintArray,
    jlong, jobject, jshortArray, jstring, new_byte_array, new_string_utf_str, register_natives,
    release_byte_array_elements, release_int_array_elements, release_short_array_elements,
    set_byte_array_region, JNIEnv, JNINativeMethod, JniUtfString, JavaVM, JNI_ABORT, JNI_OK,
    JNI_VERSION_1_6,
};
use std::cell::RefCell;
use std::ffi::CStr;
use std::os::raw::{c_int, c_void};
use std::path::Path;
use std::time::UNIX_EPOCH;

#[repr(C)]
#[derive(Default)]
struct AndroidBitmapInfo {
    width: u32,
    height: u32,
    stride: u32,
    format: i32,
    flags: u32,
}

const ANDROID_BITMAP_RESULT_SUCCESS: i32 = 0;
const ANDROID_BITMAP_FORMAT_RGBA_8888: i32 = 1;

extern "C" {
    fn AndroidBitmap_getInfo(
        env: *mut JNIEnv,
        jbitmap: jobject,
        info: *mut AndroidBitmapInfo,
    ) -> c_int;
    fn AndroidBitmap_lockPixels(
        env: *mut JNIEnv,
        jbitmap: jobject,
        addr_ptr: *mut *mut c_void,
    ) -> c_int;
    fn AndroidBitmap_unlockPixels(env: *mut JNIEnv, jbitmap: jobject) -> c_int;
}

// ---------------------------------------------------------------------------
// Optimized pixel kernels (stackBlurBitmap, generateGradient, needInvert)
// ---------------------------------------------------------------------------
#[derive(Default)]
struct StackBlurScratch {
    rgba: Vec<i32>,
    stack: Vec<i32>,
    vmin: Vec<i32>,
    dv: Vec<i32>,
    cached_divsum: usize,
}

#[derive(Default)]
struct GradientPixelCache {
    width: usize,
    height: usize,
    coords: Vec<f32>,
}

thread_local! {
    static STACK_BLUR_SCRATCH: RefCell<StackBlurScratch> = RefCell::new(StackBlurScratch::default());
    static GRADIENT_CACHE: RefCell<GradientPixelCache> = RefCell::new(GradientPixelCache::default());
}

unsafe extern "C" fn rust_stack_blur_bitmap(
    env: *mut JNIEnv,
    _clazz: jclass,
    bitmap: jobject,
    radius: jint,
) {
    if bitmap.is_null() || radius < 1 {
        return;
    }
    let mut info = AndroidBitmapInfo::default();
    if AndroidBitmap_getInfo(env, bitmap, &mut info) != ANDROID_BITMAP_RESULT_SUCCESS {
        return;
    }
    if info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 {
        return;
    }
    let mut pixels_raw: *mut c_void = std::ptr::null_mut();
    if AndroidBitmap_lockPixels(env, bitmap, &mut pixels_raw) < 0 || pixels_raw.is_null() {
        return;
    }
    let w = info.width as usize;
    let h = info.height as usize;
    let stride = info.stride as usize;
    let rad = radius as usize;
    if w > 0 && h > 0 && stride >= w * 4 {
        let pixels = std::slice::from_raw_parts_mut(pixels_raw as *mut u8, h * stride);
        let wm = w - 1;
        let hm = h - 1;
        let wh = w * h;
        let div = rad * 2 + 1;
        let r1 = (rad + 1) as i32;
        let half_div = (div + 1) >> 1;
        let divsum = half_div * half_div;
        let dvcount = 256 * divsum;

        STACK_BLUR_SCRATCH.with(|cell| {
            let mut sc = cell.borrow_mut();
            sc.rgba.resize(wh * 4, 0);
            sc.stack.resize(div * 4, 0);
            sc.vmin.resize(w.max(h), 0);
            if sc.cached_divsum != divsum || sc.dv.len() < dvcount {
                sc.dv.resize(dvcount, 0);
                for (i, slot) in sc.dv[..dvcount].iter_mut().enumerate() {
                    *slot = (i / divsum) as i32;
                }
                sc.cached_divsum = divsum;
            }
            let StackBlurScratch {
                rgba,
                stack,
                vmin,
                dv,
                ..
            } = &mut *sc;

            let mut yi = 0usize;
            for y in 0..h {
                let (mut rinsum, mut ginsum, mut binsum, mut ainsum) = (0i32, 0i32, 0i32, 0i32);
                let (mut routsum, mut goutsum, mut boutsum, mut aoutsum) = (0i32, 0i32, 0i32, 0i32);
                let (mut rsum, mut gsum, mut bsum, mut asum) = (0i32, 0i32, 0i32, 0i32);
                let rad_i = rad as isize;
                for i in -rad_i..=rad_i {
                    let s_idx = ((i + rad_i) as usize) * 4;
                    let px_x = (i.max(0) as usize).min(wm);
                    let off = y * stride + px_x * 4;
                    let (sr, sg, sb, sa) = (
                        pixels[off] as i32,
                        pixels[off + 1] as i32,
                        pixels[off + 2] as i32,
                        pixels[off + 3] as i32,
                    );
                    stack[s_idx] = sr;
                    stack[s_idx + 1] = sg;
                    stack[s_idx + 2] = sb;
                    stack[s_idx + 3] = sa;
                    let rbs = r1 - (i.abs() as i32);
                    rsum += sr * rbs;
                    gsum += sg * rbs;
                    bsum += sb * rbs;
                    asum += sa * rbs;
                    if i > 0 {
                        rinsum += sr;
                        ginsum += sg;
                        binsum += sb;
                        ainsum += sa;
                    } else {
                        routsum += sr;
                        goutsum += sg;
                        boutsum += sb;
                        aoutsum += sa;
                    }
                }
                let mut stackpointer = rad;
                for x in 0..w {
                    let p4 = yi * 4;
                    rgba[p4] = dv[rsum as usize];
                    rgba[p4 + 1] = dv[gsum as usize];
                    rgba[p4 + 2] = dv[bsum as usize];
                    rgba[p4 + 3] = dv[asum as usize];
                    rsum -= routsum;
                    gsum -= goutsum;
                    bsum -= boutsum;
                    asum -= aoutsum;
                    let s_out = ((stackpointer + div - rad) % div) * 4;
                    routsum -= stack[s_out];
                    goutsum -= stack[s_out + 1];
                    boutsum -= stack[s_out + 2];
                    aoutsum -= stack[s_out + 3];
                    if y == 0 {
                        vmin[x] = (x + rad + 1).min(wm) as i32;
                    }
                    let off = y * stride + (vmin[x] as usize) * 4;
                    let (nr, ng, nb, na) = (
                        pixels[off] as i32,
                        pixels[off + 1] as i32,
                        pixels[off + 2] as i32,
                        pixels[off + 3] as i32,
                    );
                    stack[s_out] = nr;
                    stack[s_out + 1] = ng;
                    stack[s_out + 2] = nb;
                    stack[s_out + 3] = na;
                    rinsum += nr;
                    ginsum += ng;
                    binsum += nb;
                    ainsum += na;
                    rsum += rinsum;
                    gsum += ginsum;
                    bsum += binsum;
                    asum += ainsum;
                    stackpointer = (stackpointer + 1) % div;
                    let s_in = stackpointer * 4;
                    routsum += stack[s_in];
                    goutsum += stack[s_in + 1];
                    boutsum += stack[s_in + 2];
                    aoutsum += stack[s_in + 3];
                    rinsum -= stack[s_in];
                    ginsum -= stack[s_in + 1];
                    binsum -= stack[s_in + 2];
                    ainsum -= stack[s_in + 3];
                    yi += 1;
                }
            }

            for x in 0..w {
                let (mut rinsum, mut ginsum, mut binsum, mut ainsum) = (0i32, 0i32, 0i32, 0i32);
                let (mut routsum, mut goutsum, mut boutsum, mut aoutsum) = (0i32, 0i32, 0i32, 0i32);
                let (mut rsum, mut gsum, mut bsum, mut asum) = (0i32, 0i32, 0i32, 0i32);
                let rad_i = rad as isize;
                let mut yp = -rad_i * (w as isize);
                for i in -rad_i..=rad_i {
                    let p4 = ((yp.max(0) as usize) + x) * 4;
                    let (sr, sg, sb, sa) = (rgba[p4], rgba[p4 + 1], rgba[p4 + 2], rgba[p4 + 3]);
                    let s_idx = ((i + rad_i) as usize) * 4;
                    stack[s_idx] = sr;
                    stack[s_idx + 1] = sg;
                    stack[s_idx + 2] = sb;
                    stack[s_idx + 3] = sa;
                    let rbs = r1 - (i.abs() as i32);
                    rsum += sr * rbs;
                    gsum += sg * rbs;
                    bsum += sb * rbs;
                    asum += sa * rbs;
                    if i > 0 {
                        rinsum += sr;
                        ginsum += sg;
                        binsum += sb;
                        ainsum += sa;
                    } else {
                        routsum += sr;
                        goutsum += sg;
                        boutsum += sb;
                        aoutsum += sa;
                    }
                    if i < (hm as isize) {
                        yp += w as isize;
                    }
                }
                let mut stackpointer = rad;
                for y in 0..h {
                    let off = stride * y + x * 4;
                    pixels[off] = dv[rsum as usize] as u8;
                    pixels[off + 1] = dv[gsum as usize] as u8;
                    pixels[off + 2] = dv[bsum as usize] as u8;
                    pixels[off + 3] = dv[asum as usize] as u8;
                    rsum -= routsum;
                    gsum -= goutsum;
                    bsum -= boutsum;
                    asum -= aoutsum;
                    let s_out = ((stackpointer + div - rad) % div) * 4;
                    routsum -= stack[s_out];
                    goutsum -= stack[s_out + 1];
                    boutsum -= stack[s_out + 2];
                    aoutsum -= stack[s_out + 3];
                    if x == 0 {
                        vmin[y] = ((y + rad + 1).min(hm) * w) as i32;
                    }
                    let p4 = (x + (vmin[y] as usize)) * 4;
                    let (nr, ng, nb, na) = (rgba[p4], rgba[p4 + 1], rgba[p4 + 2], rgba[p4 + 3]);
                    stack[s_out] = nr;
                    stack[s_out + 1] = ng;
                    stack[s_out + 2] = nb;
                    stack[s_out + 3] = na;
                    rinsum += nr;
                    ginsum += ng;
                    binsum += nb;
                    ainsum += na;
                    rsum += rinsum;
                    gsum += ginsum;
                    bsum += binsum;
                    asum += ainsum;
                    stackpointer = (stackpointer + 1) % div;
                    let s_in = stackpointer * 4;
                    routsum += stack[s_in];
                    goutsum += stack[s_in + 1];
                    boutsum += stack[s_in + 2];
                    aoutsum += stack[s_in + 3];
                    rinsum -= stack[s_in];
                    ginsum -= stack[s_in + 1];
                    binsum -= stack[s_in + 2];
                    ainsum -= stack[s_in + 3];
                }
            }
        });
    }
    AndroidBitmap_unlockPixels(env, bitmap);
}

#[inline]
fn gather_positions_fixed(phase: i32) -> [(f32, f32); 4] {
    const POSITIONS: [(f32, f32); 8] = [
        (0.80, 0.10),
        (0.60, 0.20),
        (0.35, 0.25),
        (0.25, 0.60),
        (0.20, 0.90),
        (0.40, 0.80),
        (0.65, 0.75),
        (0.75, 0.40),
    ];
    let mut result = [(0.0f32, 0.0f32); 4];
    for (i, slot) in result.iter_mut().enumerate() {
        let pos = ((phase as isize + (i as isize) * 2).rem_euclid(8)) as usize;
        let (px, py) = POSITIONS[pos];
        *slot = (px, 1.0 - py);
    }
    result
}

unsafe extern "C" fn rust_generate_gradient(
    env: *mut JNIEnv,
    _clazz: jclass,
    bitmap: jobject,
    unpin: jboolean,
    phase: jint,
    progress: jfloat,
    width: jint,
    height: jint,
    stride: jint,
    colors: jintArray,
) {
    if bitmap.is_null() || colors.is_null() || width <= 0 || height <= 0 || stride <= 0 {
        return;
    }
    let mut pixels_raw: *mut c_void = std::ptr::null_mut();
    if AndroidBitmap_lockPixels(env, bitmap, &mut pixels_raw) < 0 || pixels_raw.is_null() {
        return;
    }
    let colors_ptr = get_int_array_elements(env, colors);
    if colors_ptr.is_null() {
        if unpin != 0 {
            AndroidBitmap_unlockPixels(env, bitmap);
        }
        return;
    }

    let w = width as usize;
    let h = height as usize;
    let st = stride as usize;
    let pixels = std::slice::from_raw_parts_mut(pixels_raw as *mut u8, h * st);
    let colors_bytes = std::slice::from_raw_parts(colors_ptr as *const u8, 16);

    let previous_phase = if phase + 1 > 7 { 0 } else { phase + 1 };
    let previous = gather_positions_fixed(previous_phase);
    let current = gather_positions_fixed(phase);
    let colors_count = if colors_bytes[12] == 0
        && colors_bytes[13] == 0
        && colors_bytes[14] == 0
        && colors_bytes[15] == 0
    {
        3usize
    } else {
        4usize
    };

    let mut color_pos = [(0.0f32, 0.0f32); 4];
    let mut color_rgb = [(0.0f32, 0.0f32, 0.0f32); 4];
    for i in 0..colors_count {
        color_pos[i] = (
            previous[i].0 + (current[i].0 - previous[i].0) * progress,
            previous[i].1 + (current[i].1 - previous[i].1) * progress,
        );
        color_rgb[i] = (
            (colors_bytes[i * 4] as f32) / 255.0,
            (colors_bytes[i * 4 + 1] as f32) / 255.0,
            (colors_bytes[i * 4 + 2] as f32) / 255.0,
        );
    }

    GRADIENT_CACHE.with(|cell| {
        let mut cache = cell.borrow_mut();
        if cache.width != w || cache.height != h || cache.coords.len() != w * h * 2 {
            cache.width = w;
            cache.height = h;
            cache.coords.resize(w * h * 2, 0.0);
            let wf = w as f32;
            let hf = h as f32;
            for y in 0..h {
                let center_y = (y as f32) / hf - 0.5;
                let center_y2 = center_y * center_y;
                for x in 0..w {
                    let center_x = (x as f32) / wf - 0.5;
                    let center_dist = (center_x * center_x + center_y2).sqrt();
                    let swirl = 0.35 * center_dist;
                    let theta = swirl * swirl * 0.8 * 8.0;
                    let (sin_t, cos_t) = theta.sin_cos();
                    let idx = (y * w + x) * 2;
                    cache.coords[idx] = (0.5 + center_x * cos_t - center_y * sin_t).clamp(0.0, 1.0);
                    cache.coords[idx + 1] =
                        (0.5 + center_x * sin_t + center_y * cos_t).clamp(0.0, 1.0);
                }
            }
        }
        let coords = &cache.coords;
        image_kernels::render_gradient_pixels(
            coords,
            pixels,
            w,
            h,
            st,
            &color_pos,
            &color_rgb,
            colors_count,
        );
    });

    release_int_array_elements(env, colors, colors_ptr, JNI_ABORT);
    if unpin != 0 {
        AndroidBitmap_unlockPixels(env, bitmap);
    }
}

unsafe extern "C" fn rust_pin_bitmap(env: *mut JNIEnv, _clazz: jclass, bitmap: jobject) -> jint {
    if bitmap.is_null() {
        return 0;
    }
    let mut pixels: *mut c_void = std::ptr::null_mut();
    if AndroidBitmap_lockPixels(env, bitmap, &mut pixels) >= 0 {
        1
    } else {
        0
    }
}

unsafe extern "C" fn rust_unpin_bitmap(env: *mut JNIEnv, _clazz: jclass, bitmap: jobject) {
    if !bitmap.is_null() {
        AndroidBitmap_unlockPixels(env, bitmap);
    }
}

unsafe extern "C" fn rust_blur_bitmap(
    env: *mut JNIEnv,
    _clazz: jclass,
    bitmap: jobject,
    radius: jint,
    unpin: jint,
    width: jint,
    height: jint,
    stride: jint,
) {
    if bitmap.is_null() || width <= 0 || height <= 0 || stride <= 0 {
        return;
    }
    let mut pixels_raw: *mut c_void = std::ptr::null_mut();
    if AndroidBitmap_lockPixels(env, bitmap, &mut pixels_raw) < 0 || pixels_raw.is_null() {
        return;
    }
    let w = width as usize;
    let h = height as usize;
    let st = stride as usize;
    let is_565 = st == w * 2;
    let pixels = std::slice::from_raw_parts_mut(pixels_raw as *mut u8, h * st);
    image_kernels::fast_blur_rgba_or_565(pixels, w, h, st, radius, is_565);
    if unpin != 0 {
        AndroidBitmap_unlockPixels(env, bitmap);
    }
}

unsafe extern "C" fn rust_calc_cdt(
    env: *mut JNIEnv,
    _clazz: jclass,
    hsv_buffer: jobject,
    width: jint,
    height: jint,
    buffer: jobject,
    calc_buffer: jobject,
) {
    if hsv_buffer.is_null() || buffer.is_null() || calc_buffer.is_null() || width <= 0 || height <= 0 {
        return;
    }
    let hsv_ptr = get_direct_buffer_address(env, hsv_buffer) as *const u8;
    let res_ptr = get_direct_buffer_address(env, buffer) as *mut u8;
    let calc_ptr = get_direct_buffer_address(env, calc_buffer) as *mut u32;
    if hsv_ptr.is_null() || res_ptr.is_null() || calc_ptr.is_null() {
        return;
    }
    let w = width as usize;
    let h = height as usize;
    let hsv = std::slice::from_raw_parts(hsv_ptr, w * h * 4);
    let res = std::slice::from_raw_parts_mut(res_ptr, 16 * 256 * 4);
    let calc = std::slice::from_raw_parts_mut(calc_ptr, 16 * 2 + 16 * 256 * 2);
    image_kernels::calc_cdt_buffers(hsv, w, h, res, calc);
}

unsafe extern "C" fn rust_draw_dithered_gradient(
    env: *mut JNIEnv,
    _clazz: jclass,
    bitmap: jobject,
    colors: jintArray,
    start_x: jint,
    start_y: jint,
    end_x: jint,
    end_y: jint,
) {
    if bitmap.is_null() || colors.is_null() {
        return;
    }
    let mut info = AndroidBitmapInfo::default();
    if AndroidBitmap_getInfo(env, bitmap, &mut info) != ANDROID_BITMAP_RESULT_SUCCESS
        || info.format != ANDROID_BITMAP_FORMAT_RGBA_8888
    {
        return;
    }
    let mut pixels_raw: *mut c_void = std::ptr::null_mut();
    if AndroidBitmap_lockPixels(env, bitmap, &mut pixels_raw) < 0 || pixels_raw.is_null() {
        return;
    }
    let colors_ptr = get_int_array_elements(env, colors);
    if !colors_ptr.is_null() {
        let w = info.width as usize;
        let h = info.height as usize;
        let st = info.stride as usize;
        let pixels = std::slice::from_raw_parts_mut(pixels_raw as *mut u8, h * st);
        let colors_bytes = std::slice::from_raw_parts(colors_ptr as *const u8, 8);
        image_kernels::draw_dithered_gradient_rgba8888(
            pixels, w, h, st, colors_bytes, start_x, start_y, end_x, end_y,
        );
        release_int_array_elements(env, colors, colors_ptr, JNI_ABORT);
    }
    AndroidBitmap_unlockPixels(env, bitmap);
}

unsafe extern "C" fn rust_need_invert(
    env: *mut JNIEnv,
    _clazz: jclass,
    bitmap: jobject,
    unpin: jint,
    width: jint,
    height: jint,
    stride: jint,
) -> jint {
    if bitmap.is_null()
        || width <= 0
        || height <= 0
        || stride <= 0
        || stride != width * 4
        || (width as usize) * (height as usize) > 150 * 150
    {
        return 0;
    }
    let mut pixels_raw: *mut c_void = std::ptr::null_mut();
    if AndroidBitmap_lockPixels(env, bitmap, &mut pixels_raw) < 0 || pixels_raw.is_null() {
        return 0;
    }
    let w = width as usize;
    let h = height as usize;
    let st = stride as usize;
    let pix = std::slice::from_raw_parts(pixels_raw as *const u8, h * st);
    let mut has_alpha = false;
    let mut matching = 0.0f32;
    let mut total = 0.0f32;
    for y in 0..h {
        for x in 0..w {
            let idx = y * st + x * 4;
            let alpha = (pix[idx + 3] as f32) / 255.0;
            let r = ((pix[idx] as f32) * alpha) as u8;
            let g = ((pix[idx + 1] as f32) * alpha) as u8;
            let b = ((pix[idx + 2] as f32) * alpha) as u8;
            let cmax = r.max(g).max(b);
            let cmin = r.min(g).min(b);
            let brightness = (cmax as f32) / 255.0;
            let saturation = if cmax != 0 {
                ((cmax - cmin) as f32) / (cmax as f32)
            } else {
                0.0
            };
            if alpha < 1.0 {
                has_alpha = true;
            }
            if alpha > 0.0 {
                total += 1.0;
                if saturation < 0.1 && brightness < 0.25 {
                    matching += 1.0;
                }
            }
        }
    }
    if unpin != 0 {
        AndroidBitmap_unlockPixels(env, bitmap);
    }
    if has_alpha && total > 0.0 && (matching / total) > 0.85 {
        1
    } else {
        0
    }
}

fn should_skip_by_doctype(name: &str, doc_type: i32) -> bool {
    if doc_type <= 0 || name.len() <= 4 {
        return false;
    }
    let lower = name.to_ascii_lowercase();
    let is_music = lower.ends_with(".mp3") || lower.ends_with(".m4a");
    let is_emoji = lower.ends_with(".tgs") || (name.len() > 5 && lower.ends_with(".webm"));
    let is_temp = lower.ends_with(".tmp")
        || (name.len() > 5 && lower.ends_with(".temp"))
        || (name.len() > 8 && lower.ends_with(".preload"));
    (is_music && doc_type == 1)
        || (!is_music && doc_type == 2)
        || (is_emoji && doc_type == 5)
        || (!is_emoji && doc_type == 3)
        || (is_temp && doc_type == 5)
        || (!is_temp && doc_type == 4)
}

fn listdir_rust(dir_path: &Path, mode: i32, doc_type: i32, time_sec: i64, subdirs: bool) -> i64 {
    let mut value: i64 = 0;
    let Ok(entries) = std::fs::read_dir(dir_path) else {
        return 0;
    };
    for entry in entries.flatten() {
        let file_name = entry.file_name();
        let name = file_name.to_string_lossy();
        if name.starts_with('.') || should_skip_by_doctype(&name, doc_type) {
            continue;
        }
        let path = entry.path();
        let Ok(ft) = entry.file_type() else {
            continue;
        };
        if ft.is_dir() {
            if subdirs {
                value += listdir_rust(&path, mode, doc_type, time_sec, subdirs);
            }
        } else if let Ok(meta) = std::fs::metadata(&path) {
            if mode == 0 {
                value += meta.len() as i64;
            } else if mode == 1 {
                let atime = meta
                    .accessed()
                    .ok()
                    .and_then(|t| t.duration_since(UNIX_EPOCH).ok())
                    .map(|d| d.as_secs() as i64)
                    .unwrap_or(0);
                let mtime = meta
                    .modified()
                    .ok()
                    .and_then(|t| t.duration_since(UNIX_EPOCH).ok())
                    .map(|d| d.as_secs() as i64)
                    .unwrap_or(0);
                let check_time = if atime != 0 { atime } else { mtime };
                if check_time < time_sec {
                    let _ = std::fs::remove_file(&path);
                }
            }
        }
    }
    value
}

unsafe extern "C" fn rust_get_dir_size(
    env: *mut JNIEnv,
    _clazz: jclass,
    path: jstring,
    doc_type: jint,
    subdirs: jboolean,
) -> jlong {
    let Some(path_str) = JniUtfString::from_raw(env, path) else {
        return 0;
    };
    let p = path_str.as_c_str().to_string_lossy();
    listdir_rust(Path::new(p.as_ref()), 0, doc_type, 0, subdirs != 0)
}

unsafe extern "C" fn rust_clear_dir(
    env: *mut JNIEnv,
    _clazz: jclass,
    path: jstring,
    doc_type: jint,
    time_sec: jlong,
    subdirs: jboolean,
) {
    let Some(path_str) = JniUtfString::from_raw(env, path) else {
        return;
    };
    let p = path_str.as_c_str().to_string_lossy();
    listdir_rust(Path::new(p.as_ref()), 1, doc_type, time_sec, subdirs != 0);
}

unsafe extern "C" fn rust_sha256_file(
    env: *mut JNIEnv,
    _clazz: jclass,
    path: jstring,
) -> jstring {
    let Some(path_str) = JniUtfString::from_raw(env, path) else {
        return std::ptr::null_mut();
    };
    let p = path_str.as_c_str().to_string_lossy();
    match sha256::sha256_file_hex(Path::new(p.as_ref())) {
        Some(hex) => new_string_utf_str(env, &hex),
        None => std::ptr::null_mut(),
    }
}

// ---------------------------------------------------------------------------
// Utilities (readlink, readlinkFd, getDirSize, clearDir, getLastUsageFileTime)
// ---------------------------------------------------------------------------
unsafe extern "C" fn rust_readlink(env: *mut JNIEnv, _clazz: jclass, path: jstring) -> jstring {
    let Some(path_str) = JniUtfString::from_raw(env, path) else {
        return std::ptr::null_mut();
    };
    let p = path_str.as_c_str().to_string_lossy();
    match std::fs::read_link(Path::new(p.as_ref())) {
        Ok(target) => new_string_utf_str(env, &target.to_string_lossy()),
        Err(_) => std::ptr::null_mut(),
    }
}

unsafe extern "C" fn rust_readlink_fd(env: *mut JNIEnv, _clazz: jclass, fd: jint) -> jstring {
    let p = format!("/proc/self/fd/{fd}");
    match std::fs::read_link(Path::new(&p)) {
        Ok(target) => new_string_utf_str(env, &target.to_string_lossy()),
        Err(_) => std::ptr::null_mut(),
    }
}

unsafe extern "C" fn rust_get_last_usage_file_time(
    env: *mut JNIEnv,
    _clazz: jclass,
    path: jstring,
) -> jlong {
    let Some(path_str) = JniUtfString::from_raw(env, path) else {
        return 0;
    };
    let p = path_str.as_c_str().to_string_lossy();
    let Ok(meta) = std::fs::metadata(p.as_ref()) else {
        return 0;
    };
    let atime = meta
        .accessed()
        .ok()
        .and_then(|t| t.duration_since(UNIX_EPOCH).ok())
        .map(|d| d.as_secs() as i64)
        .unwrap_or(0);
    if atime > 316_000_000 {
        atime
    } else {
        meta.modified()
            .ok()
            .and_then(|t| t.duration_since(UNIX_EPOCH).ok())
            .map(|d| d.as_secs() as i64)
            .unwrap_or(0)
    }
}

// ---------------------------------------------------------------------------
// MediaController.getWaveform2 (5-bit packed PCM waveform)
// ---------------------------------------------------------------------------
unsafe extern "C" fn rust_get_waveform2(
    env: *mut JNIEnv,
    _clazz: jclass,
    array: jshortArray,
    length: jint,
) -> jbyteArray {
    let sample_buffer = get_short_array_elements(env, array);
    if sample_buffer.is_null() || length <= 0 {
        if !sample_buffer.is_null() {
            release_short_array_elements(env, array, sample_buffer, 0);
        }
        return std::ptr::null_mut();
    }
    let pcm = std::slice::from_raw_parts(sample_buffer, length as usize);
    let mut samples = [0u16; 100];
    let sample_rate = (pcm.len() / 100).max(1);
    let (mut sample_index, mut peak_sample, mut index) = (0usize, 0u16, 0usize);
    for &s in pcm {
        let abs_s = s.unsigned_abs();
        if abs_s > peak_sample {
            peak_sample = abs_s;
        }
        if sample_index % sample_rate == 0 {
            if index < 100 {
                samples[index] = peak_sample;
                index += 1;
            }
            peak_sample = 0;
        }
        sample_index += 1;
    }
    release_short_array_elements(env, array, sample_buffer, 0);

    let sum: i64 = samples.iter().map(|&s| s as i64).sum();
    let peak = (((sum as f32) * 1.8 / 100.0) as u16).max(2500);
    let mut out = [0u8; 63];
    for (i, &s) in samples.iter().enumerate() {
        let clipped = s.min(peak);
        let value = (((clipped as i32) * 31) / (peak as i32)).clamp(0, 31) as u16;
        let bit_off = i * 5;
        let b_idx = bit_off / 8;
        let shift = bit_off % 8;
        let v = value << shift;
        out[b_idx] |= (v & 0xFF) as u8;
        if b_idx + 1 < out.len() {
            out[b_idx + 1] |= ((v >> 8) & 0xFF) as u8;
        }
    }
    let result = new_byte_array(env, 63);
    if !result.is_null() {
        set_byte_array_region(env, result, 0, 63, out.as_ptr() as *const jbyte);
    }
    result
}

// ---------------------------------------------------------------------------
// Crypto JNI wrappers (org.telegram.messenger.Utilities)
// ---------------------------------------------------------------------------
#[cfg(not(test))]
unsafe extern "C" fn rust_aes_ige_encryption(
    env: *mut JNIEnv,
    _cls: jclass,
    buffer: jobject,
    key: jbyteArray,
    iv: jbyteArray,
    encrypt: jboolean,
    offset: jint,
    length: jint,
) {
    if buffer.is_null() || key.is_null() || iv.is_null() || offset < 0 || length <= 0 {
        return;
    }
    let buf = get_direct_buffer_address(env, buffer);
    let cap = get_direct_buffer_capacity(env, buffer);
    if buf.is_null() || cap < 0 || (offset as i64) + (length as i64) > cap {
        return;
    }
    if get_array_length(env, key) < 32 || get_array_length(env, iv) < 32 {
        return;
    }
    let key_ptr = get_byte_array_elements(env, key);
    let iv_ptr = get_byte_array_elements(env, iv);
    if key_ptr.is_null() || iv_ptr.is_null() {
        if !key_ptr.is_null() {
            release_byte_array_elements(env, key, key_ptr, JNI_ABORT);
        }
        if !iv_ptr.is_null() {
            release_byte_array_elements(env, iv, iv_ptr, JNI_ABORT);
        }
        return;
    }
    let mut key_arr = [0u8; 32];
    let mut iv_arr = [0u8; 32];
    std::ptr::copy_nonoverlapping(key_ptr as *const u8, key_arr.as_mut_ptr(), 32);
    std::ptr::copy_nonoverlapping(iv_ptr as *const u8, iv_arr.as_mut_ptr(), 32);

    let data = std::slice::from_raw_parts_mut((buf as *mut u8).add(offset as usize), length as usize);
    crypto::aes_ige_in_place(data, &key_arr, &mut iv_arr, encrypt != 0);

    std::ptr::copy_nonoverlapping(iv_arr.as_ptr(), iv_ptr as *mut u8, 32);
    release_byte_array_elements(env, key, key_ptr, JNI_ABORT);
    release_byte_array_elements(env, iv, iv_ptr, 0);
}

#[cfg(not(test))]
unsafe extern "C" fn rust_aes_ige_encryption_byte_array(
    env: *mut JNIEnv,
    _cls: jclass,
    buffer: jbyteArray,
    key: jbyteArray,
    iv: jbyteArray,
    encrypt: jboolean,
    offset: jint,
    length: jint,
) {
    if buffer.is_null() || key.is_null() || iv.is_null() || offset < 0 || length <= 0 {
        return;
    }
    let buf_len = get_array_length(env, buffer);
    if (offset as i64) + (length as i64) > (buf_len as i64)
        || get_array_length(env, key) < 32
        || get_array_length(env, iv) < 32
    {
        return;
    }
    let buf_ptr = get_byte_array_elements(env, buffer);
    let key_ptr = get_byte_array_elements(env, key);
    let iv_ptr = get_byte_array_elements(env, iv);
    if buf_ptr.is_null() || key_ptr.is_null() || iv_ptr.is_null() {
        if !buf_ptr.is_null() {
            release_byte_array_elements(env, buffer, buf_ptr, JNI_ABORT);
        }
        if !key_ptr.is_null() {
            release_byte_array_elements(env, key, key_ptr, JNI_ABORT);
        }
        if !iv_ptr.is_null() {
            release_byte_array_elements(env, iv, iv_ptr, JNI_ABORT);
        }
        return;
    }
    let mut key_arr = [0u8; 32];
    let mut iv_arr = [0u8; 32];
    std::ptr::copy_nonoverlapping(key_ptr as *const u8, key_arr.as_mut_ptr(), 32);
    std::ptr::copy_nonoverlapping(iv_ptr as *const u8, iv_arr.as_mut_ptr(), 32);

    let data = std::slice::from_raw_parts_mut(
        (buf_ptr as *mut u8).add(offset as usize),
        length as usize,
    );
    crypto::aes_ige_in_place(data, &key_arr, &mut iv_arr, encrypt != 0);

    std::ptr::copy_nonoverlapping(iv_arr.as_ptr(), iv_ptr as *mut u8, 32);
    release_byte_array_elements(env, buffer, buf_ptr, 0);
    release_byte_array_elements(env, key, key_ptr, JNI_ABORT);
    release_byte_array_elements(env, iv, iv_ptr, 0);
}

#[cfg(not(test))]
unsafe extern "C" fn rust_pbkdf2(
    env: *mut JNIEnv,
    _cls: jclass,
    password: jbyteArray,
    salt: jbyteArray,
    dst: jbyteArray,
    iterations: jint,
) -> jint {
    if password.is_null() || salt.is_null() || dst.is_null() || iterations <= 0 {
        return 0;
    }
    let pw_len = get_array_length(env, password);
    let salt_len = get_array_length(env, salt);
    let dst_len = get_array_length(env, dst);
    if pw_len < 0 || salt_len < 0 || dst_len <= 0 {
        return 0;
    }
    let pw_ptr = get_byte_array_elements(env, password);
    let salt_ptr = get_byte_array_elements(env, salt);
    let dst_ptr = get_byte_array_elements(env, dst);
    if pw_ptr.is_null() || salt_ptr.is_null() || dst_ptr.is_null() {
        if !pw_ptr.is_null() {
            release_byte_array_elements(env, password, pw_ptr, JNI_ABORT);
        }
        if !salt_ptr.is_null() {
            release_byte_array_elements(env, salt, salt_ptr, JNI_ABORT);
        }
        if !dst_ptr.is_null() {
            release_byte_array_elements(env, dst, dst_ptr, JNI_ABORT);
        }
        return 0;
    }
    let pw_slice = std::slice::from_raw_parts(pw_ptr as *const u8, pw_len as usize);
    let salt_slice = std::slice::from_raw_parts(salt_ptr as *const u8, salt_len as usize);
    let dst_slice = std::slice::from_raw_parts_mut(dst_ptr as *mut u8, dst_len as usize);
    crypto::pbkdf2_hmac_sha512(pw_slice, salt_slice, iterations as u32, dst_slice);

    release_byte_array_elements(env, password, pw_ptr, JNI_ABORT);
    release_byte_array_elements(env, salt, salt_ptr, JNI_ABORT);
    release_byte_array_elements(env, dst, dst_ptr, 0);
    1
}

#[cfg(not(test))]
unsafe extern "C" fn rust_aes_ctr_decryption(
    env: *mut JNIEnv,
    _cls: jclass,
    buffer: jobject,
    key: jbyteArray,
    iv: jbyteArray,
    offset: jint,
    length: jint,
) {
    if buffer.is_null() || key.is_null() || iv.is_null() || offset < 0 || length <= 0 {
        return;
    }
    let buf = get_direct_buffer_address(env, buffer);
    let cap = get_direct_buffer_capacity(env, buffer);
    if buf.is_null() || cap < 0 || (offset as i64) + (length as i64) > cap {
        return;
    }
    if get_array_length(env, key) < 32 || get_array_length(env, iv) < 16 {
        return;
    }
    let key_ptr = get_byte_array_elements(env, key);
    let iv_ptr = get_byte_array_elements(env, iv);
    if key_ptr.is_null() || iv_ptr.is_null() {
        if !key_ptr.is_null() {
            release_byte_array_elements(env, key, key_ptr, JNI_ABORT);
        }
        if !iv_ptr.is_null() {
            release_byte_array_elements(env, iv, iv_ptr, JNI_ABORT);
        }
        return;
    }
    let mut key_arr = [0u8; 32];
    let mut iv_arr = [0u8; 16];
    std::ptr::copy_nonoverlapping(key_ptr as *const u8, key_arr.as_mut_ptr(), 32);
    std::ptr::copy_nonoverlapping(iv_ptr as *const u8, iv_arr.as_mut_ptr(), 16);

    let mut ecount_buf = [0u8; 16];
    let mut num = 0usize;
    let data = std::slice::from_raw_parts_mut((buf as *mut u8).add(offset as usize), length as usize);
    crypto::aes_ctr128_in_place(data, &key_arr, &mut iv_arr, &mut ecount_buf, &mut num);

    std::ptr::copy_nonoverlapping(iv_arr.as_ptr(), iv_ptr as *mut u8, 16);
    release_byte_array_elements(env, key, key_ptr, JNI_ABORT);
    release_byte_array_elements(env, iv, iv_ptr, 0);
}

#[cfg(not(test))]
unsafe extern "C" fn rust_aes_ctr_decryption_byte_array(
    env: *mut JNIEnv,
    _cls: jclass,
    buffer: jbyteArray,
    key: jbyteArray,
    iv: jbyteArray,
    offset: jint,
    length: jlong,
    file_offset: jint,
) {
    if buffer.is_null()
        || key.is_null()
        || iv.is_null()
        || offset < 0
        || length <= 0
        || file_offset < 0
    {
        return;
    }
    let buf_len = get_array_length(env, buffer);
    if (offset as i64) + length > (buf_len as i64)
        || get_array_length(env, key) < 32
        || get_array_length(env, iv) < 16
    {
        return;
    }
    let buf_ptr = get_byte_array_elements(env, buffer);
    let key_ptr = get_byte_array_elements(env, key);
    let iv_ptr = get_byte_array_elements(env, iv);
    if buf_ptr.is_null() || key_ptr.is_null() || iv_ptr.is_null() {
        if !buf_ptr.is_null() {
            release_byte_array_elements(env, buffer, buf_ptr, JNI_ABORT);
        }
        if !key_ptr.is_null() {
            release_byte_array_elements(env, key, key_ptr, JNI_ABORT);
        }
        if !iv_ptr.is_null() {
            release_byte_array_elements(env, iv, iv_ptr, JNI_ABORT);
        }
        return;
    }
    let mut key_arr = [0u8; 32];
    let mut iv_arr = [0u8; 16];
    std::ptr::copy_nonoverlapping(key_ptr as *const u8, key_arr.as_mut_ptr(), 32);
    std::ptr::copy_nonoverlapping(iv_ptr as *const u8, iv_arr.as_mut_ptr(), 16);

    let f_off = file_offset as u64;
    let o1 = (f_off / 16) as u32;
    iv_arr[12..16].copy_from_slice(&o1.to_be_bytes());
    let mut count = iv_arr;
    crypto::Aes256::new(&key_arr).encrypt_block(&mut count);

    let o2 = ((f_off + 15) / 16) as u32;
    iv_arr[12..16].copy_from_slice(&o2.to_be_bytes());
    let mut num = (f_off % 16) as usize;

    let data = std::slice::from_raw_parts_mut(
        (buf_ptr as *mut u8).add(offset as usize),
        length as usize,
    );
    crypto::aes_ctr128_in_place(data, &key_arr, &mut iv_arr, &mut count, &mut num);

    release_byte_array_elements(env, buffer, buf_ptr, 0);
    release_byte_array_elements(env, key, key_ptr, JNI_ABORT);
    release_byte_array_elements(env, iv, iv_ptr, JNI_ABORT);
}

#[cfg(not(test))]
unsafe extern "C" fn rust_aes_cbc_encryption_byte_array(
    env: *mut JNIEnv,
    _cls: jclass,
    buffer: jbyteArray,
    key: jbyteArray,
    iv: jbyteArray,
    offset: jint,
    length: jint,
    file_offset: jint,
    encrypt: jint,
) {
    if buffer.is_null() || key.is_null() || iv.is_null() || offset < 0 || length <= 0 {
        return;
    }
    let buf_len = get_array_length(env, buffer);
    if (offset as i64) + (length as i64) > (buf_len as i64)
        || get_array_length(env, key) < 32
        || get_array_length(env, iv) < 16
    {
        return;
    }
    let buf_ptr = get_byte_array_elements(env, buffer);
    let key_ptr = get_byte_array_elements(env, key);
    let iv_ptr = get_byte_array_elements(env, iv);
    if buf_ptr.is_null() || key_ptr.is_null() || iv_ptr.is_null() {
        if !buf_ptr.is_null() {
            release_byte_array_elements(env, buffer, buf_ptr, JNI_ABORT);
        }
        if !key_ptr.is_null() {
            release_byte_array_elements(env, key, key_ptr, JNI_ABORT);
        }
        if !iv_ptr.is_null() {
            release_byte_array_elements(env, iv, iv_ptr, JNI_ABORT);
        }
        return;
    }
    let mut key_arr = [0u8; 32];
    let mut iv_arr = [0u8; 16];
    std::ptr::copy_nonoverlapping(key_ptr as *const u8, key_arr.as_mut_ptr(), 32);
    std::ptr::copy_nonoverlapping(iv_ptr as *const u8, iv_arr.as_mut_ptr(), 16);
    if encrypt == 0 && file_offset != 0 {
        let o = ((file_offset as u32).wrapping_add(15)) / 16;
        iv_arr[12..16].copy_from_slice(&o.to_be_bytes());
    }

    let data = std::slice::from_raw_parts_mut(
        (buf_ptr as *mut u8).add(offset as usize),
        length as usize,
    );
    crypto::aes_cbc_in_place(data, &key_arr, &mut iv_arr, encrypt != 0);

    release_byte_array_elements(env, buffer, buf_ptr, 0);
    release_byte_array_elements(env, key, key_ptr, JNI_ABORT);
    release_byte_array_elements(env, iv, iv_ptr, JNI_ABORT);
}

#[cfg(not(test))]
unsafe extern "C" fn rust_aes_cbc_encryption(
    env: *mut JNIEnv,
    _cls: jclass,
    buffer: jobject,
    key: jbyteArray,
    iv: jbyteArray,
    offset: jint,
    length: jint,
    encrypt: jint,
) {
    if buffer.is_null() || key.is_null() || iv.is_null() || offset < 0 || length <= 0 {
        return;
    }
    let buf = get_direct_buffer_address(env, buffer);
    let cap = get_direct_buffer_capacity(env, buffer);
    if buf.is_null() || cap < 0 || (offset as i64) + (length as i64) > cap {
        return;
    }
    if get_array_length(env, key) < 32 || get_array_length(env, iv) < 16 {
        return;
    }
    let key_ptr = get_byte_array_elements(env, key);
    let iv_ptr = get_byte_array_elements(env, iv);
    if key_ptr.is_null() || iv_ptr.is_null() {
        if !key_ptr.is_null() {
            release_byte_array_elements(env, key, key_ptr, JNI_ABORT);
        }
        if !iv_ptr.is_null() {
            release_byte_array_elements(env, iv, iv_ptr, JNI_ABORT);
        }
        return;
    }
    let mut key_arr = [0u8; 32];
    let mut iv_arr = [0u8; 16];
    std::ptr::copy_nonoverlapping(key_ptr as *const u8, key_arr.as_mut_ptr(), 32);
    std::ptr::copy_nonoverlapping(iv_ptr as *const u8, iv_arr.as_mut_ptr(), 16);

    let data = std::slice::from_raw_parts_mut((buf as *mut u8).add(offset as usize), length as usize);
    crypto::aes_cbc_in_place(data, &key_arr, &mut iv_arr, encrypt != 0);

    std::ptr::copy_nonoverlapping(iv_arr.as_ptr(), iv_ptr as *mut u8, 16);
    release_byte_array_elements(env, key, key_ptr, JNI_ABORT);
    release_byte_array_elements(env, iv, iv_ptr, 0);
}

// ---------------------------------------------------------------------------
// YUV JNI wrappers (Utilities.convertVideoFrame & MrzRecognizer.setYuvBitmapPixels)
// ---------------------------------------------------------------------------
#[cfg(not(test))]
unsafe extern "C" fn rust_convert_video_frame(
    env: *mut JNIEnv,
    _cls: jclass,
    src: jobject,
    dest: jobject,
    dest_format: jint,
    width: jint,
    height: jint,
    padding: jint,
    swap: jint,
) -> jint {
    if src.is_null() || dest.is_null() || width <= 0 || height <= 0 || padding < 0 {
        return 0;
    }
    let src_ptr = get_direct_buffer_address(env, src) as *const u8;
    let dst_ptr = get_direct_buffer_address(env, dest) as *mut u8;
    let src_cap = get_direct_buffer_capacity(env, src);
    let dst_cap = get_direct_buffer_capacity(env, dest);
    if src_ptr.is_null() || dst_ptr.is_null() || src_cap < 0 || dst_cap < 0 {
        return 0;
    }
    let w = width as usize;
    let h = height as usize;
    let pad = padding as usize;
    let half_w = (w + 1) / 2;
    let half_h = (h + 1) / 2;
    let Some(wh) = w.checked_mul(h) else { return 0; };
    let Some(src_need) = wh.checked_mul(4) else { return 0; };
    let Some(uv_len) = half_w.checked_mul(half_h) else { return 0; };
    let Some(dst_need) = (if !yuv::is_semi_planar_yuv(dest_format) {
        wh.checked_add(pad)
            .and_then(|v| v.checked_add(uv_len))
            .and_then(|v| v.checked_add(pad))
            .and_then(|v| v.checked_add(uv_len))
    } else {
        wh.checked_add(pad)
            .and_then(|v| v.checked_add(uv_len.saturating_mul(2)))
    }) else {
        return 0;
    };
    if (src_cap as usize) < src_need || (dst_cap as usize) < dst_need {
        return 0;
    }
    let src_slice = std::slice::from_raw_parts(src_ptr, src_need);
    let dst_y = std::slice::from_raw_parts_mut(dst_ptr, wh);

    if !yuv::is_semi_planar_yuv(dest_format) {
        let (dst_u, dst_v) = if swap == 1 {
            let v = std::slice::from_raw_parts_mut(dst_ptr.add(wh + pad), uv_len);
            let u = std::slice::from_raw_parts_mut(dst_ptr.add(wh + pad + uv_len + pad), uv_len);
            (u, v)
        } else {
            let u = std::slice::from_raw_parts_mut(dst_ptr.add(wh + pad), uv_len);
            let v = std::slice::from_raw_parts_mut(dst_ptr.add(wh + pad + uv_len + pad), uv_len);
            (u, v)
        };
        yuv::argb_to_i420(src_slice, w * 4, dst_y, dst_u, dst_v, w, h);
    } else {
        let dst_uv = std::slice::from_raw_parts_mut(dst_ptr.add(wh + pad), uv_len * 2);
        yuv::argb_to_semi_planar(src_slice, w * 4, dst_y, dst_uv, w, h, swap == 0);
    }
    1
}

#[cfg(not(test))]
unsafe extern "C" fn rust_set_yuv_bitmap_pixels(
    env: *mut JNIEnv,
    _cls: jclass,
    bitmap: jobject,
    data: jbyteArray,
) {
    if bitmap.is_null() || data.is_null() {
        return;
    }
    let mut info = AndroidBitmapInfo::default();
    if AndroidBitmap_getInfo(env, bitmap, &mut info) < 0 {
        return;
    }
    if info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 || info.width == 0 || info.height == 0 {
        return;
    }
    let w = info.width as usize;
    let h = info.height as usize;
    let half_w = (w + 1) / 2;
    let half_h = (h + 1) / 2;
    let data_len = get_array_length(env, data);
    if data_len < 0 || (data_len as usize) < w * h + half_w * half_h * 2 {
        return;
    }
    let mut pixels: *mut c_void = std::ptr::null_mut();
    if AndroidBitmap_lockPixels(env, bitmap, &mut pixels) < 0 || pixels.is_null() {
        return;
    }
    let data_ptr = get_byte_array_elements(env, data);
    if !data_ptr.is_null() {
        let src_y = std::slice::from_raw_parts(data_ptr as *const u8, w * h);
        let src_uv = std::slice::from_raw_parts((data_ptr as *const u8).add(w * h), (data_len as usize) - w * h);
        let dst_argb = std::slice::from_raw_parts_mut(pixels as *mut u8, (info.stride as usize) * h);
        yuv::nv12_to_argb(src_y, w, src_uv, half_w * 2, dst_argb, info.stride as usize, w, h);
        release_byte_array_elements(env, data, data_ptr, JNI_ABORT);
    }
    AndroidBitmap_unlockPixels(env, bitmap);
}

// ---------------------------------------------------------------------------
// Crash-proof RegisterNatives helper
// ---------------------------------------------------------------------------
#[cfg(not(test))]
unsafe fn try_register(
    env: *mut JNIEnv,
    class_name: &CStr,
    methods: &[(&CStr, &CStr, *mut c_void)],
) {
    let cls = find_class(env, class_name);
    if cls.is_null() || exception_check(env) {
        exception_clear(env);
        return;
    }
    for &(name, sig, fn_ptr) in methods {
        let m = [JNINativeMethod {
            name: name.as_ptr(),
            signature: sig.as_ptr(),
            fn_ptr,
        }];
        let rc = register_natives(env, cls, &m);
        if rc < 0 || exception_check(env) {
            exception_clear(env);
        }
    }
    delete_local_ref(env, cls);
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn JNI_OnLoad(vm: *mut JavaVM, _reserved: *mut c_void) -> jint {
    let mut env_raw: *mut c_void = std::ptr::null_mut();
    let Some(get_env) = (*(*vm)).GetEnv else {
        return -1;
    };
    if get_env(vm, &mut env_raw, JNI_VERSION_1_6) != JNI_OK {
        return -1;
    }
    let env = env_raw as *mut JNIEnv;

    try_register(
        env,
        CStr::from_bytes_with_nul_unchecked(b"org/telegram/messenger/Utilities\0"),
        &[
            (
                CStr::from_bytes_with_nul_unchecked(b"MD5\0"),
                CStr::from_bytes_with_nul_unchecked(b"(Ljava/lang/String;)Ljava/lang/String;\0"),
                rust_utilities_md5 as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"SHA256\0"),
                CStr::from_bytes_with_nul_unchecked(b"(Ljava/lang/String;)Ljava/lang/String;\0"),
                rust_utilities_sha256_str as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"bytesToHex\0"),
                CStr::from_bytes_with_nul_unchecked(b"([B)Ljava/lang/String;\0"),
                rust_bytes_to_hex as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"hexToBytes\0"),
                CStr::from_bytes_with_nul_unchecked(b"(Ljava/lang/String;)[B\0"),
                rust_hex_to_bytes as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"computeSHA1\0"),
                CStr::from_bytes_with_nul_unchecked(b"([B)[B\0"),
                rust_compute_sha1_bytes as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"computeSHA1\0"),
                CStr::from_bytes_with_nul_unchecked(b"([BII)[B\0"),
                rust_compute_sha1_bytes_range as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"computeSHA1\0"),
                CStr::from_bytes_with_nul_unchecked(b"(Ljava/nio/ByteBuffer;)[B\0"),
                rust_compute_sha1_bb as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"computeSHA1\0"),
                CStr::from_bytes_with_nul_unchecked(b"(Ljava/nio/ByteBuffer;II)[B\0"),
                rust_compute_sha1_bb_range as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"computeSHA256\0"),
                CStr::from_bytes_with_nul_unchecked(b"([B)[B\0"),
                rust_compute_sha256_bytes as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"computeSHA256\0"),
                CStr::from_bytes_with_nul_unchecked(b"([BIJ)[B\0"),
                rust_compute_sha256_bytes_range as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"computeSHA256\0"),
                CStr::from_bytes_with_nul_unchecked(b"([[B)[B\0"),
                rust_compute_sha256_varargs as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"computeSHA256\0"),
                CStr::from_bytes_with_nul_unchecked(b"([BIILjava/nio/ByteBuffer;II)[B\0"),
                rust_compute_sha256_bytes_bb as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"computeSHA512\0"),
                CStr::from_bytes_with_nul_unchecked(b"([B)[B\0"),
                rust_compute_sha512_1 as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"computeSHA512\0"),
                CStr::from_bytes_with_nul_unchecked(b"([B[B)[B\0"),
                rust_compute_sha512_2 as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"computeSHA512\0"),
                CStr::from_bytes_with_nul_unchecked(b"([B[B[B)[B\0"),
                rust_compute_sha512_3 as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"stackBlurBitmap\0"),
                CStr::from_bytes_with_nul_unchecked(b"(Landroid/graphics/Bitmap;I)V\0"),
                rust_stack_blur_bitmap as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"generateGradient\0"),
                CStr::from_bytes_with_nul_unchecked(b"(Landroid/graphics/Bitmap;ZIFIII[I)V\0"),
                rust_generate_gradient as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"pinBitmap\0"),
                CStr::from_bytes_with_nul_unchecked(b"(Landroid/graphics/Bitmap;)I\0"),
                rust_pin_bitmap as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"unpinBitmap\0"),
                CStr::from_bytes_with_nul_unchecked(b"(Landroid/graphics/Bitmap;)V\0"),
                rust_unpin_bitmap as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"readlink\0"),
                CStr::from_bytes_with_nul_unchecked(b"(Ljava/lang/String;)Ljava/lang/String;\0"),
                rust_readlink as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"readlinkFd\0"),
                CStr::from_bytes_with_nul_unchecked(b"(I)Ljava/lang/String;\0"),
                rust_readlink_fd as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"getLastUsageFileTime\0"),
                CStr::from_bytes_with_nul_unchecked(b"(Ljava/lang/String;)J\0"),
                rust_get_last_usage_file_time as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"blurBitmap\0"),
                CStr::from_bytes_with_nul_unchecked(b"(Landroid/graphics/Bitmap;IIIII)V\0"),
                rust_blur_bitmap as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"calcCDT\0"),
                CStr::from_bytes_with_nul_unchecked(b"(Ljava/nio/ByteBuffer;IILjava/nio/ByteBuffer;Ljava/nio/ByteBuffer;)V\0"),
                rust_calc_cdt as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"drawDitheredGradient\0"),
                CStr::from_bytes_with_nul_unchecked(b"(Landroid/graphics/Bitmap;[IIIII)V\0"),
                rust_draw_dithered_gradient as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"needInvert\0"),
                CStr::from_bytes_with_nul_unchecked(b"(Landroid/graphics/Bitmap;IIII)I\0"),
                rust_need_invert as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"getDirSize\0"),
                CStr::from_bytes_with_nul_unchecked(b"(Ljava/lang/String;IZ)J\0"),
                rust_get_dir_size as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"clearDir\0"),
                CStr::from_bytes_with_nul_unchecked(b"(Ljava/lang/String;IJZ)V\0"),
                rust_clear_dir as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"aesIgeEncryption\0"),
                CStr::from_bytes_with_nul_unchecked(b"(Ljava/nio/ByteBuffer;[B[BZII)V\0"),
                rust_aes_ige_encryption as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"aesIgeEncryptionByteArray\0"),
                CStr::from_bytes_with_nul_unchecked(b"([B[B[BZII)V\0"),
                rust_aes_ige_encryption_byte_array as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"pbkdf2\0"),
                CStr::from_bytes_with_nul_unchecked(b"([B[B[BI)I\0"),
                rust_pbkdf2 as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"aesCtrDecryption\0"),
                CStr::from_bytes_with_nul_unchecked(b"(Ljava/nio/ByteBuffer;[B[BII)V\0"),
                rust_aes_ctr_decryption as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"aesCtrDecryptionByteArray\0"),
                CStr::from_bytes_with_nul_unchecked(b"([B[B[BIJI)V\0"),
                rust_aes_ctr_decryption_byte_array as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"aesCbcEncryptionByteArray\0"),
                CStr::from_bytes_with_nul_unchecked(b"([B[B[BIIII)V\0"),
                rust_aes_cbc_encryption_byte_array as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"aesCbcEncryption\0"),
                CStr::from_bytes_with_nul_unchecked(b"(Ljava/nio/ByteBuffer;[B[BIII)V\0"),
                rust_aes_cbc_encryption as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"convertVideoFrame\0"),
                CStr::from_bytes_with_nul_unchecked(b"(Ljava/nio/ByteBuffer;Ljava/nio/ByteBuffer;IIIII)I\0"),
                rust_convert_video_frame as *mut c_void,
            ),
        ],
    );

    try_register(
        env,
        CStr::from_bytes_with_nul_unchecked(b"org/telegram/messenger/MediaController\0"),
        &[
            (
                CStr::from_bytes_with_nul_unchecked(b"getWaveform2\0"),
                CStr::from_bytes_with_nul_unchecked(b"([SI)[B\0"),
                rust_get_waveform2 as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"isOpusFile\0"),
                CStr::from_bytes_with_nul_unchecked(b"(Ljava/lang/String;)I\0"),
                rust_is_opus_file as *mut c_void,
            ),
        ],
    );

    try_register(
        env,
        CStr::from_bytes_with_nul_unchecked(b"org/telegram/messenger/MrzRecognizer\0"),
        &[
            (
                CStr::from_bytes_with_nul_unchecked(b"findCornerPoints\0"),
                CStr::from_bytes_with_nul_unchecked(b"(Landroid/graphics/Bitmap;)[I\0"),
                secureid_ocr::Java_org_telegram_messenger_MrzRecognizer_findCornerPoints
                    as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"binarizeAndFindCharacters\0"),
                CStr::from_bytes_with_nul_unchecked(
                    b"(Landroid/graphics/Bitmap;Landroid/graphics/Bitmap;)[[Landroid/graphics/Rect;\0",
                ),
                secureid_ocr::Java_org_telegram_messenger_MrzRecognizer_binarizeAndFindCharacters
                    as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"performRecognition\0"),
                CStr::from_bytes_with_nul_unchecked(
                    b"(Landroid/graphics/Bitmap;IILandroid/content/res/AssetManager;)Ljava/lang/String;\0",
                ),
                secureid_ocr::Java_org_telegram_messenger_MrzRecognizer_performRecognition
                    as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"setYuvBitmapPixels\0"),
                CStr::from_bytes_with_nul_unchecked(b"(Landroid/graphics/Bitmap;[B)V\0"),
                rust_set_yuv_bitmap_pixels as *mut c_void,
            ),
        ],
    );

    try_register(
        env,
        CStr::from_bytes_with_nul_unchecked(b"org/telegram/messenger/SvgHelper\0"),
        &[
            (
                CStr::from_bytes_with_nul_unchecked(b"decompress\0"),
                CStr::from_bytes_with_nul_unchecked(b"([B)Ljava/lang/String;\0"),
                rust_svg_decompress as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"doPath\0"),
                CStr::from_bytes_with_nul_unchecked(b"(Ljava/lang/String;)Landroid/graphics/Path;\0"),
                rust_svg_do_path as *mut c_void,
            ),
        ],
    );

    try_register(
        env,
        CStr::from_bytes_with_nul_unchecked(b"org/telegram/messenger/Emoji\0"),
        &[(
            CStr::from_bytes_with_nul_unchecked(b"fixEmoji\0"),
            CStr::from_bytes_with_nul_unchecked(b"(Ljava/lang/String;)Ljava/lang/String;\0"),
            rust_fix_emoji as *mut c_void,
        )],
    );

    try_register(
        env,
        CStr::from_bytes_with_nul_unchecked(b"org/telegram/tgnet/ConnectionsManager\0"),
        &[(
            CStr::from_bytes_with_nul_unchecked(b"native_isGoodPrime\0"),
            CStr::from_bytes_with_nul_unchecked(b"([BI)Z\0"),
            rust_is_good_prime as *mut c_void,
        )],
    );

    try_register(
        env,
        CStr::from_bytes_with_nul_unchecked(b"com/radolyn/ayugram/utils/NfGramGithubUpdater\0"),
        &[
            (
                CStr::from_bytes_with_nul_unchecked(b"nativeIsTrustedGithubUrl\0"),
                CStr::from_bytes_with_nul_unchecked(b"(Ljava/lang/String;)Z\0"),
                rust_is_trusted_github_url as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"nativeSanitizeApkFileName\0"),
                CStr::from_bytes_with_nul_unchecked(
                    b"(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;\0",
                ),
                rust_sanitize_apk_filename as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"nativeGzipDecompress\0"),
                CStr::from_bytes_with_nul_unchecked(b"([BI)[B\0"),
                rust_gzip_decompress as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"nativeSha256File\0"),
                CStr::from_bytes_with_nul_unchecked(b"(Ljava/lang/String;)Ljava/lang/String;\0"),
                rust_sha256_file as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"nativeSha256Bytes\0"),
                CStr::from_bytes_with_nul_unchecked(b"([B)Ljava/lang/String;\0"),
                rust_sha256_bytes as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"nativeMd5\0"),
                CStr::from_bytes_with_nul_unchecked(b"(Ljava/lang/String;)Ljava/lang/String;\0"),
                rust_md5 as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"nativeBytesToHex\0"),
                CStr::from_bytes_with_nul_unchecked(b"([B)Ljava/lang/String;\0"),
                rust_bytes_to_hex as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"nativeHexToBytes\0"),
                CStr::from_bytes_with_nul_unchecked(b"(Ljava/lang/String;)[B\0"),
                rust_hex_to_bytes as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"nativeParseReleaseJson\0"),
                CStr::from_bytes_with_nul_unchecked(
                    b"(Ljava/lang/String;ZZLjava/lang/String;)Ljava/lang/String;\0",
                ),
                rust_parse_release_json as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"nativeExtractSha256ForFile\0"),
                CStr::from_bytes_with_nul_unchecked(
                    b"(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;\0",
                ),
                rust_extract_sha256_for_file as *mut c_void,
            ),
        ],
    );

    try_register(
        env,
        CStr::from_bytes_with_nul_unchecked(b"com/red/nfgram/chat/M\0"),
        &[
            (
                CStr::from_bytes_with_nul_unchecked(b"nativeTrimProcessMemory\0"),
                CStr::from_bytes_with_nul_unchecked(b"()V\0"),
                rust_trim_process_memory as *mut c_void,
            ),
            (
                CStr::from_bytes_with_nul_unchecked(b"nativeCleanCacheDir\0"),
                CStr::from_bytes_with_nul_unchecked(b"(Ljava/lang/String;J)J\0"),
                rust_clean_cache_dir as *mut c_void,
            ),
        ],
    );

    JNI_VERSION_1_6
}

#[cfg(not(test))]
unsafe extern "C" fn rust_sha256_bytes(
    env: *mut JNIEnv,
    _cls: jclass,
    data: jbyteArray,
) -> jstring {
    if data.is_null() {
        return std::ptr::null_mut();
    }
    let len = get_array_length(env, data);
    if len < 0 {
        return std::ptr::null_mut();
    }
    let ptr = get_byte_array_elements(env, data);
    if ptr.is_null() {
        return std::ptr::null_mut();
    }
    let slice = std::slice::from_raw_parts(ptr as *const u8, len as usize);
    let mut hasher = sha256::Sha256::new();
    hasher.update(slice);
    release_byte_array_elements(env, data, ptr, JNI_ABORT);
    let hex = hasher.finalize_hex();
    new_string_utf_str(env, &hex)
}

#[cfg(not(test))]
unsafe extern "C" fn rust_md5(env: *mut JNIEnv, _cls: jclass, input: jstring) -> jstring {
    let Some(s) = JniUtfString::from_raw(env, input) else {
        return std::ptr::null_mut();
    };
    let hex = hash_hex::md5_hex(s.as_c_str().to_bytes());
    new_string_utf_str(env, &hex)
}

#[cfg(not(test))]
unsafe extern "C" fn rust_bytes_to_hex(
    env: *mut JNIEnv,
    _cls: jclass,
    data: jbyteArray,
) -> jstring {
    if data.is_null() {
        return new_string_utf_str(env, "");
    }
    let len = get_array_length(env, data);
    if len <= 0 {
        return new_string_utf_str(env, "");
    }
    let ptr = get_byte_array_elements(env, data);
    if ptr.is_null() {
        return new_string_utf_str(env, "");
    }
    let slice = std::slice::from_raw_parts(ptr as *const u8, len as usize);
    let hex = hash_hex::bytes_to_hex_upper(slice);
    release_byte_array_elements(env, data, ptr, JNI_ABORT);
    new_string_utf_str(env, &hex)
}

#[cfg(not(test))]
unsafe extern "C" fn rust_hex_to_bytes(
    env: *mut JNIEnv,
    _cls: jclass,
    hex: jstring,
) -> jbyteArray {
    let Some(s) = JniUtfString::from_raw(env, hex) else {
        return std::ptr::null_mut();
    };
    let Ok(str_val) = s.as_c_str().to_str() else {
        return std::ptr::null_mut();
    };
    let bytes = hash_hex::hex_to_bytes(str_val);
    let out = new_byte_array(env, bytes.len() as jint);
    if !out.is_null() && !bytes.is_empty() {
        set_byte_array_region(env, out, 0, bytes.len() as jint, bytes.as_ptr() as *const jbyte);
    }
    out
}

#[cfg(not(test))]
unsafe extern "C" fn rust_parse_release_json(
    env: *mut JNIEnv,
    _cls: jclass,
    json: jstring,
    is_telegram_signed: jboolean,
    is_64bit: jboolean,
    current_version: jstring,
) -> jstring {
    let Some(json_s) = JniUtfString::from_raw(env, json) else {
        return std::ptr::null_mut();
    };
    let Some(curr_s) = JniUtfString::from_raw(env, current_version) else {
        return std::ptr::null_mut();
    };
    let (Ok(json_str), Ok(curr_str)) = (json_s.as_c_str().to_str(), curr_s.as_c_str().to_str()) else {
        return std::ptr::null_mut();
    };
    let Some(parsed) = updater::parse_release_json(
        json_str,
        is_telegram_signed != 0,
        is_64bit != 0,
        curr_str,
    ) else {
        return std::ptr::null_mut();
    };
    let packed = format!(
        "{}\x1f{}\x1f{}\x1f{}\x1f{}\x1f{}",
        if parsed.is_newer { "1" } else { "0" },
        parsed.tag_name,
        parsed.apk_url,
        parsed.apk_name,
        parsed.sha_url,
        parsed.changelog
    );
    new_string_utf_str(env, &packed)
}

#[cfg(not(test))]
unsafe extern "C" fn rust_extract_sha256_for_file(
    env: *mut JNIEnv,
    _cls: jclass,
    text: jstring,
    file_name: jstring,
) -> jstring {
    let Some(text_s) = JniUtfString::from_raw(env, text) else {
        return std::ptr::null_mut();
    };
    let Ok(text_str) = text_s.as_c_str().to_str() else {
        return std::ptr::null_mut();
    };
    let fname_opt = JniUtfString::from_raw(env, file_name);
    let fname_str = fname_opt
        .as_ref()
        .and_then(|s| s.as_c_str().to_str().ok())
        .filter(|s| !s.is_empty());
    let Some(hash) = updater::extract_sha256_for_file(text_str, fname_str) else {
        return std::ptr::null_mut();
    };
    new_string_utf_str(env, &hash)
}

#[cfg(not(test))]
unsafe extern "C" fn rust_is_opus_file(
    env: *mut JNIEnv,
    _cls: jclass,
    path: jstring,
) -> jint {
    let Some(s) = JniUtfString::from_raw(env, path) else {
        return 0;
    };
    let Ok(p) = s.as_c_str().to_str() else {
        return 0;
    };
    if opus_check::is_opus_file(p) {
        1
    } else {
        0
    }
}

#[cfg(not(test))]
unsafe extern "C" fn rust_trim_process_memory(_env: *mut JNIEnv, _cls: jclass) {
    #[cfg(target_os = "android")]
    {
        extern "C" {
            fn mallopt(param: i32, value: i32) -> i32;
        }
        const M_PURGE: i32 = -101;
        let _ = mallopt(M_PURGE, 0);
    }
}

#[cfg(not(test))]
fn clean_stale_recursive(dir: &std::path::Path, cutoff_secs: u64) -> u64 {
    let Ok(entries) = std::fs::read_dir(dir) else {
        return 0;
    };
    let mut freed = 0u64;
    for entry in entries.flatten() {
        let path = entry.path();
        let name = entry.file_name();
        let name_str = name.to_string_lossy();
        if name_str == ".nomedia"
            || name_str.ends_with(".db")
            || name_str.ends_with(".db-wal")
            || name_str.ends_with(".db-shm")
            || name_str.ends_with(".db-journal")
        {
            continue;
        }
        let Ok(meta) = entry.metadata() else {
            continue;
        };
        if meta.is_dir() {
            freed = freed.saturating_add(clean_stale_recursive(&path, cutoff_secs));
        } else if meta.is_file() {
            let mtime = meta
                .modified()
                .ok()
                .and_then(|t| t.duration_since(std::time::UNIX_EPOCH).ok())
                .map(|d| d.as_secs())
                .unwrap_or(u64::MAX);
            if mtime < cutoff_secs {
                let len = meta.len();
                if std::fs::remove_file(&path).is_ok() {
                    freed = freed.saturating_add(len);
                }
            }
        }
    }
    freed
}

#[cfg(not(test))]
unsafe extern "C" fn rust_clean_cache_dir(
    env: *mut JNIEnv,
    _cls: jclass,
    path: jstring,
    max_age_secs: jlong,
) -> jlong {
    if max_age_secs <= 0 {
        return 0;
    }
    let Some(s) = JniUtfString::from_raw(env, path) else {
        return 0;
    };
    let Ok(p) = s.as_c_str().to_str() else {
        return 0;
    };
    let now = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0);
    let cutoff = now.saturating_sub(max_age_secs as u64);
    clean_stale_recursive(std::path::Path::new(p), cutoff) as jlong
}

// ---------------------------------------------------------------------------
// Direct Rust replacements for Utilities hashes, SvgHelper, Emoji, DH & GZIP
// ---------------------------------------------------------------------------

#[cfg(not(test))]
unsafe fn call_object_method_a(
    env: *mut JNIEnv,
    obj: jobject,
    method: jni_abi::jmethodID,
    args: &[jni_abi::jvalue],
) -> jobject {
    let fp: unsafe extern "C" fn(*mut JNIEnv, jobject, jni_abi::jmethodID, *const jni_abi::jvalue) -> jobject =
        std::mem::transmute((*(*env))._call_methods[2]);
    fp(env, obj, method, args.as_ptr())
}

#[cfg(not(test))]
unsafe fn call_boolean_method_a(
    env: *mut JNIEnv,
    obj: jobject,
    method: jni_abi::jmethodID,
    args: &[jni_abi::jvalue],
) -> jboolean {
    let fp: unsafe extern "C" fn(*mut JNIEnv, jobject, jni_abi::jmethodID, *const jni_abi::jvalue) -> jboolean =
        std::mem::transmute((*(*env))._call_methods[5]);
    fp(env, obj, method, args.as_ptr())
}

#[cfg(not(test))]
unsafe fn call_int_method_a(
    env: *mut JNIEnv,
    obj: jobject,
    method: jni_abi::jmethodID,
    args: &[jni_abi::jvalue],
) -> jint {
    let fp: unsafe extern "C" fn(*mut JNIEnv, jobject, jni_abi::jmethodID, *const jni_abi::jvalue) -> jint =
        std::mem::transmute((*(*env))._call_methods[17]);
    fp(env, obj, method, args.as_ptr())
}

#[cfg(not(test))]
struct ByteBufferJni {
    limit: jni_abi::jmethodID,
    has_array: jni_abi::jmethodID,
    array: jni_abi::jmethodID,
    array_offset: jni_abi::jmethodID,
}

#[cfg(not(test))]
unsafe impl Send for ByteBufferJni {}
#[cfg(not(test))]
unsafe impl Sync for ByteBufferJni {}

#[cfg(not(test))]
static BB_JNI: std::sync::OnceLock<ByteBufferJni> = std::sync::OnceLock::new();

#[cfg(not(test))]
unsafe fn get_bb_jni(env: *mut JNIEnv) -> Option<&'static ByteBufferJni> {
    if let Some(c) = BB_JNI.get() {
        return Some(c);
    }
    let cls = find_class(env, CStr::from_bytes_with_nul_unchecked(b"java/nio/ByteBuffer\0"));
    if cls.is_null() || exception_check(env) {
        exception_clear(env);
        return None;
    }
    let limit = jni_abi::get_method_id(
        env,
        cls,
        CStr::from_bytes_with_nul_unchecked(b"limit\0"),
        CStr::from_bytes_with_nul_unchecked(b"()I\0"),
    );
    let has_array = jni_abi::get_method_id(
        env,
        cls,
        CStr::from_bytes_with_nul_unchecked(b"hasArray\0"),
        CStr::from_bytes_with_nul_unchecked(b"()Z\0"),
    );
    let array = jni_abi::get_method_id(
        env,
        cls,
        CStr::from_bytes_with_nul_unchecked(b"array\0"),
        CStr::from_bytes_with_nul_unchecked(b"()[B\0"),
    );
    let array_offset = jni_abi::get_method_id(
        env,
        cls,
        CStr::from_bytes_with_nul_unchecked(b"arrayOffset\0"),
        CStr::from_bytes_with_nul_unchecked(b"()I\0"),
    );
    delete_local_ref(env, cls);
    if limit.is_null() || has_array.is_null() || array.is_null() || array_offset.is_null() {
        exception_clear(env);
        return None;
    }
    let _ = BB_JNI.set(ByteBufferJni {
        limit,
        has_array,
        array,
        array_offset,
    });
    BB_JNI.get()
}

/// Calls `f` with the byte slice `[offset .. limit_end]` from a direct or heap `ByteBuffer`.
#[cfg(not(test))]
unsafe fn with_byte_buffer_range<F: FnOnce(&[u8])>(
    env: *mut JNIEnv,
    buf: jobject,
    offset: jint,
    limit_end: Option<jint>,
    f: F,
) -> bool {
    if buf.is_null() || offset < 0 {
        return false;
    }
    let direct_ptr = get_direct_buffer_address(env, buf);
    if !direct_ptr.is_null() {
        let cap = get_direct_buffer_capacity(env, buf);
        if cap < 0 {
            return false;
        }
        let end = match limit_end {
            Some(l) => l,
            None => {
                let Some(bb) = get_bb_jni(env) else {
                    return false;
                };
                call_int_method_a(env, buf, bb.limit, &[])
            }
        };
        if end < offset || (end as i64) > cap {
            return false;
        }
        let slice = std::slice::from_raw_parts(
            (direct_ptr as *const u8).add(offset as usize),
            (end - offset) as usize,
        );
        f(slice);
        return true;
    }

    let Some(bb) = get_bb_jni(env) else {
        return false;
    };
    let end = match limit_end {
        Some(l) => l,
        None => call_int_method_a(env, buf, bb.limit, &[]),
    };
    if end < offset {
        return false;
    }
    if call_boolean_method_a(env, buf, bb.has_array, &[]) == 0 {
        return false;
    }
    let arr_obj = call_object_method_a(env, buf, bb.array, &[]);
    if arr_obj.is_null() || exception_check(env) {
        exception_clear(env);
        return false;
    }
    let base_off = call_int_method_a(env, buf, bb.array_offset, &[]);
    let len = get_array_length(env, arr_obj);
    let start = (base_off as i64) + (offset as i64);
    let stop = (base_off as i64) + (end as i64);
    if start < 0 || stop < start || stop > (len as i64) {
        delete_local_ref(env, arr_obj);
        return false;
    }
    let ptr = get_byte_array_elements(env, arr_obj);
    if ptr.is_null() {
        delete_local_ref(env, arr_obj);
        return false;
    }
    let slice = std::slice::from_raw_parts(
        (ptr as *const u8).add(start as usize),
        (stop - start) as usize,
    );
    f(slice);
    release_byte_array_elements(env, arr_obj, ptr, JNI_ABORT);
    delete_local_ref(env, arr_obj);
    true
}

#[cfg(not(test))]
unsafe fn make_byte_array(env: *mut JNIEnv, data: &[u8]) -> jbyteArray {
    let out = new_byte_array(env, data.len() as jint);
    if !out.is_null() && !data.is_empty() {
        set_byte_array_region(env, out, 0, data.len() as jint, data.as_ptr() as *const jbyte);
    }
    out
}

#[cfg(not(test))]
unsafe extern "C" fn rust_utilities_md5(env: *mut JNIEnv, _cls: jclass, input: jstring) -> jstring {
    let Some(s) = JniUtfString::from_raw(env, input) else {
        return std::ptr::null_mut();
    };
    let hex = hash_hex::md5_hex(s.as_c_str().to_bytes());
    new_string_utf_str(env, &hex)
}

#[cfg(not(test))]
unsafe extern "C" fn rust_utilities_sha256_str(
    env: *mut JNIEnv,
    _cls: jclass,
    input: jstring,
) -> jstring {
    let Some(s) = JniUtfString::from_raw(env, input) else {
        return std::ptr::null_mut();
    };
    let hex = sha256::sha256_hex(s.as_c_str().to_bytes());
    new_string_utf_str(env, &hex)
}

#[cfg(not(test))]
unsafe extern "C" fn rust_compute_sha1_bytes(
    env: *mut JNIEnv,
    _cls: jclass,
    data: jbyteArray,
) -> jbyteArray {
    if data.is_null() {
        return make_byte_array(env, &[0u8; 20]);
    }
    let len = get_array_length(env, data);
    if len < 0 {
        return make_byte_array(env, &[0u8; 20]);
    }
    let ptr = get_byte_array_elements(env, data);
    if ptr.is_null() {
        return make_byte_array(env, &[0u8; 20]);
    }
    let slice = std::slice::from_raw_parts(ptr as *const u8, len as usize);
    let digest = hash_hex::sha1(slice);
    release_byte_array_elements(env, data, ptr, JNI_ABORT);
    make_byte_array(env, &digest)
}

#[cfg(not(test))]
unsafe extern "C" fn rust_compute_sha1_bytes_range(
    env: *mut JNIEnv,
    _cls: jclass,
    data: jbyteArray,
    offset: jint,
    len: jint,
) -> jbyteArray {
    if data.is_null() || offset < 0 || len < 0 {
        return make_byte_array(env, &[0u8; 20]);
    }
    let arr_len = get_array_length(env, data);
    if (offset as i64) + (len as i64) > (arr_len as i64) {
        return make_byte_array(env, &[0u8; 20]);
    }
    let ptr = get_byte_array_elements(env, data);
    if ptr.is_null() {
        return make_byte_array(env, &[0u8; 20]);
    }
    let slice =
        std::slice::from_raw_parts((ptr as *const u8).add(offset as usize), len as usize);
    let digest = hash_hex::sha1(slice);
    release_byte_array_elements(env, data, ptr, JNI_ABORT);
    make_byte_array(env, &digest)
}

#[cfg(not(test))]
unsafe extern "C" fn rust_compute_sha1_bb(
    env: *mut JNIEnv,
    _cls: jclass,
    buf: jobject,
) -> jbyteArray {
    let mut digest = [0u8; 20];
    let _ = with_byte_buffer_range(env, buf, 0, None, |slice| {
        digest = hash_hex::sha1(slice);
    });
    make_byte_array(env, &digest)
}

#[cfg(not(test))]
unsafe extern "C" fn rust_compute_sha1_bb_range(
    env: *mut JNIEnv,
    _cls: jclass,
    buf: jobject,
    offset: jint,
    limit_end: jint,
) -> jbyteArray {
    let mut digest = [0u8; 20];
    let _ = with_byte_buffer_range(env, buf, offset, Some(limit_end), |slice| {
        digest = hash_hex::sha1(slice);
    });
    make_byte_array(env, &digest)
}

#[cfg(not(test))]
unsafe extern "C" fn rust_compute_sha256_bytes(
    env: *mut JNIEnv,
    _cls: jclass,
    data: jbyteArray,
) -> jbyteArray {
    if data.is_null() {
        return make_byte_array(env, &[0u8; 32]);
    }
    let len = get_array_length(env, data);
    if len < 0 {
        return make_byte_array(env, &[0u8; 32]);
    }
    let ptr = get_byte_array_elements(env, data);
    if ptr.is_null() {
        return make_byte_array(env, &[0u8; 32]);
    }
    let slice = std::slice::from_raw_parts(ptr as *const u8, len as usize);
    let digest = sha256::sha256_bytes(slice);
    release_byte_array_elements(env, data, ptr, JNI_ABORT);
    make_byte_array(env, &digest)
}

#[cfg(not(test))]
unsafe extern "C" fn rust_compute_sha256_bytes_range(
    env: *mut JNIEnv,
    _cls: jclass,
    data: jbyteArray,
    offset: jint,
    len: jlong,
) -> jbyteArray {
    let count = len as i32;
    if data.is_null() || offset < 0 || count < 0 {
        return make_byte_array(env, &[0u8; 32]);
    }
    let arr_len = get_array_length(env, data);
    if (offset as i64) + (count as i64) > (arr_len as i64) {
        return make_byte_array(env, &[0u8; 32]);
    }
    let ptr = get_byte_array_elements(env, data);
    if ptr.is_null() {
        return make_byte_array(env, &[0u8; 32]);
    }
    let slice =
        std::slice::from_raw_parts((ptr as *const u8).add(offset as usize), count as usize);
    let digest = sha256::sha256_bytes(slice);
    release_byte_array_elements(env, data, ptr, JNI_ABORT);
    make_byte_array(env, &digest)
}

#[cfg(not(test))]
unsafe extern "C" fn rust_compute_sha256_varargs(
    env: *mut JNIEnv,
    _cls: jclass,
    args: jni_abi::jobjectArray,
) -> jbyteArray {
    if args.is_null() {
        return make_byte_array(env, &[0u8; 32]);
    }
    let count = get_array_length(env, args);
    let get_elem = (*(*env)).GetObjectArrayElement;
    let Some(get_elem) = get_elem else {
        return make_byte_array(env, &[0u8; 32]);
    };
    let mut hasher = sha256::Sha256::new();
    for i in 0..count {
        let elem = get_elem(env, args, i);
        if elem.is_null() {
            return make_byte_array(env, &[0u8; 32]);
        }
        let len = get_array_length(env, elem);
        let ptr = get_byte_array_elements(env, elem);
        if ptr.is_null() {
            delete_local_ref(env, elem);
            return make_byte_array(env, &[0u8; 32]);
        }
        let slice = std::slice::from_raw_parts(ptr as *const u8, len.max(0) as usize);
        hasher.update(slice);
        release_byte_array_elements(env, elem, ptr, JNI_ABORT);
        delete_local_ref(env, elem);
    }
    let digest = hasher.finalize_bytes();
    make_byte_array(env, &digest)
}

#[cfg(not(test))]
unsafe extern "C" fn rust_compute_sha256_bytes_bb(
    env: *mut JNIEnv,
    _cls: jclass,
    b1: jbyteArray,
    o1: jint,
    l1: jint,
    b2: jobject,
    o2: jint,
    l2: jint,
) -> jbyteArray {
    if b1.is_null() || o1 < 0 || l1 < 0 || b2.is_null() {
        return make_byte_array(env, &[0u8; 32]);
    }
    let arr_len = get_array_length(env, b1);
    if (o1 as i64) + (l1 as i64) > (arr_len as i64) {
        return make_byte_array(env, &[0u8; 32]);
    }
    let mut hasher = sha256::Sha256::new();
    let ptr = get_byte_array_elements(env, b1);
    if ptr.is_null() {
        return make_byte_array(env, &[0u8; 32]);
    }
    let s1 = std::slice::from_raw_parts((ptr as *const u8).add(o1 as usize), l1 as usize);
    hasher.update(s1);
    release_byte_array_elements(env, b1, ptr, JNI_ABORT);

    let ok = with_byte_buffer_range(env, b2, o2, Some(l2), |s2| {
        hasher.update(s2);
    });
    if !ok {
        return make_byte_array(env, &[0u8; 32]);
    }
    make_byte_array(env, &hasher.finalize_bytes())
}

#[cfg(not(test))]
unsafe fn feed_byte_array_sha512(
    env: *mut JNIEnv,
    arr: jbyteArray,
    hasher: &mut hash_hex::Sha512,
) -> bool {
    if arr.is_null() {
        return false;
    }
    let len = get_array_length(env, arr);
    if len < 0 {
        return false;
    }
    let ptr = get_byte_array_elements(env, arr);
    if ptr.is_null() {
        return false;
    }
    let slice = std::slice::from_raw_parts(ptr as *const u8, len as usize);
    hasher.update(slice);
    release_byte_array_elements(env, arr, ptr, JNI_ABORT);
    true
}

#[cfg(not(test))]
unsafe extern "C" fn rust_compute_sha512_1(
    env: *mut JNIEnv,
    _cls: jclass,
    a: jbyteArray,
) -> jbyteArray {
    let mut hasher = hash_hex::Sha512::new();
    if !feed_byte_array_sha512(env, a, &mut hasher) {
        return make_byte_array(env, &[0u8; 64]);
    }
    make_byte_array(env, &hasher.finalize())
}

#[cfg(not(test))]
unsafe extern "C" fn rust_compute_sha512_2(
    env: *mut JNIEnv,
    _cls: jclass,
    a: jbyteArray,
    b: jbyteArray,
) -> jbyteArray {
    let mut hasher = hash_hex::Sha512::new();
    if !feed_byte_array_sha512(env, a, &mut hasher)
        || !feed_byte_array_sha512(env, b, &mut hasher)
    {
        return make_byte_array(env, &[0u8; 64]);
    }
    make_byte_array(env, &hasher.finalize())
}

#[cfg(not(test))]
unsafe extern "C" fn rust_compute_sha512_3(
    env: *mut JNIEnv,
    _cls: jclass,
    a: jbyteArray,
    b: jbyteArray,
    c: jbyteArray,
) -> jbyteArray {
    let mut hasher = hash_hex::Sha512::new();
    if !feed_byte_array_sha512(env, a, &mut hasher)
        || !feed_byte_array_sha512(env, b, &mut hasher)
        || !feed_byte_array_sha512(env, c, &mut hasher)
    {
        return make_byte_array(env, &[0u8; 64]);
    }
    make_byte_array(env, &hasher.finalize())
}

#[cfg(not(test))]
unsafe extern "C" fn rust_svg_decompress(
    env: *mut JNIEnv,
    _cls: jclass,
    encoded: jbyteArray,
) -> jstring {
    if encoded.is_null() {
        return new_string_utf_str(env, "");
    }
    let len = get_array_length(env, encoded);
    if len < 0 {
        return new_string_utf_str(env, "");
    }
    let ptr = get_byte_array_elements(env, encoded);
    if ptr.is_null() {
        return new_string_utf_str(env, "");
    }
    let slice = std::slice::from_raw_parts(ptr as *const u8, len as usize);
    let out = svg::decompress(slice);
    release_byte_array_elements(env, encoded, ptr, JNI_ABORT);
    new_string_utf_str(env, &out)
}

#[cfg(not(test))]
struct PathJni {
    cls: jclass,
    init: jni_abi::jmethodID,
    move_to: jni_abi::jmethodID,
    r_move_to: jni_abi::jmethodID,
    line_to: jni_abi::jmethodID,
    r_line_to: jni_abi::jmethodID,
    cubic_to: jni_abi::jmethodID,
    close: jni_abi::jmethodID,
}

#[cfg(not(test))]
unsafe impl Send for PathJni {}
#[cfg(not(test))]
unsafe impl Sync for PathJni {}

#[cfg(not(test))]
static PATH_JNI: std::sync::OnceLock<PathJni> = std::sync::OnceLock::new();

#[cfg(not(test))]
unsafe fn get_path_jni(env: *mut JNIEnv) -> Option<&'static PathJni> {
    if let Some(c) = PATH_JNI.get() {
        return Some(c);
    }
    let local_cls = find_class(env, CStr::from_bytes_with_nul_unchecked(b"android/graphics/Path\0"));
    if local_cls.is_null() || exception_check(env) {
        exception_clear(env);
        return None;
    }
    let global_cls = match (*(*env)).NewGlobalRef {
        Some(f) => f(env, local_cls),
        None => std::ptr::null_mut(),
    };
    delete_local_ref(env, local_cls);
    if global_cls.is_null() {
        return None;
    }
    let init = jni_abi::get_method_id(
        env,
        global_cls,
        CStr::from_bytes_with_nul_unchecked(b"<init>\0"),
        CStr::from_bytes_with_nul_unchecked(b"()V\0"),
    );
    let move_to = jni_abi::get_method_id(
        env,
        global_cls,
        CStr::from_bytes_with_nul_unchecked(b"moveTo\0"),
        CStr::from_bytes_with_nul_unchecked(b"(FF)V\0"),
    );
    let r_move_to = jni_abi::get_method_id(
        env,
        global_cls,
        CStr::from_bytes_with_nul_unchecked(b"rMoveTo\0"),
        CStr::from_bytes_with_nul_unchecked(b"(FF)V\0"),
    );
    let line_to = jni_abi::get_method_id(
        env,
        global_cls,
        CStr::from_bytes_with_nul_unchecked(b"lineTo\0"),
        CStr::from_bytes_with_nul_unchecked(b"(FF)V\0"),
    );
    let r_line_to = jni_abi::get_method_id(
        env,
        global_cls,
        CStr::from_bytes_with_nul_unchecked(b"rLineTo\0"),
        CStr::from_bytes_with_nul_unchecked(b"(FF)V\0"),
    );
    let cubic_to = jni_abi::get_method_id(
        env,
        global_cls,
        CStr::from_bytes_with_nul_unchecked(b"cubicTo\0"),
        CStr::from_bytes_with_nul_unchecked(b"(FFFFFF)V\0"),
    );
    let close = jni_abi::get_method_id(
        env,
        global_cls,
        CStr::from_bytes_with_nul_unchecked(b"close\0"),
        CStr::from_bytes_with_nul_unchecked(b"()V\0"),
    );
    if init.is_null()
        || move_to.is_null()
        || r_move_to.is_null()
        || line_to.is_null()
        || r_line_to.is_null()
        || cubic_to.is_null()
        || close.is_null()
    {
        exception_clear(env);
        return None;
    }
    let _ = PATH_JNI.set(PathJni {
        cls: global_cls,
        init,
        move_to,
        r_move_to,
        line_to,
        r_line_to,
        cubic_to,
        close,
    });
    PATH_JNI.get()
}

#[cfg(not(test))]
thread_local! {
    static SVG_CMD_SCRATCH: RefCell<Vec<svg::PathCmd>> = RefCell::new(Vec::new());
}

#[cfg(not(test))]
unsafe extern "C" fn rust_svg_do_path(
    env: *mut JNIEnv,
    _cls: jclass,
    path_str: jstring,
) -> jobject {
    let Some(pj) = get_path_jni(env) else {
        return std::ptr::null_mut();
    };
    let path_obj = jni_abi::new_object_a(env, pj.cls, pj.init, &[]);
    if path_obj.is_null() || path_str.is_null() {
        return path_obj;
    }
    let Some(s) = JniUtfString::from_raw(env, path_str) else {
        return path_obj;
    };
    let Ok(rust_str) = s.as_c_str().to_str() else {
        return path_obj;
    };
    SVG_CMD_SCRATCH.with(|cell| {
        let mut cmds = cell.borrow_mut();
        svg::parse_path_cmds(rust_str, &mut cmds);
        for cmd in cmds.iter().copied() {
            match cmd {
                svg::PathCmd::MoveTo(x, y) => {
                    let args = [jni_abi::jvalue { f: x }, jni_abi::jvalue { f: y }];
                    jni_abi::call_void_method_a(env, path_obj, pj.move_to, &args);
                }
                svg::PathCmd::RMoveTo(x, y) => {
                    let args = [jni_abi::jvalue { f: x }, jni_abi::jvalue { f: y }];
                    jni_abi::call_void_method_a(env, path_obj, pj.r_move_to, &args);
                }
                svg::PathCmd::LineTo(x, y) => {
                    let args = [jni_abi::jvalue { f: x }, jni_abi::jvalue { f: y }];
                    jni_abi::call_void_method_a(env, path_obj, pj.line_to, &args);
                }
                svg::PathCmd::RLineTo(x, y) => {
                    let args = [jni_abi::jvalue { f: x }, jni_abi::jvalue { f: y }];
                    jni_abi::call_void_method_a(env, path_obj, pj.r_line_to, &args);
                }
                svg::PathCmd::CubicTo(x1, y1, x2, y2, x, y) => {
                    let args = [
                        jni_abi::jvalue { f: x1 },
                        jni_abi::jvalue { f: y1 },
                        jni_abi::jvalue { f: x2 },
                        jni_abi::jvalue { f: y2 },
                        jni_abi::jvalue { f: x },
                        jni_abi::jvalue { f: y },
                    ];
                    jni_abi::call_void_method_a(env, path_obj, pj.cubic_to, &args);
                }
                svg::PathCmd::Close => {
                    jni_abi::call_void_method_a(env, path_obj, pj.close, &[]);
                }
            }
        }
    });
    path_obj
}

#[cfg(not(test))]
unsafe extern "C" fn rust_fix_emoji(env: *mut JNIEnv, _cls: jclass, input: jstring) -> jstring {
    if input.is_null() {
        return std::ptr::null_mut();
    }
    let (Some(get_len), Some(get_chars), Some(rel_chars), Some(new_str)) = (
        (*(*env)).GetStringLength,
        (*(*env)).GetStringChars,
        (*(*env)).ReleaseStringChars,
        (*(*env)).NewString,
    ) else {
        return input;
    };
    let len = get_len(env, input);
    if len <= 0 {
        return input;
    }
    let ptr = get_chars(env, input, std::ptr::null_mut());
    if ptr.is_null() {
        return input;
    }
    let slice = std::slice::from_raw_parts(ptr, len as usize);
    let modified = emoji::fix_emoji_utf16(slice);
    rel_chars(env, input, ptr);
    match modified {
        None => input,
        Some(buf) => new_str(env, buf.as_ptr(), buf.len() as jint),
    }
}

#[cfg(not(test))]
unsafe extern "C" fn rust_is_good_prime(
    env: *mut JNIEnv,
    _cls: jclass,
    prime: jbyteArray,
    g: jint,
) -> jboolean {
    if prime.is_null() {
        return 0;
    }
    let len = get_array_length(env, prime);
    if len != 256 {
        return 0;
    }
    let ptr = get_byte_array_elements(env, prime);
    if ptr.is_null() {
        return 0;
    }
    let slice = std::slice::from_raw_parts(ptr as *const u8, len as usize);
    let ok = dh_prime::is_good_prime(slice, g);
    release_byte_array_elements(env, prime, ptr, JNI_ABORT);
    if ok { 1 } else { 0 }
}

#[cfg(not(test))]
unsafe extern "C" fn rust_is_trusted_github_url(
    env: *mut JNIEnv,
    _cls: jclass,
    url: jstring,
) -> jboolean {
    let Some(s) = JniUtfString::from_raw(env, url) else {
        return 0;
    };
    let Ok(u) = s.as_c_str().to_str() else {
        return 0;
    };
    if updater::is_trusted_github_url(u) { 1 } else { 0 }
}

#[cfg(not(test))]
unsafe extern "C" fn rust_sanitize_apk_filename(
    env: *mut JNIEnv,
    _cls: jclass,
    apk_name: jstring,
    tag_name: jstring,
) -> jstring {
    let a = JniUtfString::from_raw(env, apk_name);
    let t = JniUtfString::from_raw(env, tag_name);
    let a_str = a.as_ref().and_then(|s| s.as_c_str().to_str().ok());
    let t_str = t.as_ref().and_then(|s| s.as_c_str().to_str().ok());
    let clean = updater::sanitize_apk_filename(a_str, t_str);
    new_string_utf_str(env, &clean)
}

#[cfg(not(test))]
unsafe extern "C" fn rust_gzip_decompress(
    env: *mut JNIEnv,
    _cls: jclass,
    input: jbyteArray,
    max_out: jint,
) -> jbyteArray {
    if input.is_null() || max_out <= 0 {
        return std::ptr::null_mut();
    }
    let len = get_array_length(env, input);
    if len <= 0 {
        return std::ptr::null_mut();
    }
    let ptr = get_byte_array_elements(env, input);
    if ptr.is_null() {
        return std::ptr::null_mut();
    }
    let slice = std::slice::from_raw_parts(ptr as *const u8, len as usize);
    let out = gzip::decompress_gzip(slice, max_out as usize);
    release_byte_array_elements(env, input, ptr, JNI_ABORT);
    match out {
        Some(bytes) => make_byte_array(env, &bytes),
        None => std::ptr::null_mut(),
    }
}
