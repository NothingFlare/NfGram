//! Pure-Rust BT.601 YUV <-> ARGB conversions matching `libyuv` (`video.c` & `secureid_ocr.cpp`).

#![allow(non_upper_case_globals)]

pub const COLOR_FormatYUV420SemiPlanar: i32 = 21;
pub const COLOR_FormatYUV420PackedSemiPlanar: i32 = 39;
pub const COLOR_TI_FormatYUV420PackedSemiPlanar: i32 = 0x7f00_0100;

#[inline]
pub fn is_semi_planar_yuv(color_format: i32) -> bool {
    matches!(
        color_format,
        COLOR_FormatYUV420SemiPlanar
            | COLOR_FormatYUV420PackedSemiPlanar
            | COLOR_TI_FormatYUV420PackedSemiPlanar
    )
}

#[inline]
fn rgb_to_y(r: i32, g: i32, b: i32) -> u8 {
    (((66 * r + 129 * g + 25 * b + 128) >> 8) + 16).clamp(0, 255) as u8
}

#[inline]
fn rgb_to_uv(r: i32, g: i32, b: i32) -> (u8, u8) {
    let u = (((-38 * r - 74 * g + 112 * b + 128) >> 8) + 128).clamp(0, 255) as u8;
    let v = (((112 * r - 94 * g - 18 * b + 128) >> 8) + 128).clamp(0, 255) as u8;
    (u, v)
}

#[cfg(target_arch = "aarch64")]
#[inline]
unsafe fn argb_to_y_row_neon(row: &[u8], y_row: &mut [u8], width: usize) {
    use std::arch::aarch64::*;
    let mut x = 0usize;
    let src = row.as_ptr();
    let dst = y_row.as_mut_ptr();
    let c16 = vdupq_n_u16(16);
    let c128 = vdupq_n_u16(128);
    while x + 8 <= width {
        let bgra = vld4_u8(src.add(x * 4));
        let b16 = vmovl_u8(bgra.0);
        let g16 = vmovl_u8(bgra.1);
        let r16 = vmovl_u8(bgra.2);

        let mut acc = vmlaq_n_u16(c128, r16, 66);
        acc = vmlaq_n_u16(acc, g16, 129);
        acc = vmlaq_n_u16(acc, b16, 25);
        let y16 = vaddq_u16(vshrq_n_u16::<8>(acc), c16);
        vst1_u8(dst.add(x), vqmovn_u16(y16));
        x += 8;
    }
    while x < width {
        let p = x * 4;
        y_row[x] = rgb_to_y(row[p + 2] as i32, row[p + 1] as i32, row[p] as i32);
        x += 1;
    }
}

#[cfg(target_arch = "aarch64")]
#[inline]
unsafe fn argb_to_uv_i420_row_neon(row: &[u8], u_row: &mut [u8], v_row: &mut [u8], width: usize) {
    use std::arch::aarch64::*;
    let mut x = 0usize;
    let src = row.as_ptr();
    let u_dst = u_row.as_mut_ptr();
    let v_dst = v_row.as_mut_ptr();
    let c128 = vdupq_n_s16(128);
    while x + 16 <= width {
        let bgra = vld4q_u8(src.add(x * 4));
        let b_even = vuzp1_u8(vget_low_u8(bgra.0), vget_high_u8(bgra.0));
        let g_even = vuzp1_u8(vget_low_u8(bgra.1), vget_high_u8(bgra.1));
        let r_even = vuzp1_u8(vget_low_u8(bgra.2), vget_high_u8(bgra.2));

        let b16 = vreinterpretq_s16_u16(vmovl_u8(b_even));
        let g16 = vreinterpretq_s16_u16(vmovl_u8(g_even));
        let r16 = vreinterpretq_s16_u16(vmovl_u8(r_even));

        let mut u16 = vmlaq_n_s16(c128, b16, 112);
        u16 = vmlaq_n_s16(u16, r16, -38);
        u16 = vmlaq_n_s16(u16, g16, -74);
        let u_out = vqmovun_s16(vaddq_s16(vshrq_n_s16::<8>(u16), c128));

        let mut v16 = vmlaq_n_s16(c128, r16, 112);
        v16 = vmlaq_n_s16(v16, g16, -94);
        v16 = vmlaq_n_s16(v16, b16, -18);
        let v_out = vqmovun_s16(vaddq_s16(vshrq_n_s16::<8>(v16), c128));

        vst1_u8(u_dst.add(x / 2), u_out);
        vst1_u8(v_dst.add(x / 2), v_out);
        x += 16;
    }
    while x < width {
        let p = x * 4;
        let (u, v) = rgb_to_uv(row[p + 2] as i32, row[p + 1] as i32, row[p] as i32);
        u_row[x / 2] = u;
        v_row[x / 2] = v;
        x += 2;
    }
}

#[cfg(target_arch = "aarch64")]
#[inline]
unsafe fn argb_to_uv_semi_row_neon(row: &[u8], uv_row: &mut [u8], width: usize, is_nv12: bool) {
    use std::arch::aarch64::*;
    let mut x = 0usize;
    let src = row.as_ptr();
    let uv_dst = uv_row.as_mut_ptr();
    let c128 = vdupq_n_s16(128);
    while x + 16 <= width {
        let bgra = vld4q_u8(src.add(x * 4));
        let b_even = vuzp1_u8(vget_low_u8(bgra.0), vget_high_u8(bgra.0));
        let g_even = vuzp1_u8(vget_low_u8(bgra.1), vget_high_u8(bgra.1));
        let r_even = vuzp1_u8(vget_low_u8(bgra.2), vget_high_u8(bgra.2));

        let b16 = vreinterpretq_s16_u16(vmovl_u8(b_even));
        let g16 = vreinterpretq_s16_u16(vmovl_u8(g_even));
        let r16 = vreinterpretq_s16_u16(vmovl_u8(r_even));

        let mut u16 = vmlaq_n_s16(c128, b16, 112);
        u16 = vmlaq_n_s16(u16, r16, -38);
        u16 = vmlaq_n_s16(u16, g16, -74);
        let u_out = vqmovun_s16(vaddq_s16(vshrq_n_s16::<8>(u16), c128));

        let mut v16 = vmlaq_n_s16(c128, r16, 112);
        v16 = vmlaq_n_s16(v16, g16, -94);
        v16 = vmlaq_n_s16(v16, b16, -18);
        let v_out = vqmovun_s16(vaddq_s16(vshrq_n_s16::<8>(v16), c128));

        let pair = if is_nv12 {
            uint8x8x2_t(u_out, v_out)
        } else {
            uint8x8x2_t(v_out, u_out)
        };
        vst2_u8(uv_dst.add(x), pair);
        x += 16;
    }
    while x < width {
        let p = x * 4;
        let (u, v) = rgb_to_uv(row[p + 2] as i32, row[p + 1] as i32, row[p] as i32);
        let idx = (x / 2) * 2;
        if is_nv12 {
            uv_row[idx] = u;
            uv_row[idx + 1] = v;
        } else {
            uv_row[idx] = v;
            uv_row[idx + 1] = u;
        }
        x += 2;
    }
}

#[cfg(target_arch = "aarch64")]
#[inline]
unsafe fn nv12_to_argb_row_neon(y_row: &[u8], uv_row: &[u8], dst_row: &mut [u8], width: usize) {
    use std::arch::aarch64::*;
    let mut x = 0usize;
    let y_ptr = y_row.as_ptr();
    let uv_ptr = uv_row.as_ptr();
    let dst_ptr = dst_row.as_mut_ptr();
    let c16 = vdupq_n_s16(16);
    let c128 = vdupq_n_s16(128);
    let c128_32 = vdupq_n_s32(128);
    let alpha = vdup_n_u8(255);

    // Load 4 UV pairs via vld1_u8 (8 bytes: u0,v0,u1,v1,u2,v2,u3,v3) and duplicate each pair!
    while x + 8 <= width {
        let y8 = vld1_u8(y_ptr.add(x));
        let uv_raw = vld1_u8(uv_ptr.add(x)); // 8 bytes: u0 v0 u1 v1 u2 v2 u3 v3
        let uz = vuzp1_u8(uv_raw, uv_raw); // u0 u1 u2 u3 u0 u1 u2 u3
        let vz = vuzp2_u8(uv_raw, uv_raw); // v0 v1 v2 v3 v0 v1 v2 v3
        let u_dup = vzip1_u8(uz, uz); // u0 u0 u1 u1 u2 u2 u3 u3
        let v_dup = vzip1_u8(vz, vz); // v0 v0 v1 v1 v2 v2 v3 v3

        let y16 = vsubq_s16(vreinterpretq_s16_u16(vmovl_u8(y8)), c16);
        let u16 = vsubq_s16(vreinterpretq_s16_u16(vmovl_u8(u_dup)), c128);
        let v16 = vsubq_s16(vreinterpretq_s16_u16(vmovl_u8(v_dup)), c128);

        let y_lo = vmovl_s16(vget_low_s16(y16));
        let y_hi = vmovl_high_s16(y16);
        let u_lo = vmovl_s16(vget_low_s16(u16));
        let u_hi = vmovl_high_s16(u16);
        let v_lo = vmovl_s16(vget_low_s16(v16));
        let v_hi = vmovl_high_s16(v16);

        let c_lo = vmlaq_n_s32(c128_32, y_lo, 298);
        let c_hi = vmlaq_n_s32(c128_32, y_hi, 298);

        let r_lo = vshrq_n_s32::<8>(vmlaq_n_s32(c_lo, v_lo, 409));
        let r_hi = vshrq_n_s32::<8>(vmlaq_n_s32(c_hi, v_hi, 409));
        let g_lo = vshrq_n_s32::<8>(vmlaq_n_s32(vmlaq_n_s32(c_lo, u_lo, -100), v_lo, -208));
        let g_hi = vshrq_n_s32::<8>(vmlaq_n_s32(vmlaq_n_s32(c_hi, u_hi, -100), v_hi, -208));
        let b_lo = vshrq_n_s32::<8>(vmlaq_n_s32(c_lo, u_lo, 516));
        let b_hi = vshrq_n_s32::<8>(vmlaq_n_s32(c_hi, u_hi, 516));

        let r8 = vqmovn_u16(vcombine_u16(vqmovun_s32(r_lo), vqmovun_s32(r_hi)));
        let g8 = vqmovn_u16(vcombine_u16(vqmovun_s32(g_lo), vqmovun_s32(g_hi)));
        let b8 = vqmovn_u16(vcombine_u16(vqmovun_s32(b_lo), vqmovun_s32(b_hi)));

        vst4_u8(dst_ptr.add(x * 4), uint8x8x4_t(b8, g8, r8, alpha));
        x += 8;
    }
    while x < width {
        let y_val = (y_row[x] as i32) - 16;
        let uv_idx = (x / 2) * 2;
        let u = (uv_row[uv_idx] as i32) - 128;
        let v = (uv_row[uv_idx + 1] as i32) - 128;

        let c = 298 * y_val;
        let r = ((c + 409 * v + 128) >> 8).clamp(0, 255) as u8;
        let g = ((c - 100 * u - 208 * v + 128) >> 8).clamp(0, 255) as u8;
        let b = ((c + 516 * u + 128) >> 8).clamp(0, 255) as u8;

        let p = x * 4;
        dst_row[p] = b;
        dst_row[p + 1] = g;
        dst_row[p + 2] = r;
        dst_row[p + 3] = 255;
        x += 1;
    }
}

pub fn argb_to_i420(
    src_argb: &[u8],
    src_stride: usize,
    dst_y: &mut [u8],
    dst_u: &mut [u8],
    dst_v: &mut [u8],
    width: usize,
    height: usize,
) {
    let half_w = (width + 1) / 2;
    for y in 0..height {
        let row = &src_argb[y * src_stride..y * src_stride + width * 4];
        let y_row = &mut dst_y[y * width..(y + 1) * width];
        #[cfg(target_arch = "aarch64")]
        unsafe {
            argb_to_y_row_neon(row, y_row, width);
        }
        #[cfg(not(target_arch = "aarch64"))]
        for x in 0..width {
            let p = x * 4;
            // libyuv ARGB little-endian memory order: [B, G, R, A]
            let (b, g, r) = (row[p] as i32, row[p + 1] as i32, row[p + 2] as i32);
            y_row[x] = rgb_to_y(r, g, b);
        }
        if (y & 1) == 0 {
            let uv_y = y / 2;
            let u_row = &mut dst_u[uv_y * half_w..(uv_y + 1) * half_w];
            let v_row = &mut dst_v[uv_y * half_w..(uv_y + 1) * half_w];
            #[cfg(target_arch = "aarch64")]
            unsafe {
                argb_to_uv_i420_row_neon(row, u_row, v_row, width);
            }
            #[cfg(not(target_arch = "aarch64"))]
            for x in (0..width).step_by(2) {
                let p = x * 4;
                let (b, g, r) = (row[p] as i32, row[p + 1] as i32, row[p + 2] as i32);
                let (u, v) = rgb_to_uv(r, g, b);
                u_row[x / 2] = u;
                v_row[x / 2] = v;
            }
        }
    }
}

pub fn argb_to_semi_planar(
    src_argb: &[u8],
    src_stride: usize,
    dst_y: &mut [u8],
    dst_uv: &mut [u8],
    width: usize,
    height: usize,
    is_nv12: bool,
) {
    let half_w = (width + 1) / 2;
    let uv_stride = half_w * 2;
    for y in 0..height {
        let row = &src_argb[y * src_stride..y * src_stride + width * 4];
        let y_row = &mut dst_y[y * width..(y + 1) * width];
        #[cfg(target_arch = "aarch64")]
        unsafe {
            argb_to_y_row_neon(row, y_row, width);
        }
        #[cfg(not(target_arch = "aarch64"))]
        for x in 0..width {
            let p = x * 4;
            let (b, g, r) = (row[p] as i32, row[p + 1] as i32, row[p + 2] as i32);
            y_row[x] = rgb_to_y(r, g, b);
        }
        if (y & 1) == 0 {
            let uv_y = y / 2;
            let uv_row = &mut dst_uv[uv_y * uv_stride..(uv_y + 1) * uv_stride];
            #[cfg(target_arch = "aarch64")]
            unsafe {
                argb_to_uv_semi_row_neon(row, uv_row, width, is_nv12);
            }
            #[cfg(not(target_arch = "aarch64"))]
            for x in (0..width).step_by(2) {
                let p = x * 4;
                let (b, g, r) = (row[p] as i32, row[p + 1] as i32, row[p + 2] as i32);
                let (u, v) = rgb_to_uv(r, g, b);
                let idx = (x / 2) * 2;
                if is_nv12 {
                    uv_row[idx] = u;
                    uv_row[idx + 1] = v;
                } else {
                    uv_row[idx] = v;
                    uv_row[idx + 1] = u;
                }
            }
        }
    }
}

pub fn nv12_to_argb(
    src_y: &[u8],
    src_stride_y: usize,
    src_uv: &[u8],
    src_stride_uv: usize,
    dst_argb: &mut [u8],
    dst_stride_argb: usize,
    width: usize,
    height: usize,
) {
    for y in 0..height {
        let y_row = &src_y[y * src_stride_y..];
        let uv_row = &src_uv[(y / 2) * src_stride_uv..];
        let dst_row = &mut dst_argb[y * dst_stride_argb..];
        #[cfg(target_arch = "aarch64")]
        unsafe {
            nv12_to_argb_row_neon(y_row, uv_row, dst_row, width);
        }
        #[cfg(not(target_arch = "aarch64"))]
        for x in 0..width {
            let y_val = (y_row[x] as i32) - 16;
            let uv_idx = (x / 2) * 2;
            let u = (uv_row[uv_idx] as i32) - 128;
            let v = (uv_row[uv_idx + 1] as i32) - 128;

            let c = 298 * y_val;
            let r = ((c + 409 * v + 128) >> 8).clamp(0, 255) as u8;
            let g = ((c - 100 * u - 208 * v + 128) >> 8).clamp(0, 255) as u8;
            let b = ((c + 516 * u + 128) >> 8).clamp(0, 255) as u8;

            let p = x * 4;
            dst_row[p] = b;
            dst_row[p + 1] = g;
            dst_row[p + 2] = r;
            dst_row[p + 3] = 255;
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn argb_nv12_roundtrip_preserves_brightness() {
        let w = 4usize;
        let h = 4usize;
        // White ARGB pixels
        let src = vec![255u8; w * h * 4];
        let mut y_plane = vec![0u8; w * h];
        let mut uv_plane = vec![0u8; w * h / 2];
        argb_to_semi_planar(&src, w * 4, &mut y_plane, &mut uv_plane, w, h, true);
        assert_eq!(y_plane[0], 235); // BT.601 studio white Y=235

        let mut dst = vec![0u8; w * h * 4];
        nv12_to_argb(&y_plane, w, &uv_plane, w, &mut dst, w * 4, w, h);
        assert!(dst[0] >= 253 && dst[1] >= 253 && dst[2] >= 253 && dst[3] == 255);
    }

    #[test]
    fn argb_to_i420_writes_planar_chroma() {
        let w = 4usize;
        let h = 4usize;
        let src = vec![0u8; w * h * 4];
        let mut y = vec![0u8; w * h];
        let mut u = vec![0u8; 4];
        let mut v = vec![0u8; 4];
        argb_to_i420(&src, w * 4, &mut y, &mut u, &mut v, w, h);
        assert_eq!(y[0], 16);
        assert_eq!(u[0], 128);
        assert_eq!(v[0], 128);
    }
}
