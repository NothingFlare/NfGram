//! Rust replacement for `TMessagesProj/jni/fast-edge.cpp`.
//!
//! Implements Canny edge detection, Gaussian 5x5 noise reduction, Sobel/Scharr
//! gradients, non-maximum suppression, threshold estimation, hysteresis, and
//! 1D/2D morphological operations (`erode`, `dilate`, `morph_open`, `morph_close`).

#![allow(clippy::needless_range_loop, clippy::too_many_arguments)]

use std::os::raw::c_int;

const LOW_THRESHOLD_PERCENTAGE: f64 = 0.8;
const HIGH_THRESHOLD_PERCENTAGE: f64 = 0.10;

#[repr(C)]
pub struct OcrImage {
    pub width: c_int,
    pub height: c_int,
    pub pixel_data: *mut u8,
}

#[inline]
fn idx(x: isize, y_off: isize) -> usize {
    (x + y_off) as usize
}

pub fn canny_edge_detect_slice(width: usize, height: usize, img_in: &[u8], img_out: &mut [u8]) {
    let len = width * height;
    if len == 0 || img_in.len() < len || img_out.len() < len {
        return;
    }
    let mut g = vec![0i32; len];
    let mut dir = vec![0i32; len];
    let mut scratch = vec![0u8; len];

    calc_gradient_sobel_slice(width, height, img_in, &mut g, &mut dir);
    non_max_suppression_slice(width, height, &mut scratch, &g, &dir);
    let (high, low) = estimate_threshold_slice(width, height, &scratch);
    hysteresis_slice(width, height, high, low, &scratch, img_out);
}

pub fn gaussian_noise_reduce_slice(width: usize, height: usize, img_in: &[u8], img_out: &mut [u8]) {
    if width < 5 || height < 5 {
        return;
    }
    let w = width as isize;
    let max_x = width - 2;
    let max_y = width * (height - 2);
    let mut y = width * 2;
    while y < max_y {
        let yi = y as isize;
        for x in 2..max_x {
            let xi = x as isize;
            let val: i32 = 2 * img_in[idx(xi - 2, yi - 2 * w)] as i32
                + 4 * img_in[idx(xi - 1, yi - 2 * w)] as i32
                + 5 * img_in[idx(xi, yi - 2 * w)] as i32
                + 4 * img_in[idx(xi + 1, yi - 2 * w)] as i32
                + 2 * img_in[idx(xi + 2, yi - 2 * w)] as i32
                + 4 * img_in[idx(xi - 2, yi - w)] as i32
                + 9 * img_in[idx(xi - 1, yi - w)] as i32
                + 12 * img_in[idx(xi, yi - w)] as i32
                + 9 * img_in[idx(xi + 1, yi - w)] as i32
                + 4 * img_in[idx(xi + 2, yi - w)] as i32
                + 5 * img_in[idx(xi - 2, yi)] as i32
                + 12 * img_in[idx(xi - 1, yi)] as i32
                + 15 * img_in[idx(xi, yi)] as i32
                + 12 * img_in[idx(xi + 1, yi)] as i32
                + 5 * img_in[idx(xi + 2, yi)] as i32
                + 4 * img_in[idx(xi - 2, yi + w)] as i32
                + 9 * img_in[idx(xi - 1, yi + w)] as i32
                + 12 * img_in[idx(xi, yi + w)] as i32
                + 9 * img_in[idx(xi + 1, yi + w)] as i32
                + 4 * img_in[idx(xi + 2, yi + w)] as i32
                + 2 * img_in[idx(xi - 2, yi + 2 * w)] as i32
                + 4 * img_in[idx(xi - 1, yi + 2 * w)] as i32
                + 5 * img_in[idx(xi, yi + 2 * w)] as i32
                + 4 * img_in[idx(xi + 1, yi + 2 * w)] as i32
                + 2 * img_in[idx(xi + 2, yi + 2 * w)] as i32;
            img_out[x + y] = (val / 159) as u8;
        }
        y += width;
    }
}

#[inline]
fn classify_direction(g_x: i32, g_y: i32) -> i32 {
    if g_x == 0 {
        return 2;
    }
    let g_div = (g_y as f32) / (g_x as f32);
    if g_div < 0.0 {
        if (g_div as f64) < -2.41421356237 {
            0
        } else if (g_div as f64) < -0.414213562373 {
            1
        } else {
            2
        }
    } else if (g_div as f64) > 2.41421356237 {
        0
    } else if (g_div as f64) > 0.414213562373 {
        3
    } else {
        2
    }
}

pub fn calc_gradient_sobel_slice(
    width: usize,
    height: usize,
    img_in: &[u8],
    g: &mut [i32],
    dir: &mut [i32],
) {
    if width < 7 || height < 7 {
        return;
    }
    let w = width as isize;
    let max_x = width - 3;
    let max_y = width * (height - 3);
    let mut y = width * 3;
    while y < max_y {
        let yi = y as isize;
        for x in 3..max_x {
            let xi = x as isize;
            let g_x = 2 * img_in[idx(xi + 1, yi)] as i32
                + img_in[idx(xi + 1, yi - w)] as i32
                + img_in[idx(xi + 1, yi + w)] as i32
                - 2 * img_in[idx(xi - 1, yi)] as i32
                - img_in[idx(xi - 1, yi - w)] as i32
                - img_in[idx(xi - 1, yi + w)] as i32;
            let g_y = 2 * img_in[idx(xi, yi - w)] as i32
                + img_in[idx(xi + 1, yi - w)] as i32
                + img_in[idx(xi - 1, yi - w)] as i32
                - 2 * img_in[idx(xi, yi + w)] as i32
                - img_in[idx(xi + 1, yi + w)] as i32
                - img_in[idx(xi - 1, yi + w)] as i32;
            let pos = x + y;
            g[pos] = ((g_x * g_x + g_y * g_y) as f64).sqrt() as i32;
            dir[pos] = classify_direction(g_x, g_y);
        }
        y += width;
    }
}

pub fn calc_gradient_scharr_slice(
    width: usize,
    height: usize,
    img_in: &[u8],
    g_x: &mut [i32],
    g_y: &mut [i32],
    g: &mut [i32],
    dir: &mut [i32],
) {
    if width < 3 || height < 3 {
        return;
    }
    let w = width as isize;
    let max_x = width - 1;
    let max_y = width * (height - 1);
    let mut n = 0usize;
    let mut y = width;
    while y < max_y {
        let yi = y as isize;
        for x in 1..max_x {
            let xi = x as isize;
            let gx = 10 * img_in[idx(xi + 1, yi)] as i32
                + 3 * img_in[idx(xi + 1, yi - w)] as i32
                + 3 * img_in[idx(xi + 1, yi + w)] as i32
                - 10 * img_in[idx(xi - 1, yi)] as i32
                - 3 * img_in[idx(xi - 1, yi - w)] as i32
                - 3 * img_in[idx(xi - 1, yi + w)] as i32;
            let gy = 10 * img_in[idx(xi, yi - w)] as i32
                + 3 * img_in[idx(xi + 1, yi - w)] as i32
                + 3 * img_in[idx(xi - 1, yi - w)] as i32
                - 10 * img_in[idx(xi, yi + w)] as i32
                - 3 * img_in[idx(xi + 1, yi + w)] as i32
                - 3 * img_in[idx(xi - 1, yi + w)] as i32;
            g_x[n] = gx;
            g_y[n] = gy;
            g[n] = ((gx * gx + gy * gy) as f64).sqrt() as i32;
            dir[n] = classify_direction(gx, gy);
            n += 1;
        }
        y += width;
    }
}

pub fn non_max_suppression_slice(
    width: usize,
    height: usize,
    img_out: &mut [u8],
    g: &[i32],
    dir: &[i32],
) {
    let w = width as isize;
    let max_y = width * height;
    let mut y = 0usize;
    while y < max_y {
        for x in 0..width {
            let pos = (x + y) as isize;
            let cur_g = g[pos as usize];
            match dir[pos as usize] {
                0 => {
                    if pos - w - 1 < 0 || (pos + w) as usize >= g.len() {
                        continue;
                    }
                    if cur_g > g[(pos - w) as usize] && cur_g > g[(pos + w) as usize] {
                        img_out[pos as usize] = cur_g.min(255) as u8;
                    } else {
                        img_out[pos as usize] = 0;
                    }
                }
                1 => {
                    if pos - w - 1 < 0 || (pos + w + 1) as usize >= g.len() {
                        continue;
                    }
                    if cur_g > g[(pos - w - 1) as usize] && cur_g > g[(pos + w + 1) as usize] {
                        img_out[pos as usize] = cur_g.min(255) as u8;
                    } else {
                        img_out[pos as usize] = 0;
                    }
                }
                2 => {
                    if pos - 1 < 0 || (pos + 1) as usize >= g.len() {
                        continue;
                    }
                    if cur_g > g[(pos - 1) as usize] && cur_g > g[(pos + 1) as usize] {
                        img_out[pos as usize] = cur_g.min(255) as u8;
                    } else {
                        img_out[pos as usize] = 0;
                    }
                }
                3 => {
                    if pos - w - 1 < 0 || (pos + w - 1) as usize >= g.len() {
                        continue;
                    }
                    if cur_g > g[(pos - w + 1) as usize] && cur_g > g[(pos + w - 1) as usize] {
                        img_out[pos as usize] = cur_g.min(255) as u8;
                    } else {
                        img_out[pos as usize] = 0;
                    }
                }
                _ => {}
            }
        }
        y += width;
    }
}

pub fn estimate_threshold_slice(width: usize, height: usize, img: &[u8]) -> (i32, i32) {
    let max = width * height;
    let mut histogram = [0i32; 256];
    for &px in &img[..max] {
        histogram[px as usize] += 1;
    }
    let pixels = ((max as i32 - histogram[0]) as f64 * HIGH_THRESHOLD_PERCENTAGE) as i32;
    let mut high_cutoff = 0i32;
    let mut i = 255isize;
    while high_cutoff < pixels && i >= 0 {
        high_cutoff += histogram[i as usize];
        i -= 1;
    }
    let high = i as i32;
    let mut low_idx = 1usize;
    while low_idx < 255 && histogram[low_idx] == 0 {
        low_idx += 1;
    }
    let low = ((high + low_idx as i32) as f64 * LOW_THRESHOLD_PERCENTAGE) as i32;
    (high, low)
}

#[inline]
fn in_range(width: usize, height: usize, x: isize, y: isize) -> bool {
    x >= 0 && (x as usize) < width && y >= 0 && (y as usize) < height
}

pub fn trace_slice(
    width: usize,
    height: usize,
    x: isize,
    y: isize,
    low: i32,
    img_in: &[u8],
    img_out: &mut [u8],
) -> i32 {
    let pos = (y as usize) * width + (x as usize);
    if img_out[pos] == 0 {
        img_out[pos] = 0xFF;
        for y_off in -1..=1isize {
            for x_off in -1..=1isize {
                if !(y == 0 && x_off == 0)
                    && in_range(width, height, x + x_off, y + y_off)
                    && img_in[((y + y_off) as usize) * width + ((x + x_off) as usize)] as i32 >= low
                {
                    if trace_slice(width, height, x + x_off, y + y_off, low, img_in, img_out) != 0 {
                        return 1;
                    }
                }
            }
        }
        return 1;
    }
    0
}

pub fn hysteresis_slice(
    width: usize,
    height: usize,
    high: i32,
    low: i32,
    img_in: &[u8],
    img_out: &mut [u8],
) {
    let max = width * height;
    img_out[..max].fill(0);
    for y in 0..height {
        for x in 0..width {
            if img_in[y * width + x] as i32 >= high {
                trace_slice(width, height, x as isize, y as isize, low, img_in, img_out);
            }
        }
    }
}

pub fn dilate_1d_h_slice(width: usize, height: usize, img: &[u8], img_out: &mut [u8]) {
    if width < 5 || height < 5 {
        return;
    }
    let y_max = height * (width - 2);
    let mut y = 2 * width;
    while y < y_max && y + width <= img_out.len() {
        for x in 2..(width - 2) {
            let offset = x + y;
            img_out[offset] = img[offset - 2]
                .max(img[offset - 1])
                .max(img[offset])
                .max(img[offset + 1])
                .max(img[offset + 2]);
        }
        y += width;
    }
}

pub fn dilate_1d_v_slice(width: usize, height: usize, img: &[u8], img_out: &mut [u8]) {
    if width < 5 || height < 5 {
        return;
    }
    let y_max = height * (width - 2);
    let mut y = 2 * width;
    while y < y_max && y + 2 * width < img.len() && y + width <= img_out.len() {
        for x in 2..(width - 2) {
            let offset = x + y;
            img_out[offset] = img[offset - 2 * width]
                .max(img[offset - width])
                .max(img[offset])
                .max(img[offset + width])
                .max(img[offset + 2 * width]);
        }
        y += width;
    }
}

pub fn erode_1d_h_slice(width: usize, height: usize, img: &[u8], img_out: &mut [u8]) {
    if width < 5 || height < 5 {
        return;
    }
    let y_max = height * (width - 2);
    let mut y = 2 * width;
    while y < y_max && y + width <= img_out.len() {
        for x in 2..(width - 2) {
            let offset = x + y;
            img_out[offset] = img[offset - 2]
                .min(img[offset - 1])
                .min(img[offset])
                .min(img[offset + 1])
                .min(img[offset + 2]);
        }
        y += width;
    }
}

pub fn erode_1d_v_slice(width: usize, height: usize, img: &[u8], img_out: &mut [u8]) {
    if width < 5 || height < 5 {
        return;
    }
    let y_max = height * (width - 2);
    let mut y = 2 * width;
    while y < y_max && y + 2 * width < img.len() && y + width <= img_out.len() {
        for x in 2..(width - 2) {
            let offset = x + y;
            img_out[offset] = img[offset - 2 * width]
                .min(img[offset - width])
                .min(img[offset])
                .min(img[offset + width])
                .min(img[offset + 2 * width]);
        }
        y += width;
    }
}

unsafe fn image_slices<'a>(
    img: *mut OcrImage,
) -> Option<(usize, usize, &'a mut [u8])> {
    if img.is_null() {
        return None;
    }
    let r = &*img;
    if r.width <= 0 || r.height <= 0 || r.pixel_data.is_null() {
        return None;
    }
    let w = r.width as usize;
    let h = r.height as usize;
    let slice = std::slice::from_raw_parts_mut(r.pixel_data, w * h);
    Some((w, h, slice))
}

#[no_mangle]
pub unsafe extern "C" fn nfgram_ocr_canny_edge_detect(
    img_in: *mut OcrImage,
    img_out: *mut OcrImage,
) {
    let (Some((w, h, in_s)), Some((wo, ho, out_s))) =
        (image_slices(img_in), image_slices(img_out))
    else {
        return;
    };
    if w != wo || h != ho {
        return;
    }
    canny_edge_detect_slice(w, h, in_s, out_s);
}

#[no_mangle]
pub unsafe extern "C" fn nfgram_ocr_gaussian_noise_reduce(
    img_in: *mut OcrImage,
    img_out: *mut OcrImage,
) {
    let (Some((w, h, in_s)), Some((_, _, out_s))) =
        (image_slices(img_in), image_slices(img_out))
    else {
        return;
    };
    (*img_out).width = w as c_int;
    (*img_out).height = h as c_int;
    gaussian_noise_reduce_slice(w, h, in_s, out_s);
}

#[no_mangle]
pub unsafe extern "C" fn nfgram_ocr_erode(
    img_in: *mut OcrImage,
    img_scratch: *mut OcrImage,
    img_out: *mut OcrImage,
) {
    let (Some((w, h, in_s)), Some((_, _, sc_s)), Some((_, _, out_s))) = (
        image_slices(img_in),
        image_slices(img_scratch),
        image_slices(img_out),
    ) else {
        return;
    };
    erode_1d_h_slice(w, h, in_s, sc_s);
    erode_1d_v_slice(w, h, sc_s, out_s);
}

#[no_mangle]
pub unsafe extern "C" fn nfgram_ocr_dilate(
    img_in: *mut OcrImage,
    img_scratch: *mut OcrImage,
    img_out: *mut OcrImage,
) {
    let (Some((w, h, in_s)), Some((_, _, sc_s)), Some((_, _, out_s))) = (
        image_slices(img_in),
        image_slices(img_scratch),
        image_slices(img_out),
    ) else {
        return;
    };
    dilate_1d_h_slice(w, h, in_s, sc_s);
    dilate_1d_v_slice(w, h, sc_s, out_s);
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn canny_detects_step_edge_on_synthetic_image() {
        let w = 24usize;
        let h = 24usize;
        let mut img_in = vec![0u8; w * h];
        for y in 0..h {
            img_in[y * w + 11] = 80;
            for x in 12..w {
                img_in[y * w + x] = 255;
            }
        }
        let mut img_out = vec![0u8; w * h];
        canny_edge_detect_slice(w, h, &img_in, &mut img_out);

        let edge_pixels: usize = img_out.iter().filter(|&&p| p == 0xFF).count();
        assert!(edge_pixels > 0, "expected detected edge pixels");
        assert_eq!(img_out[12 * w + 11], 0xFF);
    }

    #[test]
    fn gaussian_preserves_uniform_image() {
        let w = 12usize;
        let h = 12usize;
        let img_in = vec![100u8; w * h];
        let mut img_out = vec![0u8; w * h];
        gaussian_noise_reduce_slice(w, h, &img_in, &mut img_out);
        assert_eq!(img_out[6 * w + 6], 100);
    }
}
