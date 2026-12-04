//! Rust replacement for `TMessagesProj/jni/secureid_ocr.cpp`.
//!
//! Implements MRZ (Machine Readable Zone) corner detection via Hough transform,
//! adaptive Otsu tile binarization + character bounding box extraction,
//! neural-network character recognition using `genann`, and NV12->ARGB bitmap upload.

#![allow(non_snake_case, dead_code, clippy::needless_range_loop)]

#[cfg(not(test))]
use crate::fast_edge::canny_edge_detect_slice;
#[cfg(not(test))]
use crate::genann::{genann_free, genann_init, genann_run};
#[cfg(all(not(test), not(feature = "standalone_so")))]
use crate::jni_abi::{get_byte_array_elements, release_byte_array_elements, JNI_ABORT};
#[cfg(not(test))]
use crate::jni_abi::{
    find_class, get_method_id, get_object_class, jclass,
    jint, jintArray, jobject, jobjectArray, jsize, jstring, jvalue, new_int_array, new_object_a,
    new_object_array, new_string_utf_str, set_int_array_region,
    set_object_array_element, JNIEnv,
};
use std::f64::consts::PI;
#[cfg(not(test))]
use std::ffi::CStr;
#[cfg(not(test))]
use std::os::raw::{c_char, c_double, c_int, c_void};

const ANDROID_BITMAP_RESULT_SUCCESS: i32 = 0;
const ANDROID_BITMAP_FORMAT_RGBA_8888: i32 = 1;
const ANDROID_BITMAP_FORMAT_A_8: i32 = 8;
const AASSET_MODE_STREAMING: i32 = 2;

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

    fn AAssetManager_fromJava(env: *mut JNIEnv, asset_manager: jobject) -> *mut c_void;
    fn AAssetManager_open(
        mgr: *mut c_void,
        filename: *const c_char,
        mode: c_int,
    ) -> *mut c_void;
    fn AAsset_read(asset: *mut c_void, buf: *mut c_void, count: usize) -> c_int;
    fn AAsset_close(asset: *mut c_void);
}

#[cfg(all(not(test), not(feature = "standalone_so")))]
extern "C" {
    fn nfgram_nv12_to_argb(
        src_y: *const u8,
        src_stride_y: c_int,
        src_uv: *const u8,
        src_stride_uv: c_int,
        dst_argb: *mut u8,
        dst_stride_argb: c_int,
        width: c_int,
        height: c_int,
    );
}

#[derive(Copy, Clone, Debug)]
pub struct Line {
    pub theta: f64,
    pub r: f64,
}

pub fn detect_lines(width: usize, height: usize, pixels: &[u8], threshold: i32) -> Vec<Line> {
    const NEIGHBOURHOOD_SIZE: isize = 4;
    const MAX_THETA: usize = 180;
    let theta_step = PI / (MAX_THETA as f64);

    let hough_height = ((2.0f64.sqrt() * (height.max(width) as f64)) as usize) / 2;
    if hough_height <= NEIGHBOURHOOD_SIZE as usize {
        return Vec::new();
    }
    let double_height = 2 * hough_height;
    let mut hough_array = vec![0i32; MAX_THETA * double_height];

    let center_x = (width / 2) as isize;
    let center_y = (height / 2) as isize;

    let mut sin_cache = [0.0f64; MAX_THETA];
    let mut cos_cache = [0.0f64; MAX_THETA];
    for t in 0..MAX_THETA {
        let real_theta = (t as f64) * theta_step;
        sin_cache[t] = real_theta.sin();
        cos_cache[t] = real_theta.cos();
    }

    let mut num_points = 0usize;
    for x in 0..width {
        for y in 0..height {
            if pixels[y * width + x] != 0 {
                let dx = (x as isize - center_x) as f64;
                let dy = (y as isize - center_y) as f64;
                for t in 0..MAX_THETA {
                    let r = (dx * cos_cache[t] + dy * sin_cache[t]) as isize + (hough_height as isize);
                    if r >= 0 && (r as usize) < double_height {
                        hough_array[t * double_height + (r as usize)] += 1;
                    }
                }
                num_points += 1;
            }
        }
    }

    if num_points == 0 {
        return Vec::new();
    }

    let mut lines = Vec::new();
    for t in 0..MAX_THETA {
        for r in (NEIGHBOURHOOD_SIZE as usize)..(double_height - NEIGHBOURHOOD_SIZE as usize) {
            let peak = hough_array[t * double_height + r];
            if peak > threshold {
                let mut is_max = true;
                'search: for dx in -NEIGHBOURHOOD_SIZE..=NEIGHBOURHOOD_SIZE {
                    for dy in -NEIGHBOURHOOD_SIZE..=NEIGHBOURHOOD_SIZE {
                        let mut dt = (t as isize) + dx;
                        if dt < 0 {
                            dt += MAX_THETA as isize;
                        } else if dt >= MAX_THETA as isize {
                            dt -= MAX_THETA as isize;
                        }
                        let dr = (r as isize) + dy;
                        if hough_array[(dt as usize) * double_height + (dr as usize)] > peak {
                            is_max = false;
                            break 'search;
                        }
                    }
                }
                if is_max {
                    lines.push(Line {
                        theta: (t as f64) * theta_step,
                        r: (r as f64) - (hough_height as f64),
                    });
                }
            }
        }
    }

    lines
}

pub fn binarize_bitmap_part(
    in_pixels: &[u32],
    out_pixels: &mut [u8],
    width: usize,
    height: usize,
    in_stride_u32: usize,
    out_stride: usize,
) {
    let mut histogram = [0u32; 256];
    let mut intensity_sum = 0u32;
    for y in 0..height {
        for x in 0..width {
            let px = in_pixels[y * in_stride_u32 + x];
            let l = (((px & 0xFF) + ((px & 0xFF00) >> 8) + ((px & 0xFF_0000) >> 16)) / 3) as usize;
            out_pixels[y * out_stride + x] = l as u8;
            histogram[l] += 1;
            intensity_sum += l as u32;
        }
    }

    let total_pixels = (width * height) as f64;
    let mut threshold = 0u32;
    let mut best_sigma = 0.0f64;
    let mut first_class_pixel_count = 0u32;
    let mut first_class_intensity_sum = 0u32;

    for thresh in 0..255u32 {
        first_class_pixel_count += histogram[thresh as usize];
        first_class_intensity_sum += thresh * histogram[thresh as usize];

        let first_class_prob = (first_class_pixel_count as f64) / total_pixels;
        let second_class_prob = 1.0 - first_class_prob;

        let first_class_mean = (first_class_intensity_sum as f64) / (first_class_pixel_count as f64);
        let second_class_mean = ((intensity_sum - first_class_intensity_sum) as f64)
            / (total_pixels - (first_class_pixel_count as f64));

        let mean_delta = first_class_mean - second_class_mean;
        let sigma = first_class_prob * second_class_prob * mean_delta * mean_delta;

        if sigma > best_sigma {
            best_sigma = sigma;
            threshold = thresh;
        }
    }

    for y in 0..height {
        for x in 0..width {
            let px = in_pixels[y * in_stride_u32 + x];
            let dark = (px & 0xFF) < threshold
                && ((px & 0xFF00) >> 8) < threshold
                && ((px & 0xFF_0000) >> 16) < threshold;
            out_pixels[y * out_stride + x] = if dark { 255 } else { 0 };
        }
    }
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_MrzRecognizer_findCornerPoints(
    env: *mut JNIEnv,
    _clasz: jclass,
    bitmap: jobject,
) -> jintArray {
    let mut info = AndroidBitmapInfo::default();
    if AndroidBitmap_getInfo(env, bitmap, &mut info) != ANDROID_BITMAP_RESULT_SUCCESS {
        return std::ptr::null_mut();
    }
    if info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 {
        return std::ptr::null_mut();
    }
    let width = info.width as usize;
    let height = info.height as usize;
    let mut bitmap_pixels_raw: *mut c_void = std::ptr::null_mut();
    if AndroidBitmap_lockPixels(env, bitmap, &mut bitmap_pixels_raw) != ANDROID_BITMAP_RESULT_SUCCESS
        || bitmap_pixels_raw.is_null()
    {
        return std::ptr::null_mut();
    }

    let in_stride_u32 = (info.stride as usize) / std::mem::size_of::<u32>();
    let bitmap_pixels = std::slice::from_raw_parts(bitmap_pixels_raw as *const u32, height * in_stride_u32);
    let mut img_in = vec![0u8; width * height];
    for y in 0..height {
        for x in 0..width {
            let px = bitmap_pixels[y * in_stride_u32 + x];
            img_in[y * width + x] =
                (((px & 0xFF) + ((px & 0xFF00) >> 8) + ((px & 0xFF_0000) >> 16)) / 3) as u8;
        }
    }
    AndroidBitmap_unlockPixels(env, bitmap);

    let mut img_out = vec![0u8; width * height];
    canny_edge_detect_slice(width, height, &img_in, &mut img_out);

    let lines = detect_lines(width, height, &img_out, 100);
    let mut parallel_groups: Vec<Vec<Line>> = vec![Vec::new(); 36];
    let mut left: Option<Line> = None;
    let mut right: Option<Line> = None;

    for l in lines {
        let is_horiz = l.theta > PI * 0.4 && l.theta < PI * 0.6;
        let is_vert = l.theta < PI * 0.1 || l.theta > PI * 0.9;
        if !is_horiz && !is_vert {
            continue;
        }
        if is_vert && (l.r as i32).abs() < (height as i32) / 4 {
            continue;
        }
        if is_vert {
            let rk = if l.theta < 0.5 { 1.0 } else { -1.0 };
            if left.map_or(true, |cur| cur.r > l.r * rk) {
                left = Some(l);
            }
            if right.map_or(true, |cur| cur.r < l.r * rk) {
                right = Some(l);
            }
        }
        let bucket = ((l.theta / PI) * 36.0).floor() as usize;
        if bucket < parallel_groups.len() {
            parallel_groups[bucket].push(l);
        }
    }

    let largest_group = parallel_groups
        .iter()
        .max_by_key(|g| g.len())
        .map(|g| g.as_slice())
        .unwrap_or(&[]);

    let mut top: Option<Line> = None;
    let mut bottom: Option<Line> = None;
    for &l in largest_group {
        if width > height {
            if top.map_or(true, |cur| cur.r > l.r) {
                top = Some(l);
            }
        } else if top.map_or(true, |cur| l.r.abs() < cur.r.abs()) {
            top = Some(l);
        }
        if bottom.map_or(true, |cur| cur.r < l.r) {
            bottom = Some(l);
        }
    }

    if let (Some(top), Some(bottom), Some(left), Some(right)) = (top, bottom, left, right) {
        if bottom.theta > 1.65 || bottom.theta < 1.55 {
            let mut points = [0i32; 8];
            let mut found_tl = false;
            let mut found_tr = false;
            let mut found_bl = false;
            let mut found_br = false;

            let center_x = (width as f64) / 2.0;
            let center_y = (height as f64) / 2.0;
            let (ltsin, ltcos) = left.theta.sin_cos();
            let (rtsin, rtcos) = right.theta.sin_cos();
            let (ttsin, ttcos) = top.theta.sin_cos();
            let (btsin, btcos) = bottom.theta.sin_cos();

            for y in -((height as i32) / 4)..(height as i32) {
                let yf = y as f64;
                let lx = (((left.r - ((yf - center_y) * ltsin)) / ltcos) + center_x) as i32;
                let ty = (((top.r - (((lx as f64) - center_x) * ttcos)) / ttsin) + center_y) as i32;
                if ty == y {
                    points[0] = lx;
                    points[1] = y;
                    found_tl = true;
                    if found_tr {
                        break;
                    }
                }
                let rx = (((right.r - ((yf - center_y) * rtsin)) / rtcos) + center_x) as i32;
                let ty = (((top.r - (((rx as f64) - center_x) * ttcos)) / ttsin) + center_y) as i32;
                if ty == y {
                    points[2] = rx;
                    points[3] = y;
                    found_tr = true;
                    if found_tl {
                        break;
                    }
                }
            }

            let y_start = (height + height / 3) as i32;
            for y in (0..=y_start).rev() {
                let yf = y as f64;
                let lx = (((left.r - ((yf - center_y) * ltsin)) / ltcos) + center_x) as i32;
                let by = (((bottom.r - (((lx as f64) - center_x) * btcos)) / btsin) + center_y) as i32;
                if by == y {
                    points[4] = lx;
                    points[5] = y;
                    found_bl = true;
                    if found_br {
                        break;
                    }
                }
                let rx = (((right.r - ((yf - center_y) * rtsin)) / rtcos) + center_x) as i32;
                let by = (((bottom.r - (((rx as f64) - center_x) * btcos)) / btsin) + center_y) as i32;
                if by == y {
                    points[6] = rx;
                    points[7] = y;
                    found_br = true;
                    if found_bl {
                        break;
                    }
                }
            }

            if found_tl && found_tr && found_bl && found_br {
                let arr = new_int_array(env, 8);
                set_int_array_region(env, arr, 0, 8, points.as_ptr());
                return arr;
            }
        }
    }

    std::ptr::null_mut()
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_MrzRecognizer_binarizeAndFindCharacters(
    env: *mut JNIEnv,
    _clasz: jclass,
    in_bmp: jobject,
    out_bmp: jobject,
) -> jobjectArray {
    let mut in_info = AndroidBitmapInfo::default();
    let mut out_info = AndroidBitmapInfo::default();
    if AndroidBitmap_getInfo(env, in_bmp, &mut in_info) != ANDROID_BITMAP_RESULT_SUCCESS
        || AndroidBitmap_getInfo(env, out_bmp, &mut out_info) != ANDROID_BITMAP_RESULT_SUCCESS
    {
        return std::ptr::null_mut();
    }
    if in_info.width != out_info.width
        || in_info.height != out_info.height
        || in_info.format != ANDROID_BITMAP_FORMAT_RGBA_8888
        || out_info.format != ANDROID_BITMAP_FORMAT_A_8
    {
        return std::ptr::null_mut();
    }

    let width = in_info.width as usize;
    let height = in_info.height as usize;
    let in_stride_u32 = (in_info.stride as usize) / std::mem::size_of::<u32>();
    let out_stride = out_info.stride as usize;

    let mut in_ptr: *mut c_void = std::ptr::null_mut();
    let mut out_ptr: *mut c_void = std::ptr::null_mut();
    if AndroidBitmap_lockPixels(env, in_bmp, &mut in_ptr) != ANDROID_BITMAP_RESULT_SUCCESS
        || in_ptr.is_null()
    {
        return std::ptr::null_mut();
    }
    if AndroidBitmap_lockPixels(env, out_bmp, &mut out_ptr) != ANDROID_BITMAP_RESULT_SUCCESS
        || out_ptr.is_null()
    {
        AndroidBitmap_unlockPixels(env, in_bmp);
        return std::ptr::null_mut();
    }

    let in_pixels = std::slice::from_raw_parts(in_ptr as *const u32, height * in_stride_u32);
    let out_pixels = std::slice::from_raw_parts_mut(out_ptr as *mut u8, height * out_stride);

    let mut y = 0usize;
    while y < height {
        let mut x = 0usize;
        while x < width {
            let part_w = if x + 120 < width { 120 } else { width - x };
            let part_h = if y + 120 < height { 120 } else { height - y };
            binarize_bitmap_part(
                &in_pixels[y * in_stride_u32 + x..],
                &mut out_pixels[y * out_stride + x..],
                part_w,
                part_h,
                in_stride_u32,
                out_stride,
            );
            x += 120;
        }
        y += 120;
    }

    for y in (height / 2)..(height.saturating_sub(1)) {
        let y_off = y * out_stride;
        let y_prev = (y - 1) * out_stride;
        let y_next = (y + 1) * out_stride;
        for x in 1..(width.saturating_sub(1)) {
            let mut pixel_count = 0;
            for row_off in [y_prev, y_off, y_next] {
                if out_pixels[row_off + x - 1] != 0 {
                    pixel_count += 1;
                }
                if out_pixels[row_off + x] != 0 {
                    pixel_count += 1;
                }
                if out_pixels[row_off + x + 1] != 0 {
                    pixel_count += 1;
                }
            }
            if pixel_count < 3 {
                out_pixels[y_off + x] = 0;
            }
        }
    }

    let mut consecutive_empty_rows = 0usize;
    let mut empty_area_ys: Vec<(usize, usize)> = Vec::new();
    for y in ((height / 2)..height).rev() {
        let mut consecutive_empty_pixels = 0usize;
        let mut max_empty_pixels = 0usize;
        for x in 0..width {
            if out_pixels[y * out_stride + x] == 0 {
                consecutive_empty_pixels += 1;
            } else {
                max_empty_pixels = max_empty_pixels.max(consecutive_empty_pixels);
                consecutive_empty_pixels = 0;
            }
        }
        max_empty_pixels = max_empty_pixels.max(consecutive_empty_pixels);
        if max_empty_pixels > (width / 10) * 8 {
            consecutive_empty_rows += 1;
        } else if consecutive_empty_rows > 0 {
            empty_area_ys.push((y, y + consecutive_empty_rows));
            consecutive_empty_rows = 0;
        }
    }

    let rect_cls_name = CStr::from_bytes_with_nul_unchecked(b"android/graphics/Rect\0");
    let rect_ctor_name = CStr::from_bytes_with_nul_unchecked(b"<init>\0");
    let rect_ctor_sig = CStr::from_bytes_with_nul_unchecked(b"(IIII)V\0");
    let rect_class = find_class(env, rect_cls_name);
    let rect_constructor = get_method_id(env, rect_class, rect_ctor_name, rect_ctor_sig);

    let mut result: Vec<jobjectArray> = Vec::new();
    for pair_idx in 0..empty_area_ys.len().saturating_sub(1) {
        let p = empty_area_ys[pair_idx];
        let next = empty_area_ys[pair_idx + 1];
        if p.0 <= next.1 {
            continue;
        }
        let line_height = p.0 - next.1;
        if line_height < 10 {
            continue;
        }

        let mut consecutive_empty_cols = 0usize;
        let mut empty_area_xs: Vec<(usize, usize)> = Vec::new();
        for x in 0..width {
            let mut consecutive_empty_pixels = 0usize;
            let mut bottom_filled_pixels = 0usize;
            for y in next.1..p.0 {
                if out_pixels[y * out_stride + x] == 0 {
                    consecutive_empty_pixels += 1;
                } else {
                    consecutive_empty_pixels = 0;
                    if y > p.0.saturating_sub(3) {
                        bottom_filled_pixels += 1;
                    }
                }
            }
            let max_empty_pixels = consecutive_empty_pixels;
            if line_height - max_empty_pixels <= line_height / 15 && bottom_filled_pixels == 0 {
                consecutive_empty_cols += 1;
            } else if consecutive_empty_cols > 0 {
                empty_area_xs.push((x - consecutive_empty_cols, x));
                consecutive_empty_cols = 0;
            }
        }
        if consecutive_empty_cols > 0 {
            empty_area_xs.push((width - consecutive_empty_cols, width));
        }

        if empty_area_xs.len() > 30 {
            let mut found_left_padding = false;
            let mut rects: Vec<jobject> = Vec::new();
            for h_idx in 0..empty_area_xs.len() {
                let h = empty_area_xs[h_idx];
                if !found_left_padding && (h.1 - h.0) > width / 35 {
                    found_left_padding = true;
                } else if found_left_padding && (h.1 - h.0) > width / 30 {
                    if rects.len() >= 30 {
                        break;
                    } else {
                        rects.clear();
                    }
                }
                if h_idx + 1 < empty_area_xs.len() && found_left_padding {
                    let next_h = empty_area_xs[h_idx + 1];
                    let mut top = next.1;
                    let mut bottom = p.0;
                    for y in top..bottom {
                        let mut found = false;
                        for x in h.1..next_h.0 {
                            if out_pixels[y * out_stride + x] != 0 {
                                top = y;
                                found = true;
                                break;
                            }
                        }
                        if found {
                            break;
                        }
                    }
                    for y in ((top + 1)..=bottom).rev() {
                        let mut found = false;
                        for x in h.1..next_h.0 {
                            if out_pixels[y * out_stride + x] != 0 {
                                bottom = y;
                                found = true;
                                break;
                            }
                        }
                        if found {
                            break;
                        }
                    }
                    if bottom.saturating_sub(top) < line_height / 4 {
                        continue;
                    }
                    if rects.len() < 44 {
                        let args = [
                            jvalue { i: h.1 as jint },
                            jvalue { i: top as jint },
                            jvalue { i: next_h.0 as jint },
                            jvalue { i: bottom as jint },
                        ];
                        let rect = new_object_a(env, rect_class, rect_constructor, &args);
                        rects.push(rect);
                    }
                }
            }
            let line_array = new_object_array(env, rects.len() as jsize, rect_class, std::ptr::null_mut());
            for (i, &r) in rects.iter().enumerate() {
                set_object_array_element(env, line_array, i as jsize, r);
            }
            result.push(line_array);
            if (rects.len() >= 44 && result.len() == 2) || (rects.len() >= 30 && result.len() == 3)
            {
                break;
            }
        }
    }

    AndroidBitmap_unlockPixels(env, in_bmp);
    AndroidBitmap_unlockPixels(env, out_bmp);

    if result.is_empty() {
        return std::ptr::null_mut();
    }

    let elem_cls = get_object_class(env, result[0]);
    let result_array = new_object_array(env, result.len() as jsize, elem_cls, std::ptr::null_mut());
    let total = result.len();
    for (i, &arr) in result.iter().enumerate() {
        set_object_array_element(env, result_array, (total - i - 1) as jsize, arr);
    }
    result_array
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_MrzRecognizer_performRecognition(
    env: *mut JNIEnv,
    _clasz: jclass,
    bitmap: jobject,
    num_rows: jint,
    num_cols: jint,
    j_asset_manager: jobject,
) -> jstring {
    let assets = AAssetManager_fromJava(env, j_asset_manager);
    let dat_name = CStr::from_bytes_with_nul_unchecked(b"secureid_ocr_nn.dat\0");
    let nn_data = AAssetManager_open(assets, dat_name.as_ptr(), AASSET_MODE_STREAMING);
    if nn_data.is_null() {
        return std::ptr::null_mut();
    }

    let ann = genann_init(150, 1, 90, 37);
    if ann.is_null() {
        AAsset_close(nn_data);
        return std::ptr::null_mut();
    }
    AAsset_read(
        nn_data,
        (*ann).weight as *mut c_void,
        std::mem::size_of::<c_double>() * ((*ann).total_weights as usize),
    );
    AAsset_close(nn_data);

    let mut info = AndroidBitmapInfo::default();
    AndroidBitmap_getInfo(env, bitmap, &mut info);
    let mut pixels_raw: *mut c_void = std::ptr::null_mut();
    if AndroidBitmap_lockPixels(env, bitmap, &mut pixels_raw) != ANDROID_BITMAP_RESULT_SUCCESS
        || pixels_raw.is_null()
    {
        genann_free(ann);
        return std::ptr::null_mut();
    }

    let pixels = std::slice::from_raw_parts(
        pixels_raw as *const u8,
        (info.height as usize) * (info.stride as usize),
    );
    let stride = info.stride as usize;
    const ALPHABET: &[u8; 37] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZ1234567890<";
    let mut res = String::with_capacity((num_rows * (num_cols + 1)) as usize);
    let mut nn_input = [0.0f64; 150];

    for row in 0..num_rows {
        for col in 0..num_cols {
            let off_x = (col * 10) as usize;
            let off_y = (row * 15) as usize;
            for y in 0..15usize {
                for x in 0..10usize {
                    nn_input[y * 10 + x] = (pixels[(off_y + y) * stride + off_x + x] as f64) / 255.0;
                }
            }
            let nn_out = genann_run(ann, nn_input.as_ptr());
            let mut best_index = 0usize;
            for i in 0..37usize {
                if *nn_out.add(i) > *nn_out.add(best_index) {
                    best_index = i;
                }
            }
            res.push(ALPHABET[best_index] as char);
        }
        if row != num_rows - 1 {
            res.push('\n');
        }
    }

    AndroidBitmap_unlockPixels(env, bitmap);
    genann_free(ann);
    new_string_utf_str(env, &res)
}

#[cfg(all(not(test), not(feature = "standalone_so")))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_MrzRecognizer_setYuvBitmapPixels(
    env: *mut JNIEnv,
    _clasz: jclass,
    bitmap: jobject,
    jpixels: crate::jni_abi::jbyteArray,
) {
    let raw_pixels = get_byte_array_elements(env, jpixels);
    if raw_pixels.is_null() {
        return;
    }
    let pixels = raw_pixels as *const u8;

    let mut info = AndroidBitmapInfo::default();
    if AndroidBitmap_getInfo(env, bitmap, &mut info) == ANDROID_BITMAP_RESULT_SUCCESS
        && info.format == ANDROID_BITMAP_FORMAT_RGBA_8888
    {
        let mut bpixels: *mut c_void = std::ptr::null_mut();
        if AndroidBitmap_lockPixels(env, bitmap, &mut bpixels) == ANDROID_BITMAP_RESULT_SUCCESS
            && !bpixels.is_null()
        {
            let w = info.width as c_int;
            let h = info.height as c_int;
            nfgram_nv12_to_argb(
                pixels,
                w,
                pixels.add((info.width * info.height) as usize),
                w,
                bpixels as *mut u8,
                info.stride as c_int,
                w,
                h,
            );
            AndroidBitmap_unlockPixels(env, bitmap);
        }
    }

    release_byte_array_elements(env, jpixels, raw_pixels, JNI_ABORT);
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn hough_detects_horizontal_line() {
        let w = 64usize;
        let h = 64usize;
        let mut img = vec![0u8; w * h];
        for x in 0..w {
            img[20 * w + x] = 255;
        }
        let lines = detect_lines(w, h, &img, 30);
        assert!(!lines.is_empty(), "expected at least one Hough line");
        let has_horiz = lines.iter().any(|l| (l.theta - PI / 2.0).abs() < 0.15);
        assert!(has_horiz, "expected horizontal line near theta = pi/2");
    }

    #[test]
    fn otsu_binarize_separates_dark_and_bright() {
        let w = 8usize;
        let h = 8usize;
        let mut in_px = vec![0x00FA_FAFBu32; w * h];
        for x in 0..8 {
            in_px[x] = if x < 4 { 0x000A_0A0Au32 } else { 0x0028_2828u32 };
        }
        let mut out_px = vec![0u8; w * h];
        binarize_bitmap_part(&in_px, &mut out_px, w, h, w, w);
        assert_eq!(out_px[0], 255); // dark foreground -> 255
        assert_eq!(out_px[w * h - 1], 0); // bright background -> 0
    }
}
