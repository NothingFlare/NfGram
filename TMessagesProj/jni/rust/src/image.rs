//! Rust replacement & JNI facade for `TMessagesProj/jni/image.cpp`.
//!
//! Implements `imageOnJNILoad`, `needInvert`, `pinBitmap`, `unpinBitmap`,
//! zero-steady-state-allocation `stackBlurBitmap`, and `generateGradient`,
//! plus JNI-safe guards for `blurBitmap`, `calcCDT`, and `drawDitheredGradient`.

#![allow(non_snake_case, dead_code)]

#[cfg(not(test))]
use crate::jni_abi::{
    get_int_array_elements, jboolean, jclass, jfloat, jint, jintArray, jobject,
    release_int_array_elements, JNIEnv, JavaVM, JNI_ABORT,
};
use std::cell::RefCell;
#[cfg(not(test))]
use std::os::raw::{c_int, c_void};

#[cfg(not(test))]
#[repr(C)]
#[derive(Default)]
struct AndroidBitmapInfo {
    width: u32,
    height: u32,
    stride: u32,
    format: i32,
    flags: u32,
}

#[cfg(not(test))]
const ANDROID_BITMAP_RESULT_SUCCESS: i32 = 0;
#[cfg(not(test))]
const ANDROID_BITMAP_FORMAT_RGBA_8888: i32 = 1;

#[cfg(not(test))]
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

    fn nfgram_image_on_jni_load(vm: *mut JavaVM, env: *mut JNIEnv) -> jint;
    fn nfgram_image_blur_bitmap(
        env: *mut JNIEnv,
        clazz: jclass,
        bitmap: jobject,
        radius: jint,
        unpin: jint,
        width: jint,
        height: jint,
        stride: jint,
    );
    fn nfgram_image_calc_cdt(
        env: *mut JNIEnv,
        clazz: jclass,
        hsv_buffer: jobject,
        width: jint,
        height: jint,
        buffer: jobject,
        calc_buffer: jobject,
    );
    fn nfgram_image_draw_dithered_gradient(
        env: *mut JNIEnv,
        clazz: jclass,
        bitmap: jobject,
        colors: jintArray,
        start_x: jint,
        start_y: jint,
        end_x: jint,
        end_y: jint,
    );
}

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

pub fn should_invert_rgba_pixels(pix: &[u8], width: usize, height: usize, stride: usize) -> bool {
    if width == 0 || height == 0 || stride != width * 4 || width * height > 150 * 150 {
        return false;
    }
    let mut has_alpha = false;
    let mut matching = 0.0f32;
    let mut total = 0.0f32;

    for y in 0..height {
        for x in 0..width {
            let index = y * stride + x * 4;
            let a = pix[index + 3];
            let alpha = (a as f32) / 255.0;

            let r = ((pix[index] as f32) * alpha) as u8;
            let g = ((pix[index + 1] as f32) * alpha) as u8;
            let b = ((pix[index + 2] as f32) * alpha) as u8;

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

    has_alpha && total > 0.0 && (matching / total) > 0.85
}

/// Zero-steady-state-allocation RGBA_8888 StackBlur matching `image.cpp`.
pub fn stack_blur_rgba8888(pixels: &mut [u8], w: usize, h: usize, stride: usize, radius: usize) {
    if radius < 1 || w == 0 || h == 0 || stride < w * 4 {
        return;
    }
    let wm = w - 1;
    let hm = h - 1;
    let wh = w * h;
    let div = radius * 2 + 1;
    let r1 = (radius + 1) as i32;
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

        // Horizontal pass
        let mut yi = 0usize;
        for y in 0..h {
            let mut rinsum = 0i32;
            let mut ginsum = 0i32;
            let mut binsum = 0i32;
            let mut ainsum = 0i32;
            let mut routsum = 0i32;
            let mut goutsum = 0i32;
            let mut boutsum = 0i32;
            let mut aoutsum = 0i32;
            let mut rsum = 0i32;
            let mut gsum = 0i32;
            let mut bsum = 0i32;
            let mut asum = 0i32;

            let rad_i = radius as isize;
            for i in -rad_i..=rad_i {
                let s_idx = ((i + rad_i) as usize) * 4;
                let px_x = (i.max(0) as usize).min(wm);
                let off = y * stride + px_x * 4;
                let sr = pixels[off] as i32;
                let sg = pixels[off + 1] as i32;
                let sb = pixels[off + 2] as i32;
                let sa = pixels[off + 3] as i32;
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

            let mut stackpointer = radius;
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

                let stackstart = stackpointer + div - radius;
                let s_out = (stackstart % div) * 4;
                routsum -= stack[s_out];
                goutsum -= stack[s_out + 1];
                boutsum -= stack[s_out + 2];
                aoutsum -= stack[s_out + 3];

                if y == 0 {
                    vmin[x] = (x + radius + 1).min(wm) as i32;
                }
                let off = y * stride + (vmin[x] as usize) * 4;
                let nr = pixels[off] as i32;
                let ng = pixels[off + 1] as i32;
                let nb = pixels[off + 2] as i32;
                let na = pixels[off + 3] as i32;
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
                let ir = stack[s_in];
                let ig = stack[s_in + 1];
                let ib = stack[s_in + 2];
                let ia = stack[s_in + 3];

                routsum += ir;
                goutsum += ig;
                boutsum += ib;
                aoutsum += ia;
                rinsum -= ir;
                ginsum -= ig;
                binsum -= ib;
                ainsum -= ia;

                yi += 1;
            }
        }

        // Vertical pass
        for x in 0..w {
            let mut rinsum = 0i32;
            let mut ginsum = 0i32;
            let mut binsum = 0i32;
            let mut ainsum = 0i32;
            let mut routsum = 0i32;
            let mut goutsum = 0i32;
            let mut boutsum = 0i32;
            let mut aoutsum = 0i32;
            let mut rsum = 0i32;
            let mut gsum = 0i32;
            let mut bsum = 0i32;
            let mut asum = 0i32;

            let rad_i = radius as isize;
            let mut yp = -rad_i * (w as isize);
            for i in -rad_i..=rad_i {
                let py_idx = (yp.max(0) as usize) + x;
                let p4 = py_idx * 4;
                let sr = rgba[p4];
                let sg = rgba[p4 + 1];
                let sb = rgba[p4 + 2];
                let sa = rgba[p4 + 3];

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

            let mut stackpointer = radius;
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

                let stackstart = stackpointer + div - radius;
                let s_out = (stackstart % div) * 4;
                routsum -= stack[s_out];
                goutsum -= stack[s_out + 1];
                boutsum -= stack[s_out + 2];
                aoutsum -= stack[s_out + 3];

                if x == 0 {
                    vmin[y] = ((y + radius + 1).min(hm) * w) as i32;
                }
                let p4 = (x + (vmin[y] as usize)) * 4;
                let nr = rgba[p4];
                let ng = rgba[p4 + 1];
                let nb = rgba[p4 + 2];
                let na = rgba[p4 + 3];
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
                let ir = stack[s_in];
                let ig = stack[s_in + 1];
                let ib = stack[s_in + 2];
                let ia = stack[s_in + 3];

                routsum += ir;
                goutsum += ig;
                boutsum += ib;
                aoutsum += ia;
                rinsum -= ir;
                ginsum -= ig;
                binsum -= ib;
                ainsum -= ia;
            }
        }
    });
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

/// Zero-steady-state-allocation animated chat background gradient generator.
pub fn generate_gradient_rgba8888(
    pixels: &mut [u8],
    phase: i32,
    progress: f32,
    width: usize,
    height: usize,
    stride: usize,
    colors_bytes: &[u8],
) {
    if width == 0 || height == 0 || stride < width * 4 || colors_bytes.len() < 16 {
        return;
    }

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
        if cache.width != width
            || cache.height != height
            || cache.coords.len() != width * height * 2
        {
            cache.width = width;
            cache.height = height;
            cache.coords.resize(width * height * 2, 0.0);

            let wf = width as f32;
            let hf = height as f32;
            for y in 0..height {
                let direct_y = (y as f32) / hf;
                let center_y = direct_y - 0.5;
                let center_y2 = center_y * center_y;
                for x in 0..width {
                    let direct_x = (x as f32) / wf;
                    let center_x = direct_x - 0.5;
                    let center_dist = (center_x * center_x + center_y2).sqrt();
                    let swirl_factor = 0.35 * center_dist;
                    let theta = swirl_factor * swirl_factor * 0.8 * 8.0;
                    let (sin_t, cos_t) = theta.sin_cos();

                    let idx = (y * width + x) * 2;
                    cache.coords[idx] =
                        (0.5 + center_x * cos_t - center_y * sin_t).clamp(0.0, 1.0);
                    cache.coords[idx + 1] =
                        (0.5 + center_x * sin_t + center_y * cos_t).clamp(0.0, 1.0);
                }
            }
        }

        let coords = &cache.coords;
        for y in 0..height {
            let row_off = y * stride;
            let row_coord_off = y * width * 2;
            for x in 0..width {
                let idx = row_coord_off + x * 2;
                let px = coords[idx];
                let py = coords[idx + 1];

                let mut distance_sum = 0.0f32;
                let mut r = 0.0f32;
                let mut g = 0.0f32;
                let mut b = 0.0f32;

                for i in 0..colors_count {
                    let dx = px - color_pos[i].0;
                    let dy = py - color_pos[i].1;
                    let d = (0.9 - (dx * dx + dy * dy).sqrt()).max(0.0);
                    let d2 = d * d;
                    let w = d2 * d2;
                    distance_sum += w;

                    r += w * color_rgb[i].0;
                    g += w * color_rgb[i].1;
                    b += w * color_rgb[i].2;
                }

                let inv = if distance_sum > 0.0 {
                    255.0 / distance_sum
                } else {
                    0.0
                };
                let off = row_off + x * 4;
                pixels[off] = (b * inv) as u8;
                pixels[off + 1] = (g * inv) as u8;
                pixels[off + 2] = (r * inv) as u8;
                pixels[off + 3] = 0xff;
            }
        }
    });
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn imageOnJNILoad(vm: *mut JavaVM, env: *mut JNIEnv) -> jint {
    nfgram_image_on_jni_load(vm, env)
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Utilities_needInvert(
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
    let invert = should_invert_rgba_pixels(pix, w, h, st);

    if unpin != 0 {
        AndroidBitmap_unlockPixels(env, bitmap);
    }
    if invert {
        1
    } else {
        0
    }
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Utilities_pinBitmap(
    env: *mut JNIEnv,
    _clazz: jclass,
    bitmap: jobject,
) -> jint {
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

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Utilities_unpinBitmap(
    env: *mut JNIEnv,
    _clazz: jclass,
    bitmap: jobject,
) {
    if bitmap.is_null() {
        return;
    }
    AndroidBitmap_unlockPixels(env, bitmap);
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Utilities_blurBitmap(
    env: *mut JNIEnv,
    clazz: jclass,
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
    nfgram_image_blur_bitmap(env, clazz, bitmap, radius, unpin, width, height, stride);
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Utilities_calcCDT(
    env: *mut JNIEnv,
    clazz: jclass,
    hsv_buffer: jobject,
    width: jint,
    height: jint,
    buffer: jobject,
    calc_buffer: jobject,
) {
    if hsv_buffer.is_null() || buffer.is_null() || calc_buffer.is_null() {
        return;
    }
    nfgram_image_calc_cdt(env, clazz, hsv_buffer, width, height, buffer, calc_buffer);
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Utilities_stackBlurBitmap(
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
    let st = info.stride as usize;
    let pixels = std::slice::from_raw_parts_mut(pixels_raw as *mut u8, h * st);
    stack_blur_rgba8888(pixels, w, h, st, radius as usize);
    AndroidBitmap_unlockPixels(env, bitmap);
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Utilities_drawDitheredGradient(
    env: *mut JNIEnv,
    clazz: jclass,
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
    nfgram_image_draw_dithered_gradient(
        env, clazz, bitmap, colors, start_x, start_y, end_x, end_y,
    );
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Utilities_generateGradient(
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
    generate_gradient_rgba8888(pixels, phase, progress, w, h, st, colors_bytes);

    release_int_array_elements(env, colors, colors_ptr, JNI_ABORT);
    if unpin != 0 {
        AndroidBitmap_unlockPixels(env, bitmap);
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn dark_transparent_icon_triggers_invert() {
        let mut pix = vec![0u8; 4 * 4 * 4];
        for px in pix.chunks_exact_mut(4) {
            px[0] = 10;
            px[1] = 10;
            px[2] = 10;
            px[3] = 200;
        }
        assert!(should_invert_rgba_pixels(&pix, 4, 4, 16));
    }

    #[test]
    fn bright_opaque_image_does_not_invert() {
        let mut pix = vec![255u8; 4 * 4 * 4];
        for px in pix.chunks_exact_mut(4) {
            px[3] = 255;
        }
        assert!(!should_invert_rgba_pixels(&pix, 4, 4, 16));
    }

    #[test]
    fn stack_blur_smooths_impulse_and_preserves_uniform_color() {
        let w = 16usize;
        let h = 16usize;
        let stride = w * 4;
        let mut uniform = vec![120u8; h * stride];
        stack_blur_rgba8888(&mut uniform, w, h, stride, 3);
        assert_eq!(uniform[8 * stride + 8 * 4], 120);

        let mut impulse = vec![0u8; h * stride];
        impulse[8 * stride + 8 * 4] = 255;
        impulse[8 * stride + 8 * 4 + 3] = 255;
        stack_blur_rgba8888(&mut impulse, w, h, stride, 2);
        assert!(impulse[8 * stride + 8 * 4] < 255);
        assert!(impulse[8 * stride + 7 * 4] > 0);
    }

    #[test]
    fn generate_gradient_fills_opaque_pixels_and_reuses_cache() {
        let w = 16usize;
        let h = 16usize;
        let stride = w * 4;
        let mut pixels = vec![0u8; h * stride];
        let colors: [u8; 16] = [
            255, 0, 0, 255, // color 0
            0, 255, 0, 255, // color 1
            0, 0, 255, 255, // color 2
            255, 255, 0, 255, // color 3
        ];
        generate_gradient_rgba8888(&mut pixels, 0, 0.25, w, h, stride, &colors);
        assert_eq!(pixels[3], 0xff);
        assert!(pixels.chunks_exact(4).any(|p| p[0] > 0 || p[1] > 0 || p[2] > 0));

        // Second call with same dimensions reuses GRADIENT_CACHE without reallocating
        generate_gradient_rgba8888(&mut pixels, 1, 0.75, w, h, stride, &colors);
        assert_eq!(pixels[3], 0xff);
    }
}
