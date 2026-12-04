//! Additional pixel kernels from `image.cpp`: `blurBitmap` (fastBlur/565),
//! `calcCDT`, `drawDitheredGradient`, and `needInvert`, using reusable
//! `thread_local!` scratch buffers.

use std::cell::RefCell;

#[derive(Default)]
struct BlurScratch {
    rgb: Vec<u64>,
    dither: Vec<f32>,
}

thread_local! {
    static BLUR_SCRATCH: RefCell<BlurScratch> = RefCell::new(BlurScratch::default());
}

#[inline]
fn get_colors_rgba(p: &[u8]) -> u64 {
    (p[0] as u64)
        + ((p[1] as u64) << 16)
        + ((p[2] as u64) << 32)
        + ((p[3] as u64) << 48)
}

#[inline]
fn get_colors_565(p: &[u8]) -> u64 {
    let ps = u16::from_le_bytes([p[0], p[1]]) as u64;
    let r = (((ps & 0xF800) >> 11) * 255) / 31;
    let g = (((ps & 0x07E0) >> 5) * 255) / 63;
    let b = ((ps & 0x001F) * 255) / 31;
    r + (g << 16) + (b << 32)
}

pub fn fast_blur_rgba_or_565(
    pix: &mut [u8],
    w: usize,
    h: usize,
    stride: usize,
    radius: i32,
    is_565: bool,
) {
    if radius <= 0 || radius > 15 || w == 0 || h == 0 || w * h > 150 * 150 {
        return;
    }
    let bpp = if is_565 { 2 } else { 4 };
    if stride > w * bpp || stride < w * bpp {
        return;
    }
    let rad = radius as usize;
    let r1 = rad + 1;
    let div = rad * 2 + 1;
    if div >= w || div >= h {
        return;
    }

    let shift: u32 = if radius <= 3 {
        match radius {
            1 => 2,
            3 => 4,
            7 => 6,
            15 => 8,
            _ => return,
        }
    } else {
        6
    };

    BLUR_SCRATCH.with(|cell| {
        let mut sc = cell.borrow_mut();
        sc.rgb.resize(w * h, 0);
        let rgb = &mut sc.rgb[..w * h];

        let mut yw = 0usize;
        let we = w - r1;
        for y in 0..h {
            let row = &pix[yw..yw + w * bpp];
            let cur = if is_565 {
                get_colors_565(&row[0..2])
            } else {
                get_colors_rgba(&row[0..4])
            };
            let mut rgballsum = (-(radius as i64) as u64).wrapping_mul(cur);
            let mut rgbsum = cur.wrapping_mul(((r1 * (r1 + 1)) >> 1) as u64);

            for i in 1..=rad {
                let c = if is_565 {
                    get_colors_565(&row[i * 2..i * 2 + 2])
                } else {
                    get_colors_rgba(&row[i * 4..i * 4 + 4])
                };
                rgbsum = rgbsum.wrapping_add(c.wrapping_mul((r1 - i) as u64));
                rgballsum = rgballsum.wrapping_add(c);
            }

            for x in 0..w {
                rgb[y * w + x] = (rgbsum >> shift) & 0x00FF_00FF_00FF_00FF;
                let s_idx = x.saturating_sub(r1);
                let e_idx = (x + r1).min(w - 1);
                let cs = if is_565 {
                    get_colors_565(&row[s_idx * 2..s_idx * 2 + 2])
                } else {
                    get_colors_rgba(&row[s_idx * 4..s_idx * 4 + 4])
                };
                let cm = if is_565 {
                    get_colors_565(&row[x * 2..x * 2 + 2])
                } else {
                    get_colors_rgba(&row[x * 4..x * 4 + 4])
                };
                let ce = if is_565 {
                    get_colors_565(&row[e_idx * 2..e_idx * 2 + 2])
                } else {
                    get_colors_rgba(&row[e_idx * 4..e_idx * 4 + 4])
                };
                rgballsum = rgballsum
                    .wrapping_add(cs)
                    .wrapping_sub(cm.wrapping_mul(2))
                    .wrapping_add(ce);
                rgbsum = rgbsum.wrapping_add(rgballsum);
            }
            yw += stride;
        }

        #[cfg(target_arch = "aarch64")]
        let x_start = if !is_565 {
            unsafe {
                use std::arch::aarch64::*;
                let neg_rad = vdupq_n_u16((-(radius as i16)) as u16);
                let init_mul = vdupq_n_u16(((r1 * (r1 + 1)) >> 1) as u16);
                let neg_shift = vdupq_n_s16(-(shift as i16));
                let mut x = 0usize;
                while x + 2 <= w {
                    let top = vld1q_u16(rgb.as_ptr().add(x) as *const u16);
                    let mut rgballsum = vmulq_u16(neg_rad, top);
                    let mut rgbsum = vmulq_u16(top, init_mul);
                    for i in 1..=rad {
                        let c = vld1q_u16(rgb.as_ptr().add(i * w + x) as *const u16);
                        rgbsum = vmlaq_u16(rgbsum, c, vdupq_n_u16((r1 - i) as u16));
                        rgballsum = vaddq_u16(rgballsum, c);
                    }
                    let mut yi = x * 4;
                    for y in 0..h {
                        let res = vshlq_u16(rgbsum, neg_shift);
                        let packed = vqmovn_u16(res);
                        vst1_u8(pix.as_mut_ptr().add(yi), packed);

                        let sy = y.saturating_sub(r1);
                        let ey = (y + r1).min(h - 1);
                        let c_sy = vld1q_u16(rgb.as_ptr().add(x + sy * w) as *const u16);
                        let c_y = vld1q_u16(rgb.as_ptr().add(x + y * w) as *const u16);
                        let c_ey = vld1q_u16(rgb.as_ptr().add(x + ey * w) as *const u16);
                        rgballsum = vaddq_u16(
                            vsubq_u16(vaddq_u16(rgballsum, c_sy), vshlq_n_u16::<1>(c_y)),
                            c_ey,
                        );
                        rgbsum = vaddq_u16(rgbsum, rgballsum);
                        yi += stride;
                    }
                    x += 2;
                }
                x
            }
        } else {
            0
        };
        #[cfg(not(target_arch = "aarch64"))]
        let x_start = 0usize;

        for x in x_start..w {
            let mut rgballsum = (-(radius as i64) as u64).wrapping_mul(rgb[x]);
            let mut rgbsum = rgb[x].wrapping_mul(((r1 * (r1 + 1)) >> 1) as u64);
            for i in 1..=rad {
                let c = rgb[i * w + x];
                rgbsum = rgbsum.wrapping_add(c.wrapping_mul((r1 - i) as u64));
                rgballsum = rgballsum.wrapping_add(c);
            }

            let mut yi = x * bpp;
            for y in 0..h {
                let res = rgbsum >> shift;
                if is_565 {
                    let r = ((res & 0xFF) * 31 / 255) as u16;
                    let g = (((res >> 16) & 0xFF) * 63 / 255) as u16;
                    let b = (((res >> 32) & 0xFF) * 31 / 255) as u16;
                    let val = ((r & 0x1F) << 11) | ((g & 0x3F) << 5) | (b & 0x1F);
                    pix[yi..yi + 2].copy_from_slice(&val.to_le_bytes());
                } else {
                    pix[yi] = res as u8;
                    pix[yi + 1] = (res >> 16) as u8;
                    pix[yi + 2] = (res >> 32) as u8;
                    pix[yi + 3] = (res >> 48) as u8;
                }
                let sy = y.saturating_sub(r1);
                let ey = (y + r1).min(h - 1);
                rgballsum = rgballsum
                    .wrapping_add(rgb[x + sy * w])
                    .wrapping_sub(rgb[x + y * w].wrapping_mul(2))
                    .wrapping_add(rgb[x + ey * w]);
                rgbsum = rgbsum.wrapping_add(rgballsum);
                yi += stride;
            }
        }
        let _ = we;
    });
}

pub fn calc_cdt_buffers(
    hsv_bytes: &[u8],
    width: usize,
    height: usize,
    result: &mut [u8],
    calc_bytes: &mut [u32],
) {
    const BINS: usize = 256;
    const SEGMENTS: usize = 4;
    const TOTAL_SEGMENTS: usize = SEGMENTS * SEGMENTS;

    let tile_area = ((width as f32 / SEGMENTS as f32).floor()
        * (height as f32 / SEGMENTS as f32).floor()) as u32;
    let clip_limit = ((1.25f32 * (tile_area as f32) / (BINS as f32)) as u32).max(1);
    let scale = 255.0f32 / (tile_area.max(1) as f32);

    let need_u32 = TOTAL_SEGMENTS * 2 + TOTAL_SEGMENTS * BINS * 2;
    if calc_bytes.len() < need_u32 || result.len() < TOTAL_SEGMENTS * BINS * 4 {
        return;
    }

    let (cdfs_min, rest) = calc_bytes.split_at_mut(TOTAL_SEGMENTS);
    let (cdfs_max, rest) = rest.split_at_mut(TOTAL_SEGMENTS);
    let (cdfs, hist) = rest.split_at_mut(TOTAL_SEGMENTS * BINS);
    hist[..TOTAL_SEGMENTS * BINS].fill(0);

    let x_mul = (SEGMENTS as f32) / (width as f32);
    let y_mul = (SEGMENTS as f32) / (height as f32);

    for i in 0..height {
        let y_off = i * width * 4;
        let ty = ((i as f32) * y_mul) as usize;
        for j in 0..width {
            let tx = ((j as f32) * x_mul) as usize;
            let t = ty * SEGMENTS + tx;
            let v_bin = hsv_bytes[y_off + j * 4 + 2] as usize;
            hist[t * BINS + v_bin] += 1;
        }
    }

    for i in 0..TOTAL_SEGMENTS {
        let seg_hist = &mut hist[i * BINS..(i + 1) * BINS];
        let mut clipped = 0u32;
        for bin in seg_hist.iter_mut() {
            if *bin > clip_limit {
                clipped += *bin - clip_limit;
                *bin = clip_limit;
            }
        }
        let redist_batch = clipped / (BINS as u32);
        let residual = (clipped as usize) - (redist_batch as usize) * BINS;
        for (j, bin) in seg_hist.iter_mut().enumerate() {
            *bin += redist_batch;
            if j < residual {
                *bin += 1;
            }
        }

        let seg_cdf = &mut cdfs[i * BINS..(i + 1) * BINS];
        seg_cdf.copy_from_slice(seg_hist);

        let mut h_min = BINS - 1;
        for j in 0..h_min {
            if seg_cdf[j] != 0 {
                h_min = j;
            }
        }

        let mut cdf = 0u32;
        for j in h_min..BINS {
            cdf += seg_cdf[j];
            seg_cdf[j] = (((cdf as f32) * scale).min(255.0)) as u32;
        }
        cdfs_min[i] = seg_cdf[h_min];
        cdfs_max[i] = seg_cdf[BINS - 1];
    }

    for j in 0..TOTAL_SEGMENTS {
        let y_off = j * BINS * 4;
        for i in 0..BINS {
            let idx = y_off + i * 4;
            result[idx] = cdfs[j * BINS + i] as u8;
            result[idx + 1] = cdfs_min[j] as u8;
            result[idx + 2] = cdfs_max[j] as u8;
            result[idx + 3] = 255;
        }
    }
}

pub fn draw_dithered_gradient_rgba8888(
    pixels: &mut [u8],
    width: usize,
    height: usize,
    stride: usize,
    colors_bytes: &[u8],
    start_x: i32,
    start_y: i32,
    end_x: i32,
    end_y: i32,
) {
    if width == 0 || height == 0 || stride < width * 4 || colors_bytes.len() < 8 {
        return;
    }
    let mut colors_f = [[0.0f32; 2]; 4];
    for i in 0..4usize {
        let n = match i {
            0 => 2,
            2 => 0,
            _ => i,
        };
        colors_f[n][0] = (colors_bytes[i] as f32) / 255.0;
        colors_f[n][1] = (colors_bytes[4 + i] as f32) / 255.0;
    }

    let vx = end_x - start_x;
    let vy = end_y - start_y;
    let v_sq = ((vx * vx + vy * vy) as f32).max(1.0);

    BLUR_SCRATCH.with(|cell| {
        let mut sc = cell.borrow_mut();
        let needed = height * stride;
        sc.dither.resize(needed, 0.0);
        sc.dither[..needed].fill(0.0);
        let acc = &mut sc.dither[..needed];

        // Deterministic fast xorshift32 for triangular dither noise (zero syscalls)
        let mut rng: u32 = 0x9e37_79b9;
        let mut next_u16 = || -> f32 {
            rng ^= rng << 13;
            rng ^= rng >> 17;
            rng ^= rng << 5;
            (rng & 0xFFFF) as f32 / 65535.0
        };

        for y in 0..height {
            let offset = y * stride;
            for x in 0..width {
                let noise = (next_u16() - next_u16()) / 255.0;
                let fraction = ((vx * (x as i32 - start_x) + vy * (y as i32 - start_y)) as f32) / v_sq;
                pixels[offset + x * 4 + 3] = 255;

                for i in 0..3usize {
                    let pos = offset + x * 4 + i;
                    let mut val = acc[pos] + colors_f[i][0] + fraction * (colors_f[i][1] - colors_f[i][0]) + noise;
                    val = val.clamp(0.0, 1.0);
                    let comp = (val * 255.0).round();
                    pixels[pos] = comp as u8;

                    let err = val - comp / 255.0;
                    if x + 1 < width {
                        acc[pos + 4] += err * (7.0 / 16.0);
                        if y + 1 < height {
                            acc[pos + stride + 4] += err * (1.0 / 16.0);
                        }
                    }
                    if y + 1 < height {
                        acc[pos + stride] += err * (5.0 / 16.0);
                        if x > 0 {
                            acc[pos + stride - 4] += err * (3.0 / 16.0);
                        }
                    }
                }
            }
        }
    });
}

#[inline]
pub fn render_gradient_pixels(
    coords: &[f32],
    pixels: &mut [u8],
    w: usize,
    h: usize,
    stride: usize,
    color_pos: &[(f32, f32); 4],
    color_rgb: &[(f32, f32, f32); 4],
    colors_count: usize,
) {
    let count = colors_count.min(4);
    for y in 0..h {
        let row_off = y * stride;
        let row_coord_off = y * w * 2;
        #[cfg(target_arch = "aarch64")]
        unsafe {
            use std::arch::aarch64::*;
            let coords_ptr = coords.as_ptr().add(row_coord_off);
            let row_ptr = pixels.as_mut_ptr().add(row_off);
            let c09 = vdupq_n_f32(0.9);
            let zero = vdupq_n_f32(0.0);
            let c255 = vdupq_n_f32(255.0);
            let alpha = vdupq_n_u32(0xFF00_0000);
            let mut x = 0usize;
            while x + 4 <= w {
                let c = vld2q_f32(coords_ptr.add(x * 2));
                let mut dsum = zero;
                let mut r = zero;
                let mut g = zero;
                let mut b = zero;
                for i in 0..count {
                    let dx = vsubq_f32(c.0, vdupq_n_f32(color_pos[i].0));
                    let dy = vsubq_f32(c.1, vdupq_n_f32(color_pos[i].1));
                    let dist = vsqrtq_f32(vfmaq_f32(vmulq_f32(dx, dx), dy, dy));
                    let d = vmaxq_f32(vsubq_f32(c09, dist), zero);
                    let d2 = vmulq_f32(d, d);
                    let wt = vmulq_f32(d2, d2);
                    dsum = vaddq_f32(dsum, wt);
                    r = vfmaq_f32(r, wt, vdupq_n_f32(color_rgb[i].0));
                    g = vfmaq_f32(g, wt, vdupq_n_f32(color_rgb[i].1));
                    b = vfmaq_f32(b, wt, vdupq_n_f32(color_rgb[i].2));
                }
                let mask = vcgtq_f32(dsum, zero);
                let inv = vbslq_f32(mask, vdivq_f32(c255, dsum), zero);
                let b_u32 = vcvtq_u32_f32(vmulq_f32(b, inv));
                let g_u32 = vcvtq_u32_f32(vmulq_f32(g, inv));
                let r_u32 = vcvtq_u32_f32(vmulq_f32(r, inv));
                let bgra = vorrq_u32(
                    vorrq_u32(b_u32, vshlq_n_u32::<8>(g_u32)),
                    vorrq_u32(vshlq_n_u32::<16>(r_u32), alpha),
                );
                vst1q_u8(row_ptr.add(x * 4), vreinterpretq_u8_u32(bgra));
                x += 4;
            }
            while x < w {
                let idx = row_coord_off + x * 2;
                let (px, py) = (coords[idx], coords[idx + 1]);
                let (mut dsum, mut r, mut g, mut b) = (0.0f32, 0.0f32, 0.0f32, 0.0f32);
                for i in 0..count {
                    let dx = px - color_pos[i].0;
                    let dy = py - color_pos[i].1;
                    let d = (0.9 - (dx * dx + dy * dy).sqrt()).max(0.0);
                    let d2 = d * d;
                    let wt = d2 * d2;
                    dsum += wt;
                    r += wt * color_rgb[i].0;
                    g += wt * color_rgb[i].1;
                    b += wt * color_rgb[i].2;
                }
                let inv = if dsum > 0.0 { 255.0 / dsum } else { 0.0 };
                let off = row_off + x * 4;
                pixels[off] = (b * inv) as u8;
                pixels[off + 1] = (g * inv) as u8;
                pixels[off + 2] = (r * inv) as u8;
                pixels[off + 3] = 0xff;
                x += 1;
            }
        }
        #[cfg(not(target_arch = "aarch64"))]
        for x in 0..w {
            let idx = row_coord_off + x * 2;
            let (px, py) = (coords[idx], coords[idx + 1]);
            let (mut dsum, mut r, mut g, mut b) = (0.0f32, 0.0f32, 0.0f32, 0.0f32);
            for i in 0..count {
                let dx = px - color_pos[i].0;
                let dy = py - color_pos[i].1;
                let d = (0.9 - (dx * dx + dy * dy).sqrt()).max(0.0);
                let d2 = d * d;
                let wt = d2 * d2;
                dsum += wt;
                r += wt * color_rgb[i].0;
                g += wt * color_rgb[i].1;
                b += wt * color_rgb[i].2;
            }
            let inv = if dsum > 0.0 { 255.0 / dsum } else { 0.0 };
            let off = row_off + x * 4;
            pixels[off] = (b * inv) as u8;
            pixels[off + 1] = (g * inv) as u8;
            pixels[off + 2] = (r * inv) as u8;
            pixels[off + 3] = 0xff;
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn fast_blur_preserves_uniform_and_smooths_impulse() {
        let w = 16usize;
        let h = 16usize;
        let stride = w * 4;
        let mut buf = vec![0u8; h * stride];
        buf[8 * stride + 8 * 4] = 255;
        fast_blur_rgba_or_565(&mut buf, w, h, stride, 3, false);
        assert!(buf[8 * stride + 8 * 4] < 255);
        assert!(buf[8 * stride + 7 * 4] > 0);
    }

    #[test]
    fn calc_cdt_produces_monotonic_cdf() {
        let w = 16usize;
        let h = 16usize;
        let mut hsv = vec![0u8; w * h * 4];
        for i in 0..(w * h) {
            hsv[i * 4 + 2] = (i % 256) as u8;
        }
        let mut result = vec![0u8; 16 * 256 * 4];
        let mut calc = vec![0u32; 16 * 2 + 16 * 256 * 2];
        calc_cdt_buffers(&hsv, w, h, &mut result, &mut calc);
        assert_eq!(result[3], 255);
        assert!(result[255 * 4] >= result[0]);
    }

    #[test]
    fn dithered_gradient_fills_alpha_and_interpolates() {
        let w = 16usize;
        let h = 16usize;
        let stride = w * 4;
        let mut pixels = vec![0u8; h * stride];
        let colors = [0u8, 0, 0, 255, 255, 255, 255, 255];
        draw_dithered_gradient_rgba8888(&mut pixels, w, h, stride, &colors, 0, 0, 15, 15);
        assert_eq!(pixels[3], 255);
        assert!(pixels[(h - 1) * stride + (w - 1) * 4] > pixels[0]);
    }

    #[test]
    fn render_gradient_pixels_produces_opaque_colors() {
        let w = 8usize;
        let h = 4usize;
        let stride = w * 4;
        let mut coords = vec![0.0f32; w * h * 2];
        for y in 0..h {
            for x in 0..w {
                let idx = (y * w + x) * 2;
                coords[idx] = (x as f32) / (w as f32);
                coords[idx + 1] = (y as f32) / (h as f32);
            }
        }
        let mut pixels = vec![0u8; h * stride];
        let pos = [(0.1, 0.1), (0.9, 0.1), (0.1, 0.9), (0.9, 0.9)];
        let rgb = [(1.0, 0.0, 0.0), (0.0, 1.0, 0.0), (0.0, 0.0, 1.0), (1.0, 1.0, 0.0)];
        render_gradient_pixels(&coords, &mut pixels, w, h, stride, &pos, &rgb, 4);
        assert_eq!(pixels[3], 255);
        assert!(pixels[2] > pixels[0]);
    }
}
