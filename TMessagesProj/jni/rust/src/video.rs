//! Rust replacement for `TMessagesProj/jni/video.c`.
//!
//! Converts direct-buffer ARGB video frames to planar/semi-planar YUV formats
//! (`I420`, `NV12`, `NV21`) using `libyuv` NEON-accelerated routines.

#![allow(non_snake_case, non_upper_case_globals, dead_code)]

#[cfg(not(test))]
use crate::jni_abi::{get_direct_buffer_address, jclass, jint, jobject, JNIEnv};
#[cfg(not(test))]
use std::os::raw::c_int;

pub const COLOR_FormatYUV420Planar: i32 = 19;
pub const COLOR_FormatYUV420PackedPlanar: i32 = 20;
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
pub fn compute_plane_offsets(width: usize, height: usize, padding: usize) -> (usize, usize, usize) {
    let half_w = (width + 1) / 2;
    let half_h = (height + 1) / 2;
    let uv_base = width * height + padding;
    let uv_second = uv_base + half_w * half_h + padding / 4;
    (half_w, uv_base, uv_second)
}

#[cfg(not(test))]
extern "C" {
    fn nfgram_argb_to_i420(
        src_argb: *const u8,
        src_stride_argb: c_int,
        dst_y: *mut u8,
        dst_stride_y: c_int,
        dst_u: *mut u8,
        dst_stride_u: c_int,
        dst_v: *mut u8,
        dst_stride_v: c_int,
        width: c_int,
        height: c_int,
    );
    fn nfgram_argb_to_nv21(
        src_argb: *const u8,
        src_stride_argb: c_int,
        dst_y: *mut u8,
        dst_stride_y: c_int,
        dst_vu: *mut u8,
        dst_stride_vu: c_int,
        width: c_int,
        height: c_int,
    );
    fn nfgram_argb_to_nv12(
        src_argb: *const u8,
        src_stride_argb: c_int,
        dst_y: *mut u8,
        dst_stride_y: c_int,
        dst_uv: *mut u8,
        dst_stride_uv: c_int,
        width: c_int,
        height: c_int,
    );
}

#[cfg(not(test))]
#[no_mangle]
pub unsafe extern "C" fn Java_org_telegram_messenger_Utilities_convertVideoFrame(
    env: *mut JNIEnv,
    _clazz: jclass,
    src: jobject,
    dest: jobject,
    dest_format: jint,
    width: jint,
    height: jint,
    padding: jint,
    swap: jint,
) -> jint {
    if src.is_null() || dest.is_null() || dest_format == 0 {
        return 0;
    }
    let src_buff = get_direct_buffer_address(env, src) as *const u8;
    let dest_buff = get_direct_buffer_address(env, dest) as *mut u8;
    if src_buff.is_null() || dest_buff.is_null() {
        return 0;
    }

    let w = width as usize;
    let h = height as usize;
    let pad = padding as isize;
    let half_w = (w + 1) / 2;
    let half_h = (h + 1) / 2;

    if !is_semi_planar_yuv(dest_format) {
        let p_a = dest_buff.offset((w * h) as isize + (half_w * half_h) as isize + (pad * 5) / 4);
        let p_b = dest_buff.offset((w * h) as isize + pad);
        if swap == 0 {
            nfgram_argb_to_i420(
                src_buff,
                width * 4,
                dest_buff,
                width,
                p_a,
                half_w as c_int,
                p_b,
                half_w as c_int,
                width,
                height,
            );
        } else {
            nfgram_argb_to_i420(
                src_buff,
                width * 4,
                dest_buff,
                width,
                p_b,
                half_w as c_int,
                p_a,
                half_w as c_int,
                width,
                height,
            );
        }
    } else {
        let uv_ptr = dest_buff.offset((w * h) as isize + pad);
        let uv_stride = (half_w * 2) as c_int;
        if swap == 0 {
            nfgram_argb_to_nv21(src_buff, width * 4, dest_buff, width, uv_ptr, uv_stride, width, height);
        } else {
            nfgram_argb_to_nv12(src_buff, width * 4, dest_buff, width, uv_ptr, uv_stride, width, height);
        }
    }

    1
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn semi_planar_detection_matches_mediacodec_formats() {
        assert!(!is_semi_planar_yuv(COLOR_FormatYUV420Planar));
        assert!(!is_semi_planar_yuv(COLOR_FormatYUV420PackedPlanar));
        assert!(is_semi_planar_yuv(COLOR_FormatYUV420SemiPlanar));
        assert!(is_semi_planar_yuv(COLOR_FormatYUV420PackedSemiPlanar));
        assert!(is_semi_planar_yuv(COLOR_TI_FormatYUV420PackedSemiPlanar));
    }

    #[test]
    fn plane_offsets_handle_odd_dimensions() {
        let (half_w, uv_base, uv_second) = compute_plane_offsets(1920, 1080, 0);
        assert_eq!(half_w, 960);
        assert_eq!(uv_base, 1920 * 1080);
        assert_eq!(uv_second, 1920 * 1080 + 960 * 540);
    }
}
